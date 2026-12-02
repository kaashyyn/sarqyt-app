package com.sarqyt.partner

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalEncodingApi::class)
class PartnerOwnerSessionTest {
    private fun jwt(payload: String): String {
        val body = Base64.UrlSafe.encode(payload.encodeToByteArray()).trimEnd('=')
        return "eyJhbGciOiJIUzI1NiJ9.$body.sig"
    }

    @Test
    fun emailLoginIsOwnerSession() {
        assertTrue(isOwnerToken(jwt("""{"sub":"m1","typ":"merchant","owner_email":"owner@example.kz"}""")))
    }

    @Test
    fun venueCodeLoginIsNotOwnerSession() {
        assertFalse(isOwnerToken(jwt("""{"sub":"m1","typ":"merchant","did":"x"}""")))
        assertFalse(isOwnerToken(null))
        assertFalse(isOwnerToken("broken"))
    }
}
