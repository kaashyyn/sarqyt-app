package com.sarqyt.ui.screen

import com.sarqyt.model.Category
import com.sarqyt.model.Listing
import kotlin.test.*

/** Логика экранов редизайна: возраст из даты рождения и плитки главной. */
class RedesignLogicTest {
    /** 2026-11-27 00:00 UTC. */
    private val now = 1_795_737_600L

    @Test fun ageCountsFullYearsBeforeAndAfterBirthday() {
        assertEquals(27, ageFromBirthDigits("27111999", now))
        assertEquals(26, ageFromBirthDigits("28111999", now))
        assertEquals(25, ageFromBirthDigits("01122000", now))
    }

    @Test fun incompleteOrImpossibleDateHasNoAge() {
        assertNull(ageFromBirthDigits("2711199", now))
        assertNull(ageFromBirthDigits("31022000", now))
        assertNull(ageFromBirthDigits("15132000", now))
        // Младше 12 и дата из будущего — опечатка, а не возраст.
        assertNull(ageFromBirthDigits("01012020", now))
        assertNull(ageFromBirthDigits("01012030", now))
    }

    @Test fun leapDayIsAcceptedOnlyInLeapYears() {
        assertEquals(26, ageFromBirthDigits("29022000", now))
        assertNull(ageFromBirthDigits("29022001", now))
    }

    private fun box(id: Int, category: Category, price: Int = 1000, fee: Int = 0) = Listing(
        id = id, merchantId = "m$id", name = "Venue $id", category = category, lat = 43.25, lng = 76.95,
        bagsLeft = 3, price = price, oldPrice = 3000, pickupTime = "18:00–20:00",
        address = "Address", description = "", imageUrl = "", serviceFee = fee,
    )

    @Test fun budgetTileCountsTheServiceFee() {
        val fits = box(1, Category.CAFE, price = 1300, fee = 195)
        val over = box(2, Category.CAFE, price = 1400, fee = 210)
        assertTrue(QuickFilter.BUDGET.matches(fits) { false })
        assertFalse(QuickFilter.BUDGET.matches(over) { false })
    }

    @Test fun tilesMapServerCategories() {
        assertTrue(QuickFilter.BAKERY.matches(box(1, Category.COFFEE)) { false })
        assertTrue(QuickFilter.HEARTY.matches(box(2, Category.NATIONAL)) { false })
        assertFalse(QuickFilter.HEARTY.matches(box(3, Category.DESSERT)) { false })
        assertTrue(QuickFilter.DESSERTS.matches(box(4, Category.DESSERT)) { false })
        assertTrue(QuickFilter.FAVOURITES.matches(box(5, Category.SUSHI)) { it.id == 5 })
        assertFalse(QuickFilter.FAVOURITES.matches(box(6, Category.SUSHI)) { it.id == 5 })
    }
}
