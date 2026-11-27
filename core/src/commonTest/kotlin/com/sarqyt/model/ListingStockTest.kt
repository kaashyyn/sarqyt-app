package com.sarqyt.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ListingStockTest {
    private val base = Listing(
        id = 1, merchantId = "m", name = "Пекарня", category = Category.BAKERY,
        lat = 0.0, lng = 0.0, bagsLeft = 1, bagsTotal = 3, price = 1000, oldPrice = 2000,
        pickupTime = "20:00 – 21:00", address = "", description = "", imageUrl = "",
    )

    @Test fun reservedIsNotCountedAsSold() {
        assertEquals(1, base.copy(bagsReserved = 1).bagsSold)
        assertEquals(2, base.bagsSold)
    }

    @Test fun soldNeverNegative() {
        assertEquals(0, base.copy(bagsReserved = 5).bagsSold)
    }
}
