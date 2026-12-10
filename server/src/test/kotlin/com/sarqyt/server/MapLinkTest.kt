package com.sarqyt.server

import com.sarqyt.model.MapLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Разбор ссылок с карты.
 *
 * Ссылки взяты в том виде, в каком их отдаёт «поделиться» и адресная
 * строка: важен именно порядок чисел — перепутанная пара ставит
 * заведение в Китай, и заметит это уже покупатель.
 */
class MapLinkTest {

    private fun assertNear(expectedLat: Double, expectedLng: Double, point: MapLink.Point?) {
        checkNotNull(point) { "координаты не разобрались" }
        assertTrue(
            kotlin.math.abs(point.lat - expectedLat) < 0.01 &&
                kotlin.math.abs(point.lng - expectedLng) < 0.01,
            "ожидали $expectedLat,$expectedLng — получили ${point.lat},${point.lng}",
        )
    }

    @Test
    fun `2ГИС отдаёт долготу первой`() {
        assertNear(
            43.238949, 76.889709,
            MapLink.parse("https://2gis.kz/almaty/geo/9430047430001234/76.889709%2C43.238949"),
        )
    }

    @Test
    fun `у Яндекса точка в параметре ll — тоже долгота первой`() {
        assertNear(
            51.169400, 71.449100,
            MapLink.parse("https://yandex.kz/maps/163/astana/?ll=71.449100%2C51.169400&z=17"),
        )
    }

    @Test
    fun `у Google широта первая`() {
        assertNear(
            42.341700, 69.590100,
            MapLink.parse("https://www.google.com/maps/@42.341700,69.590100,17z"),
        )
    }

    @Test
    fun `пара чисел без ссылки читается как широта и долгота`() {
        assertNear(43.256600, 76.943000, MapLink.parse("43.2566, 76.9430"))
    }

    @Test
    fun `перевёрнутая пара выправляется по рамке страны`() {
        // Так копируют координаты из карточки 2ГИС: домена в строке нет,
        // а порядок — как в ссылке. Без рамки точка уехала бы в Китай.
        assertNear(43.238949, 76.889709, MapLink.parse("76.889709, 43.238949"))
    }

    @Test
    fun `почта вместо адреса координатами не притворяется`() {
        assertNull(MapLink.parse("someone@example.invalid"))
    }

    @Test
    fun `точка за пределами Казахстана не принимается`() {
        // Париж: числа правильные, но заведение там не откроется, и
        // молча ставить такую точку на карту нельзя.
        assertNull(MapLink.parse("https://www.google.com/maps/@48.858370,2.294481,17z"))
    }

    @Test
    fun `пустая строка ничего не даёт`() {
        assertNull(MapLink.parse("   "))
    }

    @Test
    fun `точность до знака сохраняется полностью`() {
        val point = MapLink.parse("https://2gis.kz/almaty/geo/1/76.889709%2C43.238949")
        assertEquals(43.238949, point?.lat)
        assertEquals(76.889709, point?.lng)
    }
}
