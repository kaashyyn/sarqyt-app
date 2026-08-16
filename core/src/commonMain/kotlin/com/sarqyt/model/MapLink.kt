package com.sarqyt.model

/**
 * Ссылка с карты → координаты.
 *
 * Геокодер по адресу из заявки находит не всё: «Абая 1» есть в каждом
 * городе, а ТРЦ и фудкорты нередко не имеют внятного адреса вовсе.
 * Тогда менеджер и так открывает 2ГИС, чтобы посмотреть, где заведение
 * стоит на самом деле, — и остаётся дать ему скопировать оттуда ссылку,
 * а не переписывать два числа с шестью знаками после запятой.
 *
 * Разбираем 2ГИС, Яндекс и Google: у первых двух в ссылке долгота идёт
 * первой, у Google — широта. Поэтому порядок берём по домену, а не
 * угадываем, и проверяем результат по рамке Казахстана: перепутанная
 * пара в наших широтах даёт точку в Китае, и это видно.
 */
object MapLink {

    data class Point(val lat: Double, val lng: Double)

    /** Рамка Казахстана с запасом: 40–56° с. ш., 46–88° в. д. */
    private const val LAT_MIN = 40.0
    private const val LAT_MAX = 56.0
    private const val LNG_MIN = 46.0
    private const val LNG_MAX = 88.0

    /**
     * Пара чисел через запятую: «43.238949,76.889709». Запятая в ссылке
     * часто приезжает закодированной (`%2C`), поэтому разделитель —
     * альтернатива, а не набор символов: «2» и «C» из `%2C` в наборе
     * съели бы цифры самих координат.
     */
    private val PAIR = Regex("""(-?\d{1,3}\.\d{3,})(?:%2C|[,;]|\s)+(-?\d{1,3}\.\d{3,})""", RegexOption.IGNORE_CASE)

    /**
     * @param raw что менеджер вставил в поле: ссылка целиком или просто
     *   пара чисел, скопированная из карточки на карте.
     * @return точка либо null, если чисел в строке нет или они не про
     *   Казахстан — в этом случае человеку честнее сказать «не понял»,
     *   чем поставить заведение в океан.
     */
    fun parse(raw: String): Point? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        val match = PAIR.find(text) ?: return null
        val first = match.groupValues[1].toDoubleOrNull() ?: return null
        val second = match.groupValues[2].toDoubleOrNull() ?: return null

        // У 2ГИС и Яндекса ссылка хранит точку как «долгота,широта»
        // (это порядок из GeoJSON), у Google и большинства «скопировать
        // координаты» — наоборот. Ссылку без известного домена читаем
        // как «широта,долгота»: так пишут в тексте и так копирует Apple.
        val lngFirst = text.contains("2gis.", ignoreCase = true) ||
            text.contains("yandex.", ignoreCase = true)

        val direct = if (lngFirst) Point(second, first) else Point(first, second)
        if (direct.inKazakhstan()) return direct

        // Домен подсказал порядок, но точка вышла за рамку — вероятнее
        // всего ссылка нестандартная (у Яндекса, например, в /maps/org/
        // порядок обратный). Пробуем перевёрнутую пару, прежде чем
        // отказывать: одна из двух почти всегда попадает в страну.
        val swapped = Point(direct.lng, direct.lat)
        return if (swapped.inKazakhstan()) swapped else null
    }

    private fun Point.inKazakhstan(): Boolean =
        lat in LAT_MIN..LAT_MAX && lng in LNG_MIN..LNG_MAX
}
