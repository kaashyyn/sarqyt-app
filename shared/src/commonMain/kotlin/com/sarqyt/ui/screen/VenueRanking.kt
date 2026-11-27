package com.sarqyt.ui.screen

import com.sarqyt.model.Listing
import com.sarqyt.platform.GeoPoint

/** Stock takes priority; distance is calculated once per venue, then used for sorting. */
internal fun <T> nearbyAvailableFirst(
    venues: List<T>,
    origin: GeoPoint,
    profile: (T) -> Listing,
    hasBoxes: (T) -> Boolean,
): List<T> {
    data class Ranked<T>(val venue: T, val unavailable: Boolean, val distance: Double)
    return venues.map { Ranked(it, !hasBoxes(it), distanceKm(origin, profile(it))) }
        .sortedWith(compareBy<Ranked<T>> { it.unavailable }.thenBy { it.distance })
        .map { it.venue }
}
