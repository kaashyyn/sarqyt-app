package com.sarqyt.network

import kotlin.test.*

class RefreshGateTest {
    private var now = 0L
    private val gate = RefreshGate(30_000) { now }

    @Test fun successfulBackgroundRefreshIsLimitedButExplicitRefreshCanRun() {
        val permit = assertNotNull(gate.tryStart())
        assertNull(gate.tryStart(force = true))
        gate.complete(permit, succeeded = true)
        now = 29_999
        assertNull(gate.tryStart())
        val forced = assertNotNull(gate.tryStart(force = true))
        gate.complete(forced, succeeded = true)
        now += 30_000
        assertNotNull(gate.tryStart())
    }

    @Test fun networkFailureDoesNotBlockTheNextRetry() {
        val permit = assertNotNull(gate.tryStart())
        gate.complete(permit, succeeded = false)
        assertNotNull(gate.tryStart())
    }

    @Test fun responseFromPreviousSessionCannotReleaseCurrentRequest() {
        val old = assertNotNull(gate.tryStart())
        gate.reset()
        val current = assertNotNull(gate.tryStart())
        gate.complete(old, succeeded = true)
        assertNull(gate.tryStart())
        gate.complete(current, succeeded = false)
        assertNotNull(gate.tryStart())
    }

    @Test fun returningToAppInvalidatesCooldownWithoutOverlappingRequests() {
        val permit = assertNotNull(gate.tryStart())
        gate.invalidate()
        assertNull(gate.tryStart())
        gate.complete(permit, succeeded = true)
        gate.invalidate()
        assertNotNull(gate.tryStart())
    }
}
