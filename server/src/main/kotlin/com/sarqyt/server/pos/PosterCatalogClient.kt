package com.sarqyt.server.pos

import com.sarqyt.api.*
import kotlinx.serialization.json.*
import java.net.http.HttpClient
import java.time.Instant

/** Poster account token is server-only; every product/variant price is selected by configured spot. */
class PosterCatalogClient internal constructor(
    private val connection: PosterConnection,
    http: HttpClient,
    private val now: () -> Instant = Instant::now,
) : PosCatalogClient {
    constructor(connection: PosterConnection) : this(connection, posHttpClient())
    override val provider = PosProvider.POSTER
    private val transport = PosReadHttp(http)

    @Synchronized
    override fun preview(): PosCatalogPreview = posParse {
        val spots = get(PosterReadMethod.SPOTS)
        val spot = spots.map { it.jsonObject }.firstOrNull { it.posId("spot_id") == connection.spotId }
            ?: throw PosFailure(PosFailure.Kind.ORGANIZATION_ACCESS)
        val categories = get(PosterReadMethod.CATEGORIES).map { it.jsonObject }
            .associateBy { it.posId("category_id") }
        fun hiddenCategory(id: String): Boolean {
            var current = id
            val visited = mutableSetOf<String>()
            while (current != "0") {
                require(visited.add(current))
                val category = categories[current] ?: break
                if (category.posFlag("category_hidden")) return true
                current = category.posText("parent_category") ?: "0"
            }
            return false
        }
        val items = get(PosterReadMethod.PRODUCTS).mapNotNull { element ->
            val item = element.jsonObject
            val type = item.posText("type")
            if (type !in setOf("2", "3") || item.posFlag("hidden")) return@mapNotNull null
            val groupId = item.posText("menu_category_id") ?: "0"
            if (hiddenCategory(groupId)) return@mapNotNull null
            val modifications = item.posArray("modifications", optional = true)
            val sizes = if (modifications.isNotEmpty()) {
                modifications.mapNotNull { modElement ->
                    val mod = modElement.jsonObject
                    val price = visibleSpotPrice(mod) ?: return@mapNotNull null
                    PosCatalogSize(name = mod.posText("modificator_name"), sourcePrice = price,
                        modificationId = mod.posId("modificator_id"))
                }
            } else {
                val price = visibleSpotPrice(item) ?: return@mapNotNull null
                listOf(PosCatalogSize(sourcePrice = price))
            }
            if (sizes.isEmpty()) return@mapNotNull null
            PosCatalogItem(
                productId = item.posId("product_id"),
                groupId = groupId,
                groupName = categories[groupId]?.posText("category_name") ?: item.posText("category_name").orEmpty(),
                name = item.posId("product_name"),
                hasModifiers = modifications.isNotEmpty() || item.posArray("group_modifications", optional = true)
                    .any { !it.jsonObject.posFlag("is_deleted") },
                sizes = sizes,
                unit = item.posText("unit"),
                soldByWeight = item.posFlag("weight_flag"),
            )
        }
        PosCatalogPreview(provider, "spot:${connection.spotId}", spot.posId("name"), now().toString(), items)
    }

    private fun visibleSpotPrice(item: JsonObject): String? {
        val spots = item.posArray("spots", optional = true).map { it.jsonObject }
            .filter { it.posId("spot_id") == connection.spotId }
        if (spots.isEmpty()) return null // never fall back to another spot's price
        val visible = spots.filter { it.posFlag("visible") }
        if (visible.isEmpty()) return null
        // Duplicate identical spot entries occur in vendor examples; conflicting ones are unsafe.
        require(visible.size == spots.size)
        val prices = visible.map { posPrice(it["price"], minorUnits = true) }.distinct()
        require(prices.size == 1)
        return prices.single() ?: throw PosFailure(PosFailure.Kind.INVALID_RESPONSE)
    }

    private fun get(method: PosterReadMethod): JsonArray {
        val request = posRequest("https://joinposter.com/api/${method.path}?token=${posEncode(connection.accessToken)}")
            .GET().build()
        val body = transport.json(request)
        val error = body["error"]?.takeUnless { it is JsonNull }?.jsonObject
        if (error != null) {
            val code = error["code"]?.jsonPrimitive?.content
            if (code != "0") throw PosFailure(when (code) {
                "10", "11", "12", "20", "54" -> PosFailure.Kind.AUTHENTICATION
                "700" -> PosFailure.Kind.RATE_LIMITED
                else -> PosFailure.Kind.UNAVAILABLE
            })
        }
        return body.posArray("response")
    }
}

private enum class PosterReadMethod(val path: String) {
    SPOTS("spots.getSpots"), CATEGORIES("menu.getCategories"), PRODUCTS("menu.getProducts"),
}
