package com.sarqyt.data

import com.sarqyt.model.Order
import com.sarqyt.model.UserProfile
import com.sarqyt.platform.PrivateDataStorage
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8

@Serializable
internal data class PersonalCache(
    val session: String,
    val user: UserProfile,
    val orders: List<Order>,
)

/** Bounded offline cache. The JWT itself stays in its separate credential slot. */
class PrivateAccountCache(
    private val read: () -> String? = { PrivateDataStorage.load("consumer-cache") },
    private val write: (String) -> Unit = { PrivateDataStorage.save("consumer-cache", it) },
    private val remove: () -> Unit = { PrivateDataStorage.remove("consumer-cache") },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var lastWritten: String? = null

    internal fun load(token: String): PersonalCache? {
        if (token.isBlank()) { clear(); return null }
        // Storage errors propagate; never restore old plaintext after a Keychain failure.
        val encoded = read() ?: return null
        val cached = runCatching { json.decodeFromString<PersonalCache>(encoded) }.getOrNull()
        if (cached?.session != token.encodeUtf8().sha256().hex()) { clear(); return null }
        lastWritten = encoded
        return cached
    }

    fun save(token: String, user: UserProfile, orders: List<Order>) {
        if (token.isBlank()) { clear(); return }
        val active = orders.filter { it.status == com.sarqyt.model.OrderStatus.ACTIVE }
        var bounded = (active + orders.filterNot { it.status == com.sarqyt.model.OrderStatus.ACTIVE }).take(100)
        var encoded: String
        do {
            encoded = json.encodeToString(PersonalCache(token.encodeUtf8().sha256().hex(), user, bounded))
            if (encoded.encodeToByteArray().size <= 128 * 1024) break
            check(bounded.isNotEmpty()) { "Profile exceeds private cache limit" }
            bounded = bounded.dropLast(1)
        } while (true)
        if (encoded != lastWritten) { write(encoded); lastWritten = encoded }
    }

    fun clear() { remove(); lastWritten = null }
}
