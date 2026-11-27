package com.sarqyt.ui.screen

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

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

/**
 * Расстояние по прямой, в километрах, уже готовое к показу.
 *
 * Не приватная: то же расстояние показывает страница заведения, а вторая
 * копия формулы однажды разошлась бы с этой на десятые доли — и один и тот
 * же бокс оказался бы «в 1.2 км» в ленте и «в 1.3 км» на странице.
 */
internal fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): String {
    val R = 6371.0
    val dLat = (lat2 - lat1).toRadians()
    val dLon = (lon2 - lon1).toRadians()
    val a = sin(dLat / 2).pow(2) + cos(lat1.toRadians()) * cos(lat2.toRadians()) * sin(dLon / 2).pow(2)
    return (R * 2 * atan2(sqrt(a), sqrt(1 - a))).formatOneDecimal()
}
