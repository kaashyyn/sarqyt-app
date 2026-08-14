package com.sarqyt.server.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Всё, что нельзя угадать.
 *
 * Раньше коды входа, коды выдачи и номера заказов брались из
 * `kotlin.random.Random` — это XorWow с общим состоянием на процесс.
 * Достаточно было запросить несколько кодов на свой номер, чтобы
 * восстановить состояние генератора и предсказать чужие.
 */
private val secureRandom = SecureRandom()

/** Числовой код фиксированной длины: ведущие нули значимы, поэтому строка. */
fun numericCode(length: Int): String = buildString(length) {
    repeat(length) { append(secureRandom.nextInt(10)) }
}

/** Идентификатор без похожих друг на друга символов — его диктуют голосом. */
private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

fun randomToken(length: Int): String = buildString(length) {
    repeat(length) { append(ALPHABET[secureRandom.nextInt(ALPHABET.length)]) }
}

/** HMAC-SHA256 в hex. Для хранения кодов и проверки подписи вебхука. */
fun hmacSha256(secret: String, value: String): String {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(secret.toByteArray(), "HmacSHA256"))
    return mac.doFinal(value.toByteArray()).joinToString("") { "%02x".format(it) }
}

/**
 * Сравнение за постоянное время. Обычное `!=` на строках выходит из цикла
 * на первом несовпавшем байте, и по времени ответа секрет подбирается
 * побайтово — для подписи вебхука это практично.
 */
fun constantTimeEquals(a: String?, b: String?): Boolean {
    if (a == null || b == null) return false
    return MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
}
