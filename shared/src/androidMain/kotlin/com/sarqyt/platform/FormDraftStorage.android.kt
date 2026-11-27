package com.sarqyt.platform

import android.content.Context
import com.sarqyt.data.ProtectedFormDrafts

actual object FormDraftStorage {
    private val preferences get() = sarqytAppContext().getSharedPreferences("form_drafts", Context.MODE_PRIVATE)
    private val protected = ProtectedFormDrafts(
        legacy = { preferences.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap() },
        eraseLegacy = { check(preferences.edit().clear().commit()) { "Could not erase legacy drafts" } },
    )
    @Synchronized actual fun load(key: String): String? = protected.load(key)
    @Synchronized actual fun save(key: String, value: String) = protected.save(key, value)
    @Synchronized actual fun remove(key: String) = protected.remove(key)
    @Synchronized actual fun clear(prefix: String) = protected.clear(prefix)
}
