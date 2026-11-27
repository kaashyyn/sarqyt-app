package com.sarqyt.server.pos

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID
import com.sarqyt.api.PosProvider

sealed interface PosConnection {
    val merchantId: String
    val provider: PosProvider
}

/** Server secrets only. Deliberately not data classes or serializable API models. */
class IikoCredentials(val appId: String, val clientSecret: String, val apiKey: String) {
    override fun toString() = "IikoCredentials([redacted])"
}

class IikoConnection(
    override val merchantId: String,
    val organizationId: String,
    val externalMenuId: String,
    val priceCategoryId: String?,
    val credentials: IikoCredentials,
) : PosConnection {
    override val provider = PosProvider.IIKO
    override fun toString() = "IikoConnection([redacted])"
}

class PosterConnection(
    override val merchantId: String,
    val spotId: String,
    val accessToken: String,
) : PosConnection {
    override val provider = PosProvider.POSTER
    override fun toString() = "PosterConnection([redacted])"
}

class RkeeperDeliveryConnection(
    override val merchantId: String,
    val restaurantId: String,
    val clientId: String,
    val clientSecret: String,
) : PosConnection {
    override val provider = PosProvider.RKEEPER_DELIVERY
    override fun toString() = "RkeeperDeliveryConnection([redacted])"
}

class PosConfiguration private constructor(
    val connections: Map<String, IikoConnection>,
    val posterConnections: Map<String, PosterConnection>,
    val rkeeperConnections: Map<String, RkeeperDeliveryConnection>,
) {
    val allConnections: List<PosConnection> get() = connections.values + posterConnections.values + rkeeperConnections.values
    override fun toString() = "PosConfiguration([redacted])"

    companion object {
        fun disabled() = PosConfiguration(emptyMap(), emptyMap(), emptyMap())

        /** Explicit opt-in; a configured secret with a typo must not silently disable integration. */
        fun fromEnv(get: (String) -> String? = System::getenv): PosConfiguration {
            val iiko = parseIiko(get)
            val poster = parseRows(get("POSTER_CONNECTIONS_JSON"), "POSTER_CONNECTIONS_JSON") { row ->
                row.allowed("merchantId", "spotId", "accessToken")
                PosterConnection(row.required("merchantId", 64), row.required("spotId", 20).also {
                    require(it.matches(Regex("[1-9][0-9]*")))
                }, row.required("accessToken", 4096))
            }
            val rkeeper = parseRows(get("RKEEPER_CONNECTIONS_JSON"), "RKEEPER_CONNECTIONS_JSON") { row ->
                row.allowed("merchantId", "restaurantId", "clientId", "clientSecret")
                RkeeperDeliveryConnection(row.required("merchantId", 64), row.uuid("restaurantId"),
                    row.required("clientId", 128).also { require(it.matches(Regex("[A-Za-z0-9_-]+"))) },
                    row.required("clientSecret", 4096))
            }
            require(poster.map { it.spotId to it.accessToken }.distinct().size == poster.size) {
                "Duplicate Poster account/spot binding"
            }
            require(rkeeper.map { it.restaurantId.lowercase() }.distinct().size == rkeeper.size) {
                "Duplicate r_keeper restaurant binding"
            }
            val all = iiko.values + poster + rkeeper
            require(all.map { it.merchantId }.distinct().size == all.size) {
                "A Sarqyt merchant can have only one POS connection"
            }
            return PosConfiguration(iiko, poster.associateBy { it.merchantId }, rkeeper.associateBy { it.merchantId })
        }

        private fun parseIiko(get: (String) -> String?): Map<String, IikoConnection> {
            val raw = get("IIKO_CONNECTIONS_JSON").orEmpty().trim()
            if (raw.isEmpty()) return emptyMap()
            try {
                val rows = Json.parseToJsonElement(raw) as JsonArray
                if (rows.isEmpty()) return emptyMap()
                require(rows.size <= 100)
                val appId = get("IIKO_APP_ID").orEmpty().trim().also { require(it.isNotEmpty() && it.length <= 255) }
                val secret = get("IIKO_CLIENT_SECRET").orEmpty().trim().also { require(it.isNotEmpty() && it.length <= 4096) }
                val connections = rows.map { element ->
                    val row = element as JsonObject
                    require(row.keys.all { it in setOf("merchantId", "organizationId", "externalMenuId", "priceCategoryId", "apiKey") })
                    fun value(key: String): String {
                        val value = row[key] ?: return ""
                        if (key == "priceCategoryId" && value == kotlinx.serialization.json.JsonNull) return ""
                        require(value is JsonPrimitive && value.isString)
                        return value.content.trim()
                    }
                    fun required(key: String, max: Int) = value(key).also { require(it.isNotEmpty() && it.length <= max) }
                    fun uuid(key: String) = required(key, 36).also { require(UUID.fromString(it).toString().equals(it, true)) }
                    IikoConnection(
                        merchantId = required("merchantId", 64),
                        organizationId = uuid("organizationId"),
                        externalMenuId = required("externalMenuId", 100),
                        priceCategoryId = value("priceCategoryId").takeIf { it.isNotEmpty() }?.also {
                            require(UUID.fromString(it).toString().equals(it, true))
                        },
                        credentials = IikoCredentials(appId, secret, required("apiKey", 4096)),
                    )
                }
                require(connections.map { it.merchantId }.distinct().size == connections.size)
                // One POS organization cannot accidentally be bound to two independent merchants.
                require(connections.map { it.organizationId.lowercase() }.distinct().size == connections.size)
                return connections.associateBy { it.merchantId }
            } catch (_: Exception) {
                // Parsing exceptions often contain source JSON. Never attach their cause.
                throw IllegalArgumentException("Invalid iiko configuration: check IIKO_APP_ID, IIKO_CLIENT_SECRET and IIKO_CONNECTIONS_JSON")
            }
        }
    }
}

private fun <T> parseRows(raw: String?, variable: String, parse: (JsonObject) -> T): List<T> {
    if (raw.isNullOrBlank()) return emptyList()
    return try {
        val rows = Json.parseToJsonElement(raw) as JsonArray
        require(rows.size <= 100)
        rows.map { parse(it as JsonObject) }
    } catch (_: Exception) {
        throw IllegalArgumentException("Invalid POS configuration: check $variable")
    }
}

private fun JsonObject.allowed(vararg keys: String) { require(this.keys.all { it in keys }) }
private fun JsonObject.required(key: String, max: Int): String {
    val value = this[key]
    require(value is JsonPrimitive && value.isString)
    return value.content.trim().also { require(it.isNotEmpty() && it.length <= max) }
}
private fun JsonObject.uuid(key: String) = required(key, 36).also {
    require(UUID.fromString(it).toString().equals(it, true))
}
