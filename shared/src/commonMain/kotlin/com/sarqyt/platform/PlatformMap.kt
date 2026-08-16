package com.sarqyt.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.sarqyt.model.Listing
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI

/**
 * Карта с метками заведений: Google Maps на Android, MapKit на iOS.
 * Нативная карта на каждой платформе намеренно — это ровно тот случай,
 * где общий Compose-виджет проиграл бы и в жестах, и в качестве тайлов.
 */
@Composable
expect fun PlatformMap(
    listings: List<Listing>,
    focus: MapFocus,
    selected: Listing?,
    onMarkerClick: (Listing) -> Unit,
    modifier: Modifier,
)

/**
 * Куда смотрит карта: центр и охват в метрах.
 *
 * Считается из самих меток, а не задаётся константой. Раньше камера
 * всегда стояла над Алматы — человек в Астане открывал карту и видел
 * чужой город без единого бокса, хотя его заведения были в двух шагах.
 */
data class MapFocus(
    val lat: Double,
    val lng: Double,
    val spanMeters: Double,
) {
    companion object {
        /** Пока боксов нет, показывать нечего — но и пустоты быть не должно. */
        val ALMATY = MapFocus(43.2566, 76.9430, 12_000.0)

        /** Один бокс — не повод показывать его с высоты города. */
        private const val SINGLE_POINT_SPAN = 1_600.0

        /** Метки у самого края читаются хуже, чем с воздухом вокруг. */
        private const val PADDING = 1.35

        private const val MIN_SPAN = 900.0
        private const val MAX_SPAN = 90_000.0

        /** Метр широты. Долгота ужимается косинусом широты — на 43° это ~0.73. */
        private const val METERS_PER_DEGREE = 111_320.0

        /**
         * Охват, в который попадают все метки.
         *
         * Одинокая метка вдали от остальных (заведение на выезде из
         * города) растянула бы охват на весь регион, и центр города стал
         * бы нечитаемым. Поэтому берём не крайние точки, а середину
         * распределения: 90% меток попадают в кадр, остальные — в двух
         * жестах отсюда.
         */
        fun of(listings: List<Listing>): MapFocus {
            if (listings.isEmpty()) return ALMATY
            if (listings.size == 1) {
                return MapFocus(listings[0].lat, listings[0].lng, SINGLE_POINT_SPAN)
            }

            val lats = listings.map { it.lat }.sorted()
            val lngs = listings.map { it.lng }.sorted()
            val centerLat = median(lats)
            val centerLng = median(lngs)

            val latSpread = spread(lats, centerLat) * METERS_PER_DEGREE
            val lngSpread = spread(lngs, centerLng) * METERS_PER_DEGREE * cos(centerLat * PI / 180.0)

            val span = max(latSpread, lngSpread) * 2 * PADDING
            return MapFocus(centerLat, centerLng, span.coerceIn(MIN_SPAN, MAX_SPAN))
        }

        private fun median(sorted: List<Double>): Double {
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
        }

        /** Расстояние, в которое укладываются 90% меток от центра. */
        private fun spread(sorted: List<Double>, center: Double): Double {
            val distances = sorted.map { abs(it - center) }.sorted()
            val index = ((distances.size - 1) * 0.9).toInt()
            return max(distances[index], 0.0015)
        }
    }
}

/**
 * Приблизительный зум Google Maps под нужный охват.
 *
 * MapKit принимает охват в метрах как есть, а Google — уровень зума,
 * поэтому пересчёт нужен только Android. Ширина карты принята за 1000 px:
 * ошибка на пол-уровня зума здесь незаметна, а зависимость от реального
 * размера вьюпорта потребовала бы ждать раскладку и ловить исключения.
 */
fun zoomForSpan(focus: MapFocus): Float {
    val metersPerPixel = focus.spanMeters / 1000.0
    val equatorial = 156543.03392 * cos(focus.lat * PI / 180.0)
    val zoom = ln(equatorial / metersPerPixel) / ln(2.0)
    return min(max(zoom, 4.0), 18.0).toFloat()
}
