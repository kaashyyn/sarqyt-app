package com.sarqyt.model

import kotlin.test.*

class ComingSoonVenueTest {

    private fun venue(
        name: String,
        lat: Double,
        lng: Double,
        city: String = "almaty",
    ) = Venue(
        id = name, name = name, category = Category.COFFEE, city = city,
        lat = lat, lng = lng, address = "", imageUrl = "",
    )

    private val flask = ComingSoonVenue(
        id = "flask-kurmangazy", name = "Flask Specialty Coffee", city = "almaty",
        address = "ул. Курмангазы, 54", lat = 43.244406, lng = 76.945219,
    )
    private val eva = ComingSoonVenue(
        id = "eva-coffee", name = "Eva Coffee", city = "almaty",
        address = "ул. Ауэзова, 48", lat = 43.247465, lng = 76.903351,
    )
    private val astanaVenue = ComingSoonVenue(
        id = "astana-one", name = "Astana Coffee", city = "astana",
        address = "пр. Кабанбай батыра, 1", lat = 51.128207, lng = 71.430420,
    )
    private val promised = listOf(flask, eva, astanaVenue)

    @Test fun emptyPromiseListShowsNothing() {
        assertTrue(ComingSoonVenue.visible("almaty", emptyList()).isEmpty())
    }

    @Test fun onlyVenuesOfTheChosenCityArePromised() {
        assertEquals(2, ComingSoonVenue.visible("almaty", promised).size)
        assertEquals(listOf("astana-one"), ComingSoonVenue.visible("astana", promised).map { it.id })
    }

    @Test fun approvedVenueDisappearsFromThePromise() {
        val published = listOf(venue("Flask Specialty Coffee", flask.lat, flask.lng))
        val soon = ComingSoonVenue.visible("almaty", promised, published)
        assertFalse(soon.any { it.id == flask.id })
        assertEquals(listOf("eva-coffee"), soon.map { it.id })
    }

    @Test fun otherVenuesKeepWaiting() {
        val published = listOf(venue("Flask Specialty Coffee", flask.lat, flask.lng))
        assertTrue(ComingSoonVenue.visible("almaty", promised, published).any { it.id == eva.id })
    }

    @Test fun managerPinIsAllowedToMissTheDoorByAHundredMetres() {
        // Менеджер ставит точку по карте вручную — попадание в ту же
        // координату до шестого знака не случается никогда.
        val published = listOf(venue("Eva Coffee", 43.248200, 76.903351))
        assertFalse(ComingSoonVenue.visible("almaty", promised, published).any { it.id == eva.id })
    }

    @Test fun aDifferentVenueAtTheSameStreetDoesNotCancelThePromise() {
        val published = listOf(venue("Buna Tea", 43.24000, 76.89000))
        assertTrue(ComingSoonVenue.visible("almaty", promised, published).any { it.id == eva.id })
    }

    @Test fun theSameSignboardNearbyCountsAsTheSameVenue() {
        // Тот же адрес, записанный иначе: точка уехала на полкилометра,
        // но вывеска та же — это он и есть.
        val published = listOf(venue("flask specialty coffee", 43.2487, 76.9455))
        assertFalse(ComingSoonVenue.visible("almaty", promised, published).any { it.id == flask.id })
    }

    @Test fun venuesOfAnotherCityDoNotCancelAlmatyPromises() {
        val published = listOf(venue("Eva Coffee", eva.lat, eva.lng, city = "astana"))
        assertTrue(ComingSoonVenue.visible("almaty", promised, published).any { it.id == eva.id })
    }
}
