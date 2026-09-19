package com.sarqyt.model

/**
 * Сравнение версий клиента вида `1.10.2`.
 *
 * Строковое сравнение здесь не годится: «1.10.0» лексикографически меньше
 * «1.9.0», и приложение, которое уже обновили, требовало бы обновиться снова.
 * Поэтому номера сравниваются числами, по частям.
 *
 * Части, которых нет, считаются нулями: «1.2» и «1.2.0» — одна версия.
 * Всё, что не число (суффикс `-debug`, который добавляет отладочная сборка),
 * отбрасывается: сравнивать «2-debug» как строку нельзя, а отладочная сборка
 * той же версии — это та же версия.
 *
 * @return отрицательное, если [a] старее [b]; ноль при равенстве.
 */
fun compareAppVersions(a: String, b: String): Int {
    val left = parseVersion(a) ?: return 0
    val right = parseVersion(b) ?: return 0
    val size = maxOf(left.size, right.size)
    for (i in 0 until size) {
        val diff = left.getOrElse(i) { 0 }.compareTo(right.getOrElse(i) { 0 })
        if (diff != 0) return diff
    }
    return 0
}

/**
 * Версия [current] старее, чем [other].
 *
 * Пустой [other] — сервер номер не прислал (старый бэкенд или проверка
 * выключена), и тогда обновляться не с чем: ответ всегда `false`.
 * Пустой [current] значит, что хост-приложение не задало свою версию;
 * молча предлагать обновление в этом случае нельзя — мы не знаем, с чего.
 */
fun isOlderVersion(current: String, other: String): Boolean {
    if (current.isBlank() || other.isBlank()) return false
    return compareAppVersions(current, other) < 0
}

private fun parseVersion(raw: String): List<Int>? {
    val value = raw.trim()
    if (!Regex("[0-9]+(\\.[0-9]+){0,3}([-+][A-Za-z0-9.-]+)?").matches(value)) return null
    return value.substringBefore('-').substringBefore('+').split('.').map {
        it.toIntOrNull() ?: return null
    }
}
