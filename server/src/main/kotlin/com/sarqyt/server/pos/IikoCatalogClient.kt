package com.sarqyt.server.pos

import com.sarqyt.api.PosCatalogItem
import com.sarqyt.api.PosCatalogPreview
import com.sarqyt.api.PosCatalogSize
import com.sarqyt.api.PosProvider
import kotlinx.serialization.json.*
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant

internal enum class IikoReadEndpoint(val path: String) {
    TOKEN("/api/v2/access_token"),
    ORGANIZATIONS("/api/1/organizations"),
    MENUS("/api/2/menu"),
    MENU("/api/menu/v3/by_id"),
}

internal fun interface IikoTransport {
    fun post(endpoint: IikoReadEndpoint, body: JsonObject, token: String?): PosHttpReply
}

/** Host and methods are fixed: no arbitrary URLs or write endpoints from configuration/requests. */
internal class JdkIikoTransport(
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build(),
) : IikoTransport {

    override fun post(endpoint: IikoReadEndpoint, body: JsonObject, token: String?): PosHttpReply {
        try {
            val request = HttpRequest.newBuilder(URI.create("https://api-ru.iiko.services${endpoint.path}"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .apply { if (token != null) header("Authorization", "Bearer $token") }
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build()
            val response = http.send(request, HttpResponse.BodyHandler { info ->
                // Read into a bounded subscriber, so request timeout also covers the response body.
                if (info.statusCode() == 200) LimitedPosBodySubscriber()
                else HttpResponse.BodySubscribers.replacing("")
            })
            return PosHttpReply(response.statusCode(), response.body())
        } catch (failure: PosFailure) {
            throw failure
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw PosFailure(PosFailure.Kind.UNAVAILABLE)
        } catch (_: Exception) {
            throw PosFailure(PosFailure.Kind.UNAVAILABLE)
        }
    }
}

/** Per-merchant instance, so credentials, tokens and organization access never cross venues. */
class IikoCatalogClient internal constructor(
    private val connection: IikoConnection,
    private val transport: IikoTransport,
    private val now: () -> Instant = Instant::now,
) : PosCatalogClient {
    constructor(connection: IikoConnection) : this(connection, JdkIikoTransport())
    override val provider = PosProvider.IIKO

    private var token: String? = null
    private var tokenExpiresAt: Instant = Instant.MIN

    /** Serialize requests for this venue; never retain provider responses in a public cache. */
    @Synchronized
    override fun preview(): PosCatalogPreview = safelyParse {
        val organizations = call(IikoReadEndpoint.ORGANIZATIONS, buildJsonObject {})
            .array("organizations")
        if (organizations.none { it.jsonObject.string("id").equals(connection.organizationId, true) }) {
            throw PosFailure(PosFailure.Kind.ORGANIZATION_ACCESS)
        }
        val menus = call(IikoReadEndpoint.MENUS, buildJsonObject {
            put("organizationIds", buildJsonArray { add(connection.organizationId) })
        }).array("externalMenus", nullable = true)
        if (menus.none { it.jsonObject.string("id") == connection.externalMenuId }) {
            throw PosFailure(PosFailure.Kind.MENU_ACCESS)
        }
        val menu = call(IikoReadEndpoint.MENU, buildJsonObject {
            put("organizationId", connection.organizationId)
            put("externalMenuId", connection.externalMenuId)
            connection.priceCategoryId?.let { put("priceCategoryId", it) }
        })
        parseMenu(menu)
    }

    private fun accessToken(): String {
        if (token == null || !now().isBefore(tokenExpiresAt)) {
            val credentials = connection.credentials
            val response = request(IikoReadEndpoint.TOKEN, buildJsonObject {
                put("appId", credentials.appId)
                put("clientSecret", credentials.clientSecret)
                put("apiKey", credentials.apiKey)
            }, null)
            val value = response.string("token")
            if (value.isBlank()) throw PosFailure(PosFailure.Kind.INVALID_RESPONSE)
            token = value
            tokenExpiresAt = now().plusSeconds(50 * 60) // documented lifetime is 1 hour
        }
        return token!!
    }

    private fun call(endpoint: IikoReadEndpoint, body: JsonObject): JsonObject {
        val firstToken = accessToken()
        return try {
            request(endpoint, body, firstToken)
        } catch (failure: PosFailure) {
            if (failure.kind != PosFailure.Kind.AUTHENTICATION) throw failure
            token = null
            request(endpoint, body, accessToken()) // one retry, read-only requests only
        }
    }

    private fun request(endpoint: IikoReadEndpoint, body: JsonObject, token: String?): JsonObject {
        val reply = transport.post(endpoint, body, token)
        when (reply.status) {
            200 -> Unit
            401, 403 -> throw PosFailure(PosFailure.Kind.AUTHENTICATION)
            429 -> throw PosFailure(PosFailure.Kind.RATE_LIMITED)
            else -> throw PosFailure(PosFailure.Kind.UNAVAILABLE)
        }
        return safelyParse { Json.parseToJsonElement(reply.body).jsonObject }
    }

    private fun parseMenu(menu: JsonObject): PosCatalogPreview = safelyParse {
        val id = menu.string("id")
        if (id != connection.externalMenuId) throw PosFailure(PosFailure.Kind.INVALID_RESPONSE)
        val items = menu.array("itemsGroups", nullable = true).flatMap { groupElement ->
            val group = groupElement.jsonObject
            if (group.hidden()) emptyList() else group.array("items", nullable = true).mapNotNull { itemElement ->
                val item = itemElement.jsonObject
                val productId = item.optionalString("productId")
                // Group placements without productId cannot be sent as regular order items.
                if (item.hidden() || productId.isNullOrBlank()) return@mapNotNull null
                PosCatalogItem(
                    productId = productId,
                    groupId = group.string("id"),
                    groupName = group.string("name"),
                    menuItemId = item.optionalString("menuItemId"),
                    name = item.string("name"),
                    description = item.optionalString("description").orEmpty(),
                    hasModifiers = item.array("modifierGroups", nullable = true).isNotEmpty(),
                    sizes = item.array("sizePrices", nullable = true).mapNotNull { sizeElement ->
                        val size = sizeElement.jsonObject
                        if (size.hidden()) return@mapNotNull null
                        val price = size["price"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.let {
                            require(!it.isString)
                            require(it.content.length <= 64)
                            it.content.toBigDecimal().also { decimal ->
                                require(decimal.signum() >= 0 && decimal.precision() <= 30 && decimal.scale() in -12..12)
                            }.toPlainString()
                        }
                        PosCatalogSize(
                            sizeId = size.optionalString("sizeId"),
                            menuItemSizeId = size.optionalString("menuItemSizeId"),
                            name = size.optionalString("sizeName"),
                            sourcePrice = price,
                        )
                    },
                )
            }
        }
        PosCatalogPreview(PosProvider.IIKO, id, menu.string("name"), now().toString(), items)
    }
}

private inline fun <T> safelyParse(block: () -> T): T = try {
    block()
} catch (failure: PosFailure) {
    throw failure
} catch (_: Exception) {
    throw PosFailure(PosFailure.Kind.INVALID_RESPONSE)
}

private fun JsonObject.optionalString(key: String): String? = safelyParse {
    val value = get(key) ?: return@safelyParse null
    if (value is JsonNull) return@safelyParse null
    value.jsonPrimitive.also { require(it.isString) }.content
}

private fun JsonObject.string(key: String): String = optionalString(key)
    ?.takeIf { it.isNotBlank() } ?: throw PosFailure(PosFailure.Kind.INVALID_RESPONSE)

private fun JsonObject.array(key: String, nullable: Boolean = false): JsonArray = safelyParse {
    val value = get(key)
    if (nullable && (value == null || value is JsonNull)) JsonArray(emptyList())
    else value as JsonArray
}

private fun JsonObject.hidden(): Boolean = safelyParse {
    val value = get("isHidden") ?: return@safelyParse false
    require(value is JsonPrimitive && !value.isString)
    value.boolean
}
