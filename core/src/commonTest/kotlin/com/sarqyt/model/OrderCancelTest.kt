package com.sarqyt.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OrderCancelTest {

    private fun order(expiresAt: Long, status: OrderStatus = OrderStatus.ACTIVE) = Order(
        id = "SQ-1",
        listing = Listing(
            id = 1, merchantId = "m", name = "Пекарня", category = Category.BAKERY, lat = 43.2, lng = 76.9,
            bagsLeft = 1, price = 1000, oldPrice = 3000, pickupTime = "17:30–19:00", address = "Абая, 1",
            description = "", imageUrl = "", expiresAt = expiresAt,
        ),
        date = "17.09.2026",
        status = status,
    )

    @Test
    fun `больше часа до конца выдачи — можно`() {
        assertTrue(order(expiresAt = 10_000).cancellableAt(10_000 - 3601))
    }

    @Test
    fun `ровно час и меньше — нельзя`() {
        assertFalse(order(expiresAt = 10_000).cancellableAt(10_000 - 3600))
        assertFalse(order(expiresAt = 10_000).cancellableAt(9_999))
    }

    @Test
    fun `неактивный заказ не отменяется`() {
        assertFalse(order(expiresAt = 100_000, status = OrderStatus.PICKED_UP).cancellableAt(0))
    }

    @Test
    fun `старый заказ без срока — решает сервер`() {
        assertTrue(order(expiresAt = 0).cancellableAt(10_000))
    }
}
