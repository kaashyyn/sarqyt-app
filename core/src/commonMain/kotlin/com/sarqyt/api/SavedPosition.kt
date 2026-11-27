package com.sarqyt.api

import com.sarqyt.model.Listing
import com.sarqyt.model.ListingKind
import kotlinx.serialization.Serializable

/** Reusable catalogue entry, independent of daily stock and listing expiry. */
@Serializable
data class SavedPosition(
    val id: String,
    val title: String,
    val description: String = "",
    val photoUrl: String,
    val price: Int,
    val oldPrice: Int,
    val from: String,
    val to: String,
    val kind: ListingKind = ListingKind.ITEM,
)

@Serializable
data class PublishPositionRequest(val bags: Int, val date: String, val requestId: String)

@Serializable
data class PublicationHistoryEntry(val listing: Listing, val date: String, val active: Boolean)

@Serializable
data class PublicationHistoryResponse(
    val entries: List<PublicationHistoryEntry>,
    val nextBefore: Int? = null,
)
