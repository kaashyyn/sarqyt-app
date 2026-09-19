package com.sarqyt.model

/** Tracks real additions to each city's full catalogue during this session. */
class NewListingTracker {
    private val seenByCity = mutableMapOf<String, MutableSet<Int>>()

    fun restore(snapshot: Map<String, Set<Int>>) {
        seenByCity.clear()
        snapshot.forEach { (city, ids) -> seenByCity[city] = ids.toMutableSet() }
    }

    fun snapshot(): Map<String, Set<Int>> = seenByCity.mapValues { it.value.toSet() }

    fun additions(city: String, ids: Set<Int>): Set<Int> {
        val seen = seenByCity[city]
        if (seen == null) {
            seenByCity[city] = ids.toMutableSet()
            return emptySet() // Initial catalogue is not a new publication.
        }
        val added = ids - seen
        seen.addAll(ids) // Reappearing or restocked listings are not newly published.
        return added
    }
}
