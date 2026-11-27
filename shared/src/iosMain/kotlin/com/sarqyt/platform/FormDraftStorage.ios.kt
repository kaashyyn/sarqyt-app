package com.sarqyt.platform

import com.sarqyt.data.ProtectedFormDrafts
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSRecursiveLock

actual object FormDraftStorage {
    private const val PREFIX = "form_draft."
    private val lock = NSRecursiveLock()
    private fun legacyKeys() = NSUserDefaults.standardUserDefaults.dictionaryRepresentation().keys
        .filterIsInstance<String>().filter { it.startsWith(PREFIX) }
    private val protected = ProtectedFormDrafts(
        legacy = { legacyKeys().mapNotNull { key -> NSUserDefaults.standardUserDefaults.stringForKey(key)?.let { key.removePrefix(PREFIX) to it } }.toMap() },
        eraseLegacy = { legacyKeys().forEach { NSUserDefaults.standardUserDefaults.removeObjectForKey(it) } },
    )
    private fun <T> locked(action: () -> T): T {
        lock.lock()
        try { return action() } finally { lock.unlock() }
    }
    actual fun load(key: String): String? = locked { protected.load(key) }
    actual fun save(key: String, value: String) = locked { protected.save(key, value) }
    actual fun remove(key: String) = locked { protected.remove(key) }
    actual fun clear(prefix: String) = locked { protected.clear(prefix) }
}
