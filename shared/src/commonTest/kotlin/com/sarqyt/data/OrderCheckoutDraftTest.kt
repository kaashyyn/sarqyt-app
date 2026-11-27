package com.sarqyt.data

import kotlin.test.*

class OrderCheckoutDraftTest {
    private val disk = mutableMapOf<String, String>()
    private fun open() = OrderCheckoutDraft(FormDraft("checkout", disk::get, { name, value -> disk[name] = value }, { disk.remove(it) }))

    @Test fun lostResponseAndRestartKeepTheSameReservationIdentity() {
        val original = open().requestId(123)
        assertEquals(original, open().requestId(123))
        assertNotEquals(original, open().requestId(456))
    }

    @Test fun nextBoxInSameCartLineGetsANewIdentityAfterPayment() {
        val checkout = open()
        val first = checkout.requestId(123)
        checkout.recordPayment(123, "payment-1")
        checkout.complete(123)
        assertNotEquals(first, open().requestId(123))
        assertEquals(first.length, 32)
    }

    @Test fun confirmedFailureOrCancellationAllowsAFreshReservation() {
        val checkout = open()
        val first = checkout.requestId(123)
        checkout.recordPayment(123, "payment-1")
        val restored = open()
        restored.finishPayment("payment-1")
        assertNotEquals(first, restored.requestId(123))
    }

    @Test fun lateNotificationForOldPaymentDoesNotDiscardCurrentAttempt() {
        val checkout = open()
        checkout.requestId(123)
        checkout.recordPayment(123, "payment-1")
        checkout.complete(123)
        val next = checkout.requestId(123)
        checkout.finishPayment("payment-1")
        assertEquals(next, open().requestId(123))
    }
}
