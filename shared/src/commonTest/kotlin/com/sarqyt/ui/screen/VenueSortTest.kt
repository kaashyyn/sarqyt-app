package com.sarqyt.ui.screen

import com.sarqyt.model.Category
import com.sarqyt.model.Listing
import com.sarqyt.platform.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals

class VenueSortTest {
    private val origin = GeoPoint(43.25, 76.95)

    private fun card(id: String, lat: Double, boxes: Int = 0, reviews: Int = 0, rating: Float = 4.8f) = VenueCard(
        venue = Listing(
            id = 0, merchantId = id, name = id, category = Category.BAKERY, lat = lat, lng = 76.95,
            bagsLeft = 0, price = 0, oldPrice = 0, pickupTime = "", address = "", description = "", imageUrl = "",
            rating = rating, reviewCount = reviews,
        ),
        boxCount = boxes,
        fromPrice = if (boxes > 0) 900 else 0,
        usualTime = null,
    )

    private val far = card("far", lat = 43.40, boxes = 3)
    private val near = card("near", lat = 43.251)
    private val mid = card("mid", lat = 43.30, boxes = 1, reviews = 12, rating = 4.9f)

    private fun ids(sort: VenueSort, favourites: Set<String> = emptySet()) =
        VenueCard.arrange(listOf(far, near, mid), sort, origin, favourites).map { it.venue.merchantId }

    @Test fun nearbyPutsAvailableFirstThenOrdersEachGroupByDistance() = assertEquals(listOf("mid", "far", "near"), ids(VenueSort.NEARBY))

    @Test fun withBoxesHidesSoldOutVenues() = assertEquals(listOf("mid", "far"), ids(VenueSort.WITH_BOXES))

    @Test fun ratingPutsReviewedFirstAndDefaultRatingLast() =
        assertEquals("mid", ids(VenueSort.RATING).first())

    @Test fun favouritesShowOnlyFavourites() =
        assertEquals(listOf("far"), ids(VenueSort.FAVOURITES, favourites = setOf("far")))

    @Test fun venueWithoutBoxesStaysBelowAvailableVenuesEvenWithBetterRating() {
        val soldOut = card("sold-out", 43.2501, reviews = 100, rating = 5f)
        val ordered = VenueCard.arrange(listOf(soldOut, mid), VenueSort.RATING, origin, emptySet())
        assertEquals(listOf("mid", "sold-out"), ordered.map { it.venue.merchantId })
    }

    @Test fun distanceIsRecalculatedWhenUserMoves() {
        val first = card("first", 43.251, boxes = 1)
        val second = card("second", 43.30, boxes = 1)
        val cards = listOf(first, second)
        assertEquals("first", VenueCard.arrange(cards, VenueSort.NEARBY, origin, emptySet()).first().venue.merchantId)
        assertEquals("second", VenueCard.arrange(cards, VenueSort.NEARBY, GeoPoint(43.301, 76.95), emptySet()).first().venue.merchantId)
    }

    @Test fun soldOutVenuesAreStillOrderedByDistanceAtBottom() {
        val secondEmpty = card("second-empty", 43.45)
        val ordered = VenueCard.arrange(listOf(secondEmpty, near, mid, far), VenueSort.NEARBY, origin, emptySet())
        assertEquals(listOf("mid", "far", "near", "second-empty"), ordered.map { it.venue.merchantId })
    }

    @Test fun nearestAvailableVenueIsSelectedBeforeCarouselLimit() {
        val empty = (1..12).map { card("empty-$it", 43.25 + it / 10000.0) }
        var profileReads = 0
        val shown = nearbyAvailableFirst(empty + far + mid, origin, { profileReads++; it.venue }, { it.boxCount > 0 }).take(10)
        assertEquals(listOf("mid", "far"), shown.take(2).map { it.venue.merchantId })
        assertEquals(14, profileReads)
    }
}
