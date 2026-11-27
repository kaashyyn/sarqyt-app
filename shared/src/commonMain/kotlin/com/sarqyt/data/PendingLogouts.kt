package com.sarqyt.data

import com.sarqyt.platform.PrivateDataStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8

@Serializable
data class PendingLogout(val token: String, val pushToken: String? = null)

@Serializable
private data class LogoutJournal(
    val pending: List<PendingLogout> = emptyList(),
    val rejected: List<String> = emptyList(),
)

/** Durable, protected revocation outbox. Acknowledged tokens are never restored as active sessions. */
class PendingLogouts(
    private val read: () -> String?,
    private val write: (String) -> Unit,
) {
    private val mutex = Mutex()
    private val flushing = Mutex()
    private fun journal() = read()?.let { Json.decodeFromString<LogoutJournal>(it) } ?: LogoutJournal()

    fun isRejected(token: String): Boolean = token.isNotBlank() && token.encodeUtf8().sha256().hex() in journal().rejected

    suspend fun enqueue(token: String, pushToken: String? = null) = mutex.withLock {
        if (token.isBlank()) return@withLock
        val state = journal()
        val hash = token.encodeUtf8().sha256().hex()
        write(Json.encodeToString(state.copy(
            pending = state.pending.filterNot { it.token == token } + PendingLogout(token, pushToken),
            // Only fingerprints remain after acknowledgement, never expired bearer credentials.
            rejected = (state.rejected.filterNot { it == hash } + hash).takeLast(256),
        )))
    }

    suspend fun retry(send: suspend (PendingLogout) -> Boolean) {
        if (!flushing.tryLock()) return
        try {
            val snapshot = mutex.withLock { journal().pending }
            for (token in snapshot) {
                val acknowledged = try { send(token) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { false }
                if (acknowledged) mutex.withLock {
                    val latest = journal()
                    write(Json.encodeToString(latest.copy(pending = latest.pending.filterNot { it.token == token.token })))
                }
            }
        } finally { flushing.unlock() }
    }
}

object SessionLogouts {
    val consumer = protectedQueue("consumer-logouts")
    val partner = protectedQueue("partner-logouts")
    private fun protectedQueue(key: String) = PendingLogouts(
        read = { PrivateDataStorage.load(key) },
        write = { PrivateDataStorage.save(key, it) },
    )
}
