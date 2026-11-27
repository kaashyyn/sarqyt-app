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

/** Encrypts persisted values; a compromised running process can still use its own keys. */
internal class EncryptedPreferences(private val name: String, private val alias: String, private val bindNames: Boolean = false) {
    private val prefs get() = sarqytAppContext().getSharedPreferences(name, Context.MODE_PRIVATE)

    @Synchronized fun save(key: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, secretKey())
            if (bindNames) updateAAD(key.toByteArray(Charsets.UTF_8))
        }
        val payload = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        check(prefs.edit().putString(key, Base64.encodeToString(payload, Base64.NO_WRAP)).commit()) {
            "Could not persist protected data"
        }
    }

    @Synchronized fun load(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        val payload = Base64.decode(stored, Base64.NO_WRAP)
        require(payload.size >= 12 + 16) { "Invalid protected data" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, payload.copyOfRange(0, 12)))
            if (bindNames) updateAAD(key.toByteArray(Charsets.UTF_8))
        }
        return String(cipher.doFinal(payload.copyOfRange(12, payload.size)), Charsets.UTF_8)
    }

    @Synchronized fun remove(key: String) {
        check(prefs.edit().remove(key).commit()) { "Could not erase protected data" }
    }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build())
            generateKey()
        }
    }
}

// Preserve the aliases and encoding used by already-installed versions.
private val session = EncryptedPreferences("sarqyt_secure", "sarqyt_session_key")
private val partner = EncryptedPreferences("sarqyt_partner_secure", "sarqyt_partner_session_key")
private val privateData = EncryptedPreferences("sarqyt_private", "sarqyt_private_key", bindNames = true)

actual object SecureTokenStore {
    actual fun save(token: String) { if (token.isBlank()) clear() else session.save("session_token", token) }
    actual fun load(): String? = session.load("session_token")
    actual fun clear() = session.remove("session_token")
}

actual object PartnerTokenStore {
    actual fun save(token: String) { if (token.isBlank()) clear() else partner.save("partner_session_token", token) }
    actual fun load(): String? = partner.load("partner_session_token")
    actual fun clear() = partner.remove("partner_session_token")
}

actual object PrivateDataStorage {
    actual fun load(key: String): String? = privateData.load(key)
    actual fun save(key: String, value: String) = privateData.save(key, value)
    actual fun remove(key: String) = privateData.remove(key)
}
