package com.sarqyt.server

import com.sarqyt.server.security.SignatureRejected
import com.sarqyt.server.security.decodeCmsSignature
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

class CmsEncodingTest {
    private val raw = ByteArray(256) { it.toByte() }
    private val base64 = Base64.getEncoder().encodeToString(raw)

    @Test fun `base64 and wrapped CMS or PKCS7 PEM preserve identical bytes`() {
        val wrapped = base64.chunked(64).joinToString("\r\n")
        for (value in listOf(base64, " \n$wrapped\t", "-----BEGIN CMS-----\n$wrapped\n-----END CMS-----",
                "-----BEGIN PKCS7-----\r\n$wrapped\r\n-----END PKCS7-----")) {
            assertContentEquals(raw, decodeCmsSignature(value))
        }
    }

    @Test fun `reject malformed and ambiguous envelopes instead of ignoring garbage`() {
        val pem = "-----BEGIN CMS-----\n$base64\n-----END CMS-----"
        for (value in listOf("", " \r\n", "-----BEGIN CERTIFICATE-----\n$base64\n-----END CERTIFICATE-----",
                "-----BEGIN CMS-----\n$base64\n-----END PKCS7-----", "$pem\n$pem", "$pem trailing text",
                "prefix $pem", "-----BEGIN CMS-----\n$base64", "$base64!", "data:application/pkcs7;base64,$base64")) {
            assertFailsWith<SignatureRejected> { decodeCmsSignature(value) }
        }
    }

    @Test fun `reject oversized transport before decoding`() {
        assertFailsWith<SignatureRejected> { decodeCmsSignature("A".repeat(2_000_001)) }
    }
}
