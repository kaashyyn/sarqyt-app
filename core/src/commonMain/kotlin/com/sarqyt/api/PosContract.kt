package com.sarqyt.api

import kotlinx.serialization.Serializable

/** Phase one: owner-only, read-only menu preview. Not a sale or stock reservation. */
object PosApi {
    const val CONNECTION = "${Api.BASE_PATH}/merchant/pos"
    const val CATALOG_PREVIEW = "$CONNECTION/catalog-preview"
}

@Serializable
enum class PosProvider { IIKO, POSTER, RKEEPER_DELIVERY }

@Serializable
data class PosConnectionStatus(
    /** Configured means credentials were supplied, not that the POS was contacted. */
    val configured: Boolean,
    val provider: PosProvider? = null,
    val catalogPreviewSupported: Boolean = false,
    val orderExportSupported: Boolean = false,
    val stockSyncSupported: Boolean = false,
    val automaticPayoutsSupported: Boolean = false,
)

@Serializable
data class PosCatalogPreview(
    val provider: PosProvider,
    val menuId: String,
    val menuName: String,
    val fetchedAt: String,
    /** Placements are preserved: one product can occur in several groups. */
    val items: List<PosCatalogItem>,
)

@Serializable
data class PosCatalogItem(
    val productId: String,
    val groupId: String,
    val groupName: String,
    val menuItemId: String? = null,
    val name: String,
    val description: String = "",
    val hasModifiers: Boolean,
    val sizes: List<PosCatalogSize>,
    /** r_keeper 7 ID differs from the Delivery product ID used in productId. */
    val externalProductId: String? = null,
    val unit: String? = null,
    val soldByWeight: Boolean = false,
)

@Serializable
data class PosCatalogSize(
    val sizeId: String? = null,
    val menuItemSizeId: String? = null,
    val name: String? = null,
    /** Exact decimal from the POS; not a Sarqyt price and not assumed to be KZT. */
    val sourcePrice: String? = null,
    /** Poster product modification, not an iiko size ID. */
    val modificationId: String? = null,
)
