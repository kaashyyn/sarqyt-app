package com.sarqyt.web.map

import com.sarqyt.model.Listing
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.tan

/**
 * Проекция веб-Меркатора — та же, по которой нарезаны тайлы OSM.
 *
 * Считаем сами, потому что своего кода здесь ровно на сотню строк, а
 * готовая карта потянула бы за собой стороннюю библиотеку в бандл и
 * послабление CSP, которая сейчас запрещает чужие скрипты целиком.
 */
const val TILE = 256.0

/** Ширина всего мира в пикселях на данном зуме. */
fun scaleOf(zoom: Int): Double = TILE * (1 shl zoom)

fun worldX(lng: Double, scale: Double): Double = (lng + 180.0) / 360.0 * scale

fun worldY(lat: Double, scale: Double): Double {
    val rad = lat.coerceIn(-MAX_LAT, MAX_LAT) * PI / 180.0
    return (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * scale
}

fun lngAt(x: Double, scale: Double): Double = x / scale * 360.0 - 180.0

fun latAt(y: Double, scale: Double): Double {
    val n = PI - 2.0 * PI * y / scale
    return 180.0 / PI * atan(0.5 * (exp(n) - exp(-n)))
}

/**
 * Меркатор не дотягивается до полюсов: на 85.05° мир становится
 * квадратным, дальше проекция уходит в бесконечность.
 */
private const val MAX_LAT = 85.05112878

/** Куда смотрит карта. Зум целый — тайлы существуют только на целых. */
data class Camera(val lat: Double, val lng: Double, val zoom: Int)

/**
 * Кадр, в который помещаются все заведения.
 *
 * Зум подбираем перебором сверху вниз: формула с обратной проекцией
 * читалась бы вдвое длиннее, а вариантов здесь пятнадцать.
 */
fun fit(listings: List<Listing>, width: Double, height: Double, padding: Double = 40.0): Camera {
    if (listings.isEmpty()) return ALMATY
    val lat = (listings.minOf { it.lat } + listings.maxOf { it.lat }) / 2
    val lng = (listings.minOf { it.lng } + listings.maxOf { it.lng }) / 2
    if (listings.size == 1 || width <= 0 || height <= 0) return Camera(lat, lng, 15)

    for (zoom in MAX_ZOOM downTo MIN_ZOOM) {
        val scale = scaleOf(zoom)
        val xs = listings.map { worldX(it.lng, scale) }
        val ys = listings.map { worldY(it.lat, scale) }
        val fitsWide = xs.max() - xs.min() <= width - padding * 2
        val fitsTall = ys.max() - ys.min() <= height - padding * 2
        if (fitsWide && fitsTall) return Camera(lat, lng, zoom)
    }
    return Camera(lat, lng, MIN_ZOOM)
}

/** Ближе 18 тайлов OSM просто нет, дальше 3 город неотличим от пятна. */
const val MIN_ZOOM = 3
const val MAX_ZOOM = 18

val ALMATY = Camera(43.2380, 76.9450, 12)
