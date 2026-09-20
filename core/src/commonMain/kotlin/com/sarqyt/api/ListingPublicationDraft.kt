package com.sarqyt.api

import kotlin.random.Random

/** Keeps the same request identity after a timeout or a lost response. */
class ListingPublicationDraft {
    private var pending: CreateListingRequest? = null

    fun prepare(request: CreateListingRequest): CreateListingRequest {
        val body = request.copy(requestId = "")
        return pending?.takeIf { it.copy(requestId = "") == body }
            ?: body.copy(requestId = List(4) { Random.nextInt().toUInt().toString(16).padStart(8, '0') }.joinToString(""))
                .also { pending = it }
    }

    fun complete() { pending = null }
}
