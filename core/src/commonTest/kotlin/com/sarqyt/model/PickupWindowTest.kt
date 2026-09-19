package com.sarqyt.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PickupWindowTest {

    private fun listing(pickupTime: String) = Listing(
        id = 1,
        name = "Coffee BOOM",
        category = Category.COFFEE,
        lat = 43.2,
        lng = 76.9,
        bagsLeft = 3,
        price = 1490,
        oldPrice = 4200,
        pickupTime = pickupTime,
        address = "Абая 15",
        description = "",
        imageUrl = "",
    )

    @Test
    fun `берётся начало окна а не конец`() {
        assertEquals("20:00", usualPickupStart(listOf(listing("20:00 – 22:00"))))
    }

    @Test
    fun `приставка с датой не мешает`() {
        assertEquals("09:30", usualPickupStart(listOf(listing("Завтра, 9:30 – 11:00"))))
        assertEquals("18:00", usualPickupStart(listOf(listing("14.09, 18:00 – 20:00"))))
    }

    @Test
    fun `из нескольких боксов берётся самое раннее`() {
        val early = usualPickupStart(
            listOf(
                listing("21:00 – 22:00"),
                listing("09:30 – 11:00"),
                listing("18:00 – 20:00"),
            ),
        )
        // Ведущий ноль важен: без него «9:30» сравнилось бы как большее,
        // чем «21:00», и самым ранним оказался бы вечер.
        assertEquals("09:30", early)
    }

    @Test
    fun `без времени в строке возвращается null`() {
        assertNull(usualPickupStart(listOf(listing("сегодня вечером"))))
        assertNull(usualPickupStart(emptyList()))
    }

    @Test
    fun `не время не принимается за время`() {
        // Цена «1 490 ₸» и дата «14.09» не должны стать окном выдачи.
        assertNull(firstClockTime("1490 ₸"))
        assertNull(firstClockTime("25:00"))
        assertNull(firstClockTime("12:60"))
    }
}
