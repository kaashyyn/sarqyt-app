package com.sarqyt.network

import com.sarqyt.model.Category
import com.sarqyt.model.Venue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.*

class CatalogRefreshTest {
    @Test fun boxesArePublishedWhileVenueRequestIsStillPending() = runBlocking {
        withTimeout(2_000) {
            val venuesStarted = CompletableDeferred<Unit>()
            val releaseVenues = CompletableDeferred<Unit>()
            val events = mutableListOf<String>()
            refreshCatalog(
                loadListings = { venuesStarted.await(); emptyList() },
                loadVenues = { venuesStarted.complete(Unit); releaseVenues.await(); emptyList() },
                onListings = { events += "boxes"; releaseVenues.complete(Unit) },
                onVenues = { events += "venues" },
                onListingsError = { fail("Unexpected error: $it") },
            )
            assertEquals(listOf("boxes", "venues"), events)
        }
    }

    @Test fun unavailableVenueEndpointKeepsBoxesUsable() = runBlocking {
        var published = false
        refreshCatalog(
            loadListings = { emptyList() },
            loadVenues = { error("Endpoint unavailable") },
            onListings = { published = true },
            onVenues = { fail("Existing venues must be preserved") },
            onListingsError = { fail("Unexpected error: $it") },
        )
        assertTrue(published)
    }

    @Test fun listingFailureStillAllowsVenueDirectoryToRefresh() = runBlocking {
        val venue = Venue("1", "Cafe", Category.CAFE, "almaty", 43.2, 76.9, "Street", "photo")
        var error: Throwable? = null
        var venues: List<Venue>? = null
        refreshCatalog(
            loadListings = { error("Listing endpoint unavailable") },
            loadVenues = { listOf(venue) },
            onListings = { fail("Failed boxes must not replace the cache") },
            onVenues = { venues = it },
            onListingsError = { error = it },
        )
        assertNotNull(error)
        assertEquals(listOf(venue), venues)
    }

    @Test fun cancellationStopsBothRequestsWithoutPublishingNetworkError() = runBlocking {
        withTimeout(2_000) {
            val boxesStarted = CompletableDeferred<Unit>()
            val venuesStarted = CompletableDeferred<Unit>()
            var stopped = 0
            val job = launch {
                refreshCatalog(
                    loadListings = { boxesStarted.complete(Unit); try { awaitCancellation() } finally { stopped++ } },
                    loadVenues = { venuesStarted.complete(Unit); try { awaitCancellation() } finally { stopped++ } },
                    onListings = { fail("Cancelled request must not update the screen") },
                    onVenues = { fail("Cancelled request must not update the screen") },
                    onListingsError = { fail("Cancellation must not show a network error") },
                )
            }
            boxesStarted.await()
            venuesStarted.await()
            job.cancelAndJoin()
            assertEquals(2, stopped)
        }
    }
}
