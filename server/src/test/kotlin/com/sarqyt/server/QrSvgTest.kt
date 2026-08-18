package com.sarqyt.server

import com.sarqyt.server.security.qrSvg
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * QR для наклейки у кассы.
 *
 * Тесты не про «есть строка со словом svg», а про то, что браузер увидит
 * картинку. Полгода этот код возвращал разметку, которая парсилась в пустой
 * <svg> без единого модуля: в raw-строке терялась кавычка у aria-label,
 * и всё после неё разбиралось как значение атрибута. Кабинет показывал
 * белый квадрат, и распечатанная наклейка была бы такой же.
 */
class QrSvgTest {

    private val svg = qrSvg("https://sarqytapp.com/q/PPWM4PL4LW6J")

    @Test
    fun `разметка разбирается как XML`() {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(svg.byteInputStream())

        assertEquals("svg", doc.documentElement.tagName)
        assertEquals("QR", doc.documentElement.getAttribute("aria-label"))
    }

    @Test
    fun `внутри есть фон и модули`() {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(svg.byteInputStream())

        assertEquals(1, doc.getElementsByTagName("rect").length, "нет белой подложки")
        val paths = doc.getElementsByTagName("path")
        assertEquals(1, paths.length, "нет модулей QR")
        // Один модуль — это «M0 0h1v1h-1z», 12 символов. Настоящий код
        // из ссылки даёт сотни: пустой или короткий путь означает, что
        // картинка есть, а кода в ней нет.
        assertTrue(paths.item(0).attributes.getNamedItem("d").nodeValue.length > 1000)
    }

    @Test
    fun `кавычки не съезжают`() {
        assertEquals(0, svg.count { it == '"' } % 2, "нечётное число кавычек — атрибут не закрыт")
        assertTrue(svg.contains("""aria-label="QR"><rect"""), "после aria-label сразу должен идти <rect>")
    }

    @Test
    fun `рамка тишины вокруг кода`() {
        // Без свободного поля по краям сканер не находит код на пёстрой
        // наклейке. Матрица минимального размера для такой ссылки — 33,
        // плюс по два модуля с каждой стороны.
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(svg.byteInputStream())
        val box = doc.documentElement.getAttribute("viewBox").split(" ")

        assertEquals(4, box.size)
        assertTrue(box[2].toInt() >= 25 + 4, "viewBox меньше матрицы с полями: ${box[2]}")
        assertEquals(box[2], box[3], "код должен быть квадратным")
    }
}
