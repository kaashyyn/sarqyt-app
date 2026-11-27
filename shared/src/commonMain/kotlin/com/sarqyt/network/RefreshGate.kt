package com.sarqyt.network

import kotlin.time.TimeSource

/** Coalesces overlapping refreshes and limits successful background fetches. */
internal class RefreshGate(
    private val intervalMillis: Long,
    private val clock: () -> Long = monotonicClock(),
) {
    private var nextAllowedAt = Long.MIN_VALUE
    private var generation = 0L
    private var active: Long? = null

    fun tryStart(force: Boolean = false): Long? {
        if (active != null || (!force && clock() < nextAllowedAt)) return null
        return (++generation).also { active = it }
    }

    fun complete(permit: Long, succeeded: Boolean) {
        if (active != permit) return
        active = null
        if (succeeded) nextAllowedAt = clock() + intervalMillis
    }

    fun invalidate() { nextAllowedAt = Long.MIN_VALUE }
    fun reset() { active = null; generation++; invalidate() }
}

private fun monotonicClock(): () -> Long {
    val start = TimeSource.Monotonic.markNow()
    return { start.elapsedNow().inWholeMilliseconds }
}
