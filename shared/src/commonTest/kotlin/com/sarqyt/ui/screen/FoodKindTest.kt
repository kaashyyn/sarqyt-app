package com.sarqyt.ui.screen

import com.sarqyt.ui.screen.FoodKind.BAKERY
import com.sarqyt.ui.screen.FoodKind.DESSERT
import com.sarqyt.ui.screen.FoodKind.HEARTY
import kotlin.test.Test
import kotlin.test.assertEquals

class FoodKindTest {
    // Названия с прода, 29.11: Luma coffee и Vivienne — обе «Выпечка» по
    // категории заведения, но позиции у них разные.
    @Test fun `real titles from prod`() {
        assertEquals(setOf(BAKERY), foodKindsOf("Круассан миндальный"))
        assertEquals(setOf(HEARTY), foodKindsOf("Сендвич с курицей"))
        assertEquals(setOf(BAKERY, HEARTY), foodKindsOf("Круассан с курицей"))
        assertEquals(setOf(BAKERY), foodKindsOf("булочки с маком 3шт"))
        assertEquals(setOf(DESSERT), foodKindsOf("Торт-Сникерс"))
        assertEquals(setOf(BAKERY, DESSERT), foodKindsOf("пирог яблочный с заварным кремом"))
    }

    @Test fun `look-alike words are not misread`() {
        assertEquals(setOf(HEARTY), foodKindsOf("Тортилья с курицей"))
        assertEquals(setOf(HEARTY), foodKindsOf("Тартар из лосося"))
        assertEquals(setOf(DESSERT), foodKindsOf("Пирожное картошка"))
        assertEquals(setOf(BAKERY), foodKindsOf("Пирожок с капустой"))
        assertEquals(setOf(DESSERT), foodKindsOf("Пастила яблочная"))
        assertEquals(setOf(HEARTY), foodKindsOf("Паста карбонара"))
        assertEquals(setOf(HEARTY), foodKindsOf("Суп дня"))
    }

    @Test fun `no title falls back to nothing`() {
        assertEquals(emptySet(), foodKindsOf(""))
        assertEquals(emptySet(), foodKindsOf("Бокс-сюрприз"))
    }
}
