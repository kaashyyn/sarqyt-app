package com.sarqyt.data

import com.sarqyt.platform.PrivateDataStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** A single protected record also lets us erase all drafts for a signed-out account. */
internal class ProtectedFormDrafts(
    private val legacy: () -> Map<String, String>,
    private val eraseLegacy: () -> Unit,
    private val read: () -> String? = { PrivateDataStorage.load("form-drafts") },
    private val write: (String) -> Unit = { PrivateDataStorage.save("form-drafts", it) },
) {
    private fun values(): Map<String, String> {
        val saved = read()?.let { Json.decodeFromString<Map<String, String>>(it) }.orEmpty()
        val old = legacy()
        if (old.isEmpty()) return saved
        val migrated = old + saved
        write(Json.encodeToString(migrated)) // Do not erase the source if secure storage fails.
        eraseLegacy()
        return migrated
    }

    fun load(key: String): String? = values()[key]
    fun save(key: String, value: String) = write(Json.encodeToString(values() + (key to value)))
    fun remove(key: String) = write(Json.encodeToString(values() - key))
    fun clear(prefix: String) = write(Json.encodeToString(values().filterKeys { !it.startsWith(prefix) }))
}
