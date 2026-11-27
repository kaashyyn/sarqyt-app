package com.sarqyt.ui.screen

import com.sarqyt.model.Listing
import com.sarqyt.model.usualPickupStart
import com.sarqyt.platform.GeoPoint

/** Быстрый порядок списка заведений. */
enum class VenueSort { NEARBY, WITH_BOXES, RATING, FAVOURITES }

/** Заведение в списках: профиль, сколько боксов осталось, от какой цены и когда обычно выдача. */
data class VenueCard(
    val venue: Listing,
    val boxCount: Int,
    /** Самая низкая цена среди его боксов — за сколько к нему можно зайти. */
    val fromPrice: Int,
    /** Во сколько обычно начинается выдача; `null` — распознать не удалось. */
    val usualTime: String?,
) {
    companion object {
        fun fromProfiles(profiles: List<Listing>, listings: List<Listing>): List<VenueCard> {
            val available = listings.filter { !it.soldOut }.groupBy { it.venueKey }
            val all = listings.groupBy { it.venueKey }
            return profiles.map { profile ->
                val boxes = available[profile.venueKey].orEmpty()
                VenueCard(
                    profile,
                    boxes.sumOf { it.bagsLeft },
                    boxes.minOfOrNull { it.price } ?: 0,
                    // Время выдачи берём и у разобранных боксов: «обычно с 20:00»
                    // полезно ровно тогда, когда сегодня уже ничего не осталось.
                    usualPickupStart(all[profile.venueKey].orEmpty()),
                )
            }
        }

        /**
         * Собрать список заведений из каталога.
         *
         * Порядок каталога сохраняется: сервер уже отсортировал боксы по
         * расстоянию, когда знал геопозицию. Заведение занимает место своего первого бокса.
         */
        fun from(listings: List<Listing>): List<VenueCard> =
            listings.groupBy { it.venueKey }
                .map { (_, boxes) ->
                    val available = boxes.filter { !it.soldOut }
                    VenueCard(
                        venue = boxes.first(),
                        boxCount = available.sumOf { it.bagsLeft },
                        fromPrice = available.minOfOrNull { it.price } ?: 0,
                        usualTime = usualPickupStart(boxes),
                    )
                }

        /**
         * Порядок для быстрых фильтров. «Есть боксы» и «Избранное» не только
         * сортируют, но и отбирают: смешивать с ними остальных — значит
         * заставить листать то, чего человек как раз не хочет видеть.
         */
        fun arrange(cards: List<VenueCard>, sort: VenueSort, origin: GeoPoint, favourites: Set<String>): List<VenueCard> {
            val byDistance = compareBy<VenueCard> { distanceKm(origin, it.venue) }
            return when (sort) {
                VenueSort.NEARBY -> nearbyAvailableFirst(cards, origin, { it.venue }, { it.boxCount > 0 })
                VenueSort.WITH_BOXES -> cards.filter { it.boxCount > 0 }.sortedWith(byDistance)
                VenueSort.RATING -> cards.sortedWith(
                    compareBy<VenueCard> { it.boxCount <= 0 }
                        .thenByDescending { if (it.venue.reviewCount > 0) it.venue.rating else -1f }
                        .thenByDescending { it.venue.reviewCount }
                        .then(byDistance),
                )
                VenueSort.FAVOURITES -> nearbyAvailableFirst(cards.filter { it.venue.venueKey in favourites }, origin, { it.venue }, { it.boxCount > 0 })
            }
        }
    }
}
