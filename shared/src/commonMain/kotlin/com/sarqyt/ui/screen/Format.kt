package com.sarqyt.ui.screen

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * `String.format` есть только на JVM, поэтому в общем коде форматируем вручную.
 * Одного знака после запятой хватает и для килограммов CO₂, и для километров.
 */
internal fun Double.formatOneDecimal(): String {
    val scaled = (this * 10).roundToLong()
    val whole = scaled / 10
    val fraction = abs(scaled % 10)
    // Отрицательных величин здесь не бывает, но "-0.4" без этой ветки
    // превратилось бы в "0.4".
    val sign = if (this < 0 && whole == 0L) "-" else ""
    return "$sign$whole.$fraction"
}

internal fun Float.formatOneDecimal(): String = this.toDouble().formatOneDecimal()

internal fun Double.toRadians(): Double = this * PI / 180.0

/**
 * 1200 → «1 200». Разряды разделяет неразрывный пробел, чтобы цена
 * не переносилась на другую строку посреди числа.
 *
 * Раньше эта функция была скопирована в шести файлах, включая обе
 * платформенные реализации карты.
 */
internal fun Int.formatTenge(): String {
    val digits = toString()
    val sb = StringBuilder()
    for ((i, ch) in digits.withIndex()) {
        if (i > 0 && (digits.length - i) % 3 == 0) sb.append('\u00A0')
        sb.append(ch)
    }
    return sb.toString()
}
