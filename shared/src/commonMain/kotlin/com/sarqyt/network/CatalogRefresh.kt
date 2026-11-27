package com.sarqyt.network

import com.sarqyt.model.Listing
import com.sarqyt.model.Venue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Publish boxes as soon as they arrive; the independent venue request can finish later. */
internal suspend fun refreshCatalog(
    loadListings: suspend () -> List<Listing>,
    loadVenues: suspend () -> List<Venue>,
    onListings: suspend (List<Listing>) -> Unit,
    onVenues: (List<Venue>) -> Unit,
    onListingsError: (Throwable) -> Unit,
) = coroutineScope {
    val venues = async {
        try { loadVenues() } catch (error: CancellationException) { throw error } catch (_: Exception) { null }
    }
    try {
        onListings(loadListings())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        onListingsError(error)
    }
    venues.await()?.let(onVenues)
}
