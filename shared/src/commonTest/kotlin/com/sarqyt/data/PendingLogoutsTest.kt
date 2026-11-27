package com.sarqyt.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class PendingLogoutsTest {
    private var disk: String? = null
    private fun queue() = PendingLogouts({ disk }, { disk = it })

    @Test fun offlineLogoutSurvivesRestartAndNeverRestoresAcknowledgedToken() = runTest {
        queue().enqueue("old-token")
        queue().retry { throw IllegalStateException("Offline") }
        assertTrue(queue().isRejected("old-token"))
        val sent = mutableListOf<String>()
        queue().retry { sent += it.token; true }
        assertEquals(listOf("old-token"), sent)
        assertFalse(disk!!.contains("old-token"), "Acknowledgement must remove the bearer credential")
        assertTrue(queue().isRejected("old-token"), "A stale persistence snapshot cannot resurrect it")
        queue().retry { fail("Already acknowledged") }
        assertFalse(queue().isRejected("new-token"))
    }

    @Test fun lostResponseRetriesSameSessionAndDoesNotDropConcurrentLogout() = runTest {
        val q = queue()
        q.enqueue("first")
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val worker = launch { q.retry { started.complete(Unit); release.await(); true } }
        started.await()
        q.enqueue("second")
        release.complete(Unit)
        worker.join()
        val remaining = mutableListOf<String>()
        queue().retry { remaining += it.token; true }
        assertEquals(listOf("second"), remaining)
    }

    @Test fun duplicateRequestsAreDeduplicatedAndFailedAcknowledgementIsRetried() = runTest {
        val q = queue()
        q.enqueue("old"); q.enqueue("old")
        var calls = 0
        q.retry { calls++; false }
        q.retry { calls++; true }
        assertEquals(2, calls)
    }

    @Test fun cancellationDoesNotLoseRequest() = runTest {
        val q = queue(); q.enqueue("old")
        assertFailsWith<CancellationException> { q.retry { throw CancellationException() } }
        var sent = false
        queue().retry { sent = true; true }
        assertTrue(sent)
    }

    @Test fun secureStorageFailureCannotPretendLogoutWasPersisted() = runTest {
        val q = PendingLogouts({ null }, { error("Keychain unavailable") })
        assertFailsWith<IllegalStateException> { q.enqueue("old") }
    }
}
