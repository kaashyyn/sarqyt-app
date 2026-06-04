package com.sarqyt.model

import kotlinx.serialization.Serializable

@Serializable
data class Listing(
    val id: Int,
    val name: String,
    val category: Category,
    val lat: Double,
    val lng: Double,
    val bagsLeft: Int,
    val price: Int,
    val oldPrice: Int,
    val pickupTime: String,
    val address: String,
    val description: String,
    val imageUrl: String,
    val rating: Float = 4.8f
)

@Serializable
enum class Category(val displayName: String, val icon: String) {
    ALL("Все", "compass"),
    BAKERY("Выпечка", "croissant"),
    CAFE("Кафе & Еда", "utensils"),
    FASTFOOD("Фастфуд", "pizza")
}
