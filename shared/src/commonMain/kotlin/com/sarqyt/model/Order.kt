package com.sarqyt.model

import kotlinx.serialization.Serializable

@Serializable
data class Order(
    val id: String,
    val listing: Listing,
    val date: String,
    val status: OrderStatus = OrderStatus.ACTIVE
)

@Serializable
enum class OrderStatus {
    ACTIVE, PICKED_UP, CANCELLED
}
