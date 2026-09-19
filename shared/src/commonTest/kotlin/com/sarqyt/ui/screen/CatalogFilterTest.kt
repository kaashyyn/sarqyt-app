package com.sarqyt.ui.screen

import com.sarqyt.model.Category
import com.sarqyt.model.Listing
import com.sarqyt.platform.GeoPoint
import kotlin.test.*

class CatalogFilterTest {
    private val origin = GeoPoint(43.25, 76.95)
    private fun box(id: Int, price: Int = 1000, fee: Int = 0, lat: Double = 43.25, category: Category = Category.BAKERY, reviews: Int = 10, rating: Float = 4f) = Listing(
        id = id, name = "Venue $id", category = category, lat = lat, lng = 76.95,
        bagsLeft = 5, price = price, oldPrice = 3000, pickupTime = "18:00–20:00",
        address = "Address", description = "Box", imageUrl = "", serviceFee = fee,
        reviewCount = reviews, rating = rating,
    )
    @Test fun priceSortIncludesTheFeeTheCustomerPays() {
        val cheaperSticker = box(1, price = 900, fee = 300)
        val cheaperTotal = box(2, price = 1000, fee = 50)
        assertEquals(listOf(2, 1), CatalogFilter(sort = CatalogSort.PRICE_ASC).apply(listOf(cheaperSticker, cheaperTotal), origin).map { it.id })
    }
    @Test fun categoryAndRadiusCombineAndResetRestoresResults() {
        val listings = listOf(box(1), box(2, lat = 44.0), box(3, category = Category.SUSHI))
        assertEquals(listOf(1), CatalogFilter(categories = setOf(Category.BAKERY), radiusKm = 3).apply(listings, origin).map { it.id })
        assertEquals(3, CatalogFilter().apply(listings, origin).size)
    }
    @Test fun unratedVenueDoesNotOutrankReviewedVenue() {
        assertEquals(listOf(2, 1), CatalogFilter(sort = CatalogSort.RATING).apply(listOf(box(1, reviews = 0, rating = 5f), box(2, reviews = 2, rating = 4.5f)), origin).map { it.id })
    }
    @Test fun distanceOrderingUsesCurrentOrigin() {
        val listings = listOf(box(1), box(2, lat = 44.0))
        assertEquals(1, CatalogFilter(sort = CatalogSort.DISTANCE).apply(listings, origin).first().id)
        assertEquals(2, CatalogFilter(sort = CatalogSort.DISTANCE).apply(listings, GeoPoint(44.0, 76.95)).first().id)
    }
    @Test fun soldOutBoxesGoLastInAnySort() {
        val soldOutCheapest = box(1, price = 100).copy(bagsLeft = 0)
        val available = box(2, price = 2000)
        assertEquals(listOf(2, 1), CatalogFilter(sort = CatalogSort.PRICE_ASC).apply(listOf(soldOutCheapest, available), origin).map { it.id })
    }
    @Test fun defaultFilterIsNotActive() {
        assertFalse(CatalogFilter().isActive)
        assertTrue(CatalogFilter(radiusKm = 3).isActive)
        assertTrue(CatalogFilter(sort = CatalogSort.PRICE_DESC).isActive)
    }
    @Test fun russianPluralForBoxes() {
        assertEquals(listOf("бокс", "бокса", "боксов", "боксов", "бокс", "бокса", "боксов"),
            listOf(1, 2, 5, 11, 21, 22, 112).map { ruPlural(it, "бокс", "бокса", "боксов") })
    }
}
