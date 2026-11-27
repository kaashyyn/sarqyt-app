package com.sarqyt.platform

/** Small private records, protected by Keystore/Keychain. Never falls back to plaintext. */
expect object PrivateDataStorage {
    fun load(key: String): String?
    fun save(key: String, value: String)
    fun remove(key: String)
}
