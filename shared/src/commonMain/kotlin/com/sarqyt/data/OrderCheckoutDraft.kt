package com.sarqyt.data

import kotlin.random.Random

/** A lost response must retry the existing reservation, including after a restart. */
class OrderCheckoutDraft(private val draft: FormDraft) {
    fun requestId(listingId: Int): String {
        val name = "request.$listingId"
        return draft.value(name).ifBlank {
            List(4) { Random.nextInt().toUInt().toString(16).padStart(8, '0') }.joinToString("")
                .also { draft.update(name, it) }
        }
    }
    fun recordPayment(listingId: Int, paymentId: String) { draft.update("payment.$paymentId", "$listingId:${requestId(listingId)}") }
    fun complete(listingId: Int) {
        draft.removeFields { name, value -> name == "request.$listingId" || (name.startsWith("payment.") && value.startsWith("$listingId:")) }
    }
    fun finishPayment(paymentId: String) {
        val identity = draft.value("payment.$paymentId").split(':', limit = 2)
        val listingId = identity.firstOrNull()?.toIntOrNull()
        if (listingId != null && identity.size == 2 && draft.value("request.$listingId") == identity[1]) complete(listingId)
        draft.removeField("payment.$paymentId")
    }
}
