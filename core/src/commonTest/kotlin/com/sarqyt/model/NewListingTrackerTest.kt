package com.sarqyt.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NewListingTrackerTest {
    @Test fun findsPublicationsAfterRestartWithoutRepeatingOldOnes() {
        val first = NewListingTracker()
        first.additions("almaty", setOf(1, 2))
        val restarted = NewListingTracker()
        restarted.restore(first.snapshot())
        assertEquals(setOf(3), restarted.additions("almaty", setOf(1, 2, 3)))
        assertTrue(restarted.additions("almaty", setOf(1, 2, 3)).isEmpty())
    }

    @Test fun onlyNewPublicationsAreReturned() {
        val tracker = NewListingTracker()
        assertTrue(tracker.additions("almaty", setOf(1, 2)).isEmpty())
        assertEquals(setOf(3, 4), tracker.additions("almaty", setOf(1, 2, 3, 4)))
        assertTrue(tracker.additions("almaty", setOf(2)).isEmpty())
        assertTrue(tracker.additions("almaty", setOf(1, 2, 3, 4)).isEmpty())
    }

    @Test fun switchingCitiesDoesNotAnnounceExistingBoxes() {
        val tracker = NewListingTracker()
        tracker.additions("almaty", setOf(1))
        assertTrue(tracker.additions("astana", setOf(2)).isEmpty())
        assertTrue(tracker.additions("almaty", setOf(1)).isEmpty())
        assertEquals(setOf(3), tracker.additions("almaty", setOf(1, 3)))
    }
}
