package com.sarqyt.server.pos

import com.sarqyt.api.*
import kotlinx.serialization.json.*
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.time.Instant

/** r_keeper Delivery API only; not the legacy XML interface or White Server. */
class RkeeperDeliveryCatalogClient internal constructor(
    private val connection: RkeeperDeliveryConnection,
    http: HttpClient,
    private val now: () -> Instant = Instant::now,
) : PosCatalogClient {
    constructor(connection: RkeeperDeliveryConnection) : this(connection, posHttpClient())
    override val provider = PosProvider.RKEEPER_DELIVERY
    private val transport = PosReadHttp(http)
    private var token: String? = null
    private var expiresAt = Instant.MIN

    @Synchronized
    override fun preview(): PosCatalogPreview = posParse {
        val restaurants = get("/orderSources/${posEncode(connection.clientId)}/restaurants").posArray("result")
        if (restaurants.none { it.jsonObject.posId("id").equals(connection.restaurantId, true) }) {
            throw PosFailure(PosFailure.Kind.ORGANIZATION_ACCESS)
        }
        val menu = get("/menu/view/?restaurantId=${posEncode(connection.restaurantId)}")["result"]!!.jsonObject
        val categories = menu.posArray("categories").map { it.jsonObject }.associateBy { it.posId("id") }
        val items = menu.posArray("products").mapNotNull { element ->
            val item = element.jsonObject
            val stopped = item.posArray("isContainInStopList", optional = true).any {
                val id = it.jsonPrimitive
                require(id.isString)
                id.content.equals(connection.restaurantId, true)
            }
            if (stopped) return@mapNotNull null
            val groupId = item.posId("categoryId")
            PosCatalogItem(
                productId = item.posId("id"),
                groupId = groupId,
                groupName = categories[groupId]?.posText("name").orEmpty(),
                name = item.posId("name"),
                description = item.posText("description").orEmpty(),
                hasModifiers = !item.posText("schemeId").isNullOrBlank(),
                sizes = listOf(PosCatalogSize(sourcePrice = posPrice(item["price"]))),
                externalProductId = item.posText("externalId"),
                unit = item["measure"]?.takeUnless { it is JsonNull }?.jsonObject?.posText("unit"),
                soldByWeight = item["measure"]?.takeUnless { it is JsonNull }?.jsonObject
                    ?.posText("priceMode")?.let { it != "PerPiece" } ?: false,
            )
        }
        PosCatalogPreview(provider, "restaurant:${connection.restaurantId}", menu.posId("name"), now().toString(), items)
    }

    private fun accessToken(): String {
        if (token == null || !now().isBefore(expiresAt)) {
            val form = listOf("client_Id" to connection.clientId, "client_secret" to connection.clientSecret,
                "grant_type" to "client_credentials", "scopes" to "orders")
                .joinToString("&") { (key, value) -> "$key=${posEncode(value)}" }
            val body = transport.json(posRequest("https://auth-delivery.ucs.ru/connect/token")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build(), authenticationRequest = true)
            val newToken = body.posText("access_token")!!
            require(newToken.isNotBlank() && newToken.length <= 16384 && newToken.none { it.isWhitespace() })
            // Require the actual server lifetime, rather than assuming a JWT lifetime.
            val lifetime = body["expires_in"]!!.jsonPrimitive.content.toLong()
            require(lifetime in 1..604800)
            val type = body.posText("token_type")
            require(type == null || type.equals("Bearer", true))
            token = newToken
            expiresAt = now().plusSeconds(maxOf(1, lifetime - minOf(30, lifetime / 10)))
        }
        return token!!
    }

    private fun get(path: String): JsonObject {
        fun request(value: String) = transport.json(posRequest("https://delivery.ucs.ru/orders/api/v1$path")
            .header("Authorization", "Bearer $value").GET().build())
        val current = accessToken()
        return try {
            request(current)
        } catch (failure: PosFailure) {
            if (failure.kind != PosFailure.Kind.AUTHENTICATION) throw failure
            token = null
            request(accessToken())
        }
    }
}
