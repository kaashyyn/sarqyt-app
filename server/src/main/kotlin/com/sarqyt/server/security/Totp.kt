package com.sarqyt.server.security

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Одноразовые коды по времени (RFC 6238) — то, что показывают
 * Google Authenticator, 1Password, Aegis и любые совместимые приложения.
 *
 * Параметры — те, что эти приложения понимают без настройки: SHA-1,
 * шесть цифр, шаг 30 секунд. Секрет живёт только в окружении сервера
 * и в телефоне администратора; по сети он не ходит ни разу.
 */
object Totp {
    const val DIGITS = 6
    const val STEP_SECONDS = 30L

    /**
     * Сколько соседних шагов принимаем в каждую сторону. Один шаг — это
     * ±30 секунд на расхождение часов телефона и время на ввод кода;
     * шире окно — больше шанс у перебора.
     */
    const val WINDOW = 1

    private const val BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    /** Секрет в Base32 без пробелов и `=`, верхним регистром. */
    fun normalizeSecret(raw: String): String =
        raw.filterNot { it.isWhitespace() || it == '=' || it == '-' }.uppercase()

    fun isValidSecret(raw: String): Boolean {
        val s = normalizeSecret(raw)
        return s.isNotEmpty() && s.all { it in BASE32 }
    }

    fun decodeBase32(raw: String): ByteArray {
        val s = normalizeSecret(raw)
        val out = ByteBuffer.allocate(s.length * 5 / 8)
        var buffer = 0
        var bits = 0
        for (c in s) {
            val v = BASE32.indexOf(c)
            require(v >= 0) { "Не Base32: '$c'" }
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) {
                out.put((buffer shr (bits - 8)).toByte())
                bits -= 8
            }
        }
        return out.array()
    }

    /** Новый случайный секрет: 160 бит (рекомендация RFC 4226) в Base32, 32 символа. */
    fun generateSecret(): String {
        val bytes = ByteArray(20).also { SecureRandom().nextBytes(it) }
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                sb.append(BASE32[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) sb.append(BASE32[(buffer shl (5 - bits)) and 31])
        return sb.toString()
    }

    /** Номер 30-секундного шага для момента [epochSeconds]. */
    fun step(epochSeconds: Long): Long = Math.floorDiv(epochSeconds, STEP_SECONDS)

    /** Код для конкретного шага (RFC 4226, HOTP). */
    fun codeAt(key: ByteArray, step: Long): String {
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key, "HmacSHA1"))
        val hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array())
        val offset = hash.last().toInt() and 0x0f
        val binary = ((hash[offset].toInt() and 0x7f) shl 24) or
            ((hash[offset + 1].toInt() and 0xff) shl 16) or
            ((hash[offset + 2].toInt() and 0xff) shl 8) or
            (hash[offset + 3].toInt() and 0xff)
        var mod = 1
        repeat(DIGITS) { mod *= 10 }
        return (binary % mod).toString().padStart(DIGITS, '0')
    }

    /**
     * Шаг, которому соответствует [code], или null.
     *
     * Возвращаем именно шаг, а не «да/нет»: по нему вызывающий отсекает
     * повторное предъявление того же кода. Сравниваем все кандидаты
     * за постоянное время, не выходя из цикла на первом совпадении.
     */
    fun matchStep(secret: String, code: String, epochSeconds: Long): Long? {
        val trimmed = code.trim()
        if (trimmed.length != DIGITS || !trimmed.all(Char::isDigit)) return null
        val key = decodeBase32(secret)
        val now = step(epochSeconds)
        var matched: Long? = null
        for (delta in -WINDOW..WINDOW) {
            val candidate = now + delta
            if (MessageDigest.isEqual(codeAt(key, candidate).toByteArray(), trimmed.toByteArray())) {
                matched = candidate
            }
        }
        return matched
    }
}
