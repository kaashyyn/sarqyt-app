package com.sarqyt.model

/**
 * Поиск по витрине: одно правило совпадения на приложение и на сайт.
 *
 * Раньше оно жило только в вебе (`webApp/.../Main.kt`), и приложение
 * искать не умело вовсе. Держать две копии правила — значит однажды
 * найти заведение на телефоне и не найти его же в браузере, поэтому
 * оно переехало в общую модель, а веб зовёт отсюда.
 *
 * [extra] — то, чего нет в модели: название категории на языке
 * интерфейса. «Bakery» должно находить выпечку, когда включён English,
 * а переводы лежат у клиентов, а не в `core`.
 */

/** «Ё» и регистр не должны мешать: «Неделька» ищется и как «неделька». */
fun normalizeForSearch(value: String): String =
    value.lowercase().replace('ё', 'е').trim()

/**
 * Ищем по всем словам запроса сразу: «кафе абая» должно находить кафе
 * на Абая, а не всё, где встретилось слово «кафе». Каждое слово должно
 * найтись хоть в одном поле — названии заведения, названии позиции,
 * адресе, описании или категории.
 */
fun Listing.matchesQuery(rawQuery: String, extra: String = ""): Boolean {
    val words = normalizeForSearch(rawQuery).split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return true
    val haystack = normalizeForSearch(
        name + " " + title + " " + address + " " + description + " " +
            category.displayName + " " + extra,
    )
    return words.all { haystack.contains(it) }
}

/**
 * Насколько попадание осмысленное.
 *
 * Совпадение в названии важнее совпадения в описании: человек, который
 * набрал «неделька», ищет конкретное кафе, а не все боксы, где это
 * слово попало в состав.
 */
fun Listing.searchScore(rawQuery: String, extra: String = ""): Int {
    val q = normalizeForSearch(rawQuery)
    if (q.isBlank()) return 0
    val venue = normalizeForSearch(name)
    val item = normalizeForSearch(title)
    return when {
        venue.startsWith(q) -> 100
        venue.contains(q) -> 80
        item.contains(q) -> 70
        normalizeForSearch(extra).contains(q) -> 60
        normalizeForSearch(category.displayName).contains(q) -> 60
        normalizeForSearch(address).contains(q) -> 40
        else -> 20
    }
}
