package com.sarqyt.platform

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val PREFS = "sarqyt_secure"
private const val PREF_KEY = "session_token"
private const val KEY_ALIAS = "sarqyt_session_key"
private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val IV_LENGTH = 12
private const val TAG_BITS = 128

/**
 * Токен шифруется ключом из Android Keystore: сам ключ не покидает
 * защищённое хранилище (на большинстве устройств — аппаратное), а в файле
 * настроек лежит только шифртекст. Дамп памяти или чтение /data чужим
 * процессом больше не даёт готовую сессию.
 */
actual object SecureTokenStore {

    private val prefs get() = sarqytAppContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    actual fun save(token: String) {
        if (token.isBlank()) {
            clear()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.doFinal(token.toByteArray())
        val payload = cipher.iv + encrypted
        prefs.edit().putString(PREF_KEY, Base64.encodeToString(payload, Base64.NO_WRAP)).apply()
    }

    actual fun load(): String? {
        val stored = prefs.getString(PREF_KEY, null) ?: return null
        return runCatching {
            val payload = Base64.decode(stored, Base64.NO_WRAP)
            val iv = payload.copyOfRange(0, IV_LENGTH)
            val body = payload.copyOfRange(IV_LENGTH, payload.size)
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
            }
            String(cipher.doFinal(body))
        }.getOrElse {
            // Ключ пересоздан (переустановка, сброс) — расшифровать нечем.
            // Молча просим войти заново, а не роняем запуск приложения.
            clear()
            null
        }
    }

    actual fun clear() {
        prefs.edit().remove(PREF_KEY).apply()
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }
}

private const val PARTNER_PREFS = "sarqyt_partner_secure"
private const val PARTNER_PREF_KEY = "partner_session_token"
private const val PARTNER_KEY_ALIAS = "sarqyt_partner_session_key"

actual object PartnerTokenStore {
    private val prefs get() = sarqytAppContext().getSharedPreferences(PARTNER_PREFS, Context.MODE_PRIVATE)

    actual fun save(token: String) {
        if (token.isBlank()) return clear()
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val payload = cipher.iv + cipher.doFinal(token.toByteArray())
        prefs.edit().putString(PARTNER_PREF_KEY, Base64.encodeToString(payload, Base64.NO_WRAP)).apply()
    }

    actual fun load(): String? {
        val stored = prefs.getString(PARTNER_PREF_KEY, null) ?: return null
        return runCatching {
            val payload = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, payload.copyOfRange(0, IV_LENGTH)))
            }
            String(cipher.doFinal(payload.copyOfRange(IV_LENGTH, payload.size)))
        }.getOrElse { clear(); null }
    }

    actual fun clear() { prefs.edit().remove(PARTNER_PREF_KEY).apply() }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(PARTNER_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(PARTNER_KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build())
            generateKey()
        }
    }
}
