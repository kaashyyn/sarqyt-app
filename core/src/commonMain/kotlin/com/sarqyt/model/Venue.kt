package com.sarqyt.model

import kotlinx.serialization.Serializable

/** Public venue profile, independent of published offers. */
@Serializable
data class Venue(
    val id: String,
    val name: String,
    val category: Category,
    val city: String,
    val lat: Double,
    val lng: Double,
    val address: String,
    val imageUrl: String,
    val rating: Float = 4.8f,
    val reviewCount: Int = 0,
) {
    /** Adapter for venue navigation; never added to the offer catalog or cart. */
    fun asProfile(): Listing = Listing(
        id = 0, merchantId = id, name = name, category = category,
        city = city, lat = lat, lng = lng, address = address, imageUrl = imageUrl,
        rating = rating, reviewCount = reviewCount, bagsLeft = 0, bagsTotal = 0,
        price = 0, oldPrice = 0, pickupTime = "", description = "",
    )
}
