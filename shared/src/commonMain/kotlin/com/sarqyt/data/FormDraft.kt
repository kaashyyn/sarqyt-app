package com.sarqyt.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.sarqyt.platform.FormDraftStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Saves each edit immediately, independently of the screen's lifecycle. */
class FormDraft(
    private val key: String,
    private val read: (String) -> String? = FormDraftStorage::load,
    private val write: (String, String) -> Unit = FormDraftStorage::save,
    private val remove: (String) -> Unit = FormDraftStorage::remove,
) {
    private var fields by mutableStateOf(
        read(key)?.let { runCatching { Json.decodeFromString<Map<String, String>>(it) }.getOrNull() }.orEmpty(),
    )
    val hasValues: Boolean get() = fields.isNotEmpty()
    fun value(name: String, fallback: String = ""): String = fields[name] ?: fallback
    fun update(name: String, value: String) {
        if (fields[name] == value) return
        fields = fields + (name to value)
        save()
    }
    fun removeField(name: String) = removeFields { field, _ -> field == name }
    fun removeFields(predicate: (String, String) -> Boolean) {
        fields = fields.filterNot { (name, value) -> predicate(name, value) }
        if (fields.isEmpty()) remove(key) else save()
    }
    fun save() { write(key, Json.encodeToString(fields)) }
    fun clear() { fields = emptyMap(); remove(key) }
    /** A response for an old screen must not erase text entered on a reopened screen. */
    fun clearIfValue(name: String, expected: String): Boolean {
        val latest = read(key)?.let { runCatching { Json.decodeFromString<Map<String, String>>(it) }.getOrNull() }
        if (latest?.get(name) != expected) return false
        clear()
        return true
    }

    fun string(name: String, fallback: String = ""): MutableState<String> = field(name, fallback, { it }, { it })
    fun int(name: String, fallback: Int): MutableState<Int> = field(name, fallback, { it.toIntOrNull() ?: fallback }, Int::toString)
    fun boolean(name: String, fallback: Boolean): MutableState<Boolean> = field(name, fallback, { it.toBooleanStrictOrNull() ?: fallback }, Boolean::toString)
    inline fun <reified T : Enum<T>> enum(name: String): MutableState<T?> = enum(name, enumValues<T>())
    fun <T : Enum<T>> enum(name: String, values: Array<T>): MutableState<T?> = field(name, null, { raw -> values.firstOrNull { it.name == raw } }, { it?.name.orEmpty() })
    private fun <T> field(name: String, fallback: T, decode: (String) -> T, encode: (T) -> String): MutableState<T> = object : MutableState<T> {
        override var value: T
            get() = fields[name]?.let(decode) ?: fallback
            set(value) { update(name, encode(value)) }
        override fun component1(): T = value
        override fun component2(): (T) -> Unit = { value = it }
    }
}

@Composable
fun rememberFormDraft(key: String, persistent: Boolean = true): FormDraft = remember(key, persistent) {
    if (persistent) FormDraft(key) else FormDraft(key, read = { null }, write = { _, _ -> }, remove = {})
}
