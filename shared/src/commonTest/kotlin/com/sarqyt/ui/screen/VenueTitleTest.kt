package com.sarqyt.ui.screen

import com.sarqyt.model.Category
import com.sarqyt.model.Venue
import kotlin.test.Test
import kotlin.test.assertEquals

class VenueTitleTest {
    // Адреса с прода, 29.11.
    @Test fun `street from real addresses`() {
        assertEquals("Желтоксан", streetOf("Желтоксан 78/86"))
        assertEquals("Тлендиева", streetOf("Тлендиева 225"))
        assertEquals("Щепкина", streetOf("Улица Щепкина, 42 к2"))
        assertEquals("Курмангазы", streetOf("Улица Курмангазы, 54"))
        assertEquals("Рыскулбекова", streetOf("Tuba, улица Рыскулбекова, Микрорайоны, Бостандыкский район, Алматы, 050042, Казахстан"))
        assertEquals("Сейфуллина", streetOf("Cinnabon , 617, проспект Сейфуллина, Бостандыкский район, Алматы, 050013, Казахстан"))
        assertEquals("Абая", streetOf("65, проспект Абая, Алмалинский район, Алматы, 050022, Казахстан"))
        assertEquals("Достык", streetOf("Достык 69"))
    }

    @Test fun `only namesakes get a street`() {
        val streets = branchStreets(
            listOf(
                venue("a", "Luma coffee", "Желтоксан 78/86"),
                venue("b", "Luma Coffee ", "Тлендиева 225"),
                venue("c", "Vivienne", "Серкебаева 146/11"),
            ),
        )
        assertEquals(mapOf("a" to "Желтоксан", "b" to "Тлендиева"), streets)
    }

    private fun venue(id: String, name: String, address: String) =
        Venue(id, name, Category.BAKERY, "almaty", 0.0, 0.0, address, "")
}
