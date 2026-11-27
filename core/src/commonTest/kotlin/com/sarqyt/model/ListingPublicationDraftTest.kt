package com.sarqyt.model

import com.sarqyt.api.CreateListingRequest
import com.sarqyt.api.ListingPublicationDraft
import kotlin.test.*

class ListingPublicationDraftTest {
    private val body = CreateListingRequest("Food", 1000, 2000, 20, "2026-09-22", "20:00", "22:00")

    @Test fun retryKeepsIdentityUntilSuccess() {
        val draft = ListingPublicationDraft()
        val first = draft.prepare(body)
        assertTrue(first.requestId.isNotBlank())
        assertEquals(first, draft.prepare(body))
        draft.complete()
        assertNotEquals(first.requestId, draft.prepare(body).requestId)
    }

    @Test fun changedContentGetsNewIdentity() {
        val draft = ListingPublicationDraft()
        val first = draft.prepare(body)
        assertNotEquals(first.requestId, draft.prepare(body.copy(bags = 10)).requestId)
    }

    @Test fun changingPickupDayCreatesNewPublicationAndRetryKeepsSelectedDay() {
        val draft = ListingPublicationDraft()
        val today = draft.prepare(body)
        val tomorrow = draft.prepare(body.copy(date = "2026-09-23"))
        assertEquals("2026-09-23", tomorrow.date)
        assertNotEquals(today.requestId, tomorrow.requestId)
        assertEquals(tomorrow, draft.prepare(body.copy(date = "2026-09-23")))
    }
}
