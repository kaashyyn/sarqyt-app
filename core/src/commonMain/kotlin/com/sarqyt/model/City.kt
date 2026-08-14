package com.sarqyt.model

import kotlinx.serialization.Serializable

@Serializable
data class City(
    val id: String,
    val name: String,
    val subtitle: String,
    val lat: Double,
    val lng: Double
) {
    /** Монограмма для плитки в списке городов: «Ал», «Ас», «Шы», «Қа». */
    val initials: String get() = name.take(2)

    companion object {
        val ALL = listOf(
            City("almaty", "Алматы", "Южная столица", 43.2566, 76.9430),
            City("astana", "Астана", "Столица", 51.1694, 71.4491),
            City("shymkent", "Шымкент", "Южный хаб", 42.3417, 69.5901),
            City("karaganda", "Қарағанды", "Промышленный центр", 49.8047, 73.1094)
        )
        val DEFAULT = ALL.first()
    }
}
