package com.sarqyt.server.security

import java.util.Base64

/** Decode transport encoding only. The caller must still verify the CMS and signer. */
fun decodeCmsSignature(encoded: String): ByteArray {
    if (encoded.length !in 1..2_000_000) throw SignatureRejected("Подпись пустая или слишком большая")
    var body = encoded.trim()
    if (body.startsWith("-----BEGIN")) {
        val label = listOf("CMS", "PKCS7").firstOrNull { body.startsWith("-----BEGIN $it-----") }
            ?: throw SignatureRejected("Ожидается подпись CMS или PKCS7")
        val end = "-----END $label-----"
        if (!body.endsWith(end)) throw SignatureRejected("Неполный PEM-файл подписи")
        body = body.removePrefix("-----BEGIN $label-----").removeSuffix(end)
    }
    // The MIME decoder silently skips arbitrary non-Base64 characters. Accept
    // only conventional line wrapping, then use the strict basic decoder.
    val base64 = body.filterNot { it == ' ' || it == '\t' || it == '\r' || it == '\n' }
    if (base64.isEmpty()) throw SignatureRejected("Подпись пустая")
    return try {
        Base64.getDecoder().decode(base64)
    } catch (_: IllegalArgumentException) {
        throw SignatureRejected("Подпись пришла в непонятном виде")
    }
}
