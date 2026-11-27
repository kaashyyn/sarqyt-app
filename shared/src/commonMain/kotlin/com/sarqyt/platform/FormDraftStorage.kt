package com.sarqyt.platform

/** Local form text only; authentication codes and credentials are never stored here. */
expect object FormDraftStorage {
    fun load(key: String): String?
    fun save(key: String, value: String)
    fun remove(key: String)
    fun clear(prefix: String)
}
