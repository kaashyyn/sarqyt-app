package com.sarqyt.server.pos

import kotlinx.serialization.json.*
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.math.BigDecimal
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Flow

internal fun posHttpClient(): HttpClient = HttpClient.newBuilder()
    .connectTimeout(Duration.ofSeconds(5))
    .followRedirects(HttpClient.Redirect.NEVER)
    .build()

/** Only fixed vendor endpoints call this. Never log requests: Poster requires a secret in its query. */
internal class PosReadHttp(private val http: HttpClient = posHttpClient()) {
    fun json(request: HttpRequest, authenticationRequest: Boolean = false): JsonObject {
        try {
            val response = http.send(request, HttpResponse.BodyHandler { info ->
                if (info.statusCode() == 200) LimitedPosBodySubscriber()
                else HttpResponse.BodySubscribers.replacing("")
            })
            when (response.statusCode()) {
                200 -> Unit
                400 -> throw PosFailure(if (authenticationRequest) PosFailure.Kind.AUTHENTICATION else PosFailure.Kind.UNAVAILABLE)
                401, 403 -> throw PosFailure(PosFailure.Kind.AUTHENTICATION)
                429 -> throw PosFailure(PosFailure.Kind.RATE_LIMITED)
                else -> throw PosFailure(PosFailure.Kind.UNAVAILABLE)
            }
            return posParse { Json.parseToJsonElement(response.body()).jsonObject }
        } catch (failure: PosFailure) {
            throw failure
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw PosFailure(PosFailure.Kind.UNAVAILABLE)
        } catch (_: Exception) {
            // URI, request headers and vendor response may all contain secrets.
            throw PosFailure(PosFailure.Kind.UNAVAILABLE)
        }
    }
}

internal fun posRequest(url: String): HttpRequest.Builder = HttpRequest.newBuilder(URI.create(url))
    .timeout(Duration.ofSeconds(15))
    .header("Accept", "application/json")

internal fun posEncode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8)

internal inline fun <T> posParse(block: () -> T): T = try {
    block()
} catch (failure: PosFailure) {
    throw failure
} catch (_: Exception) {
    throw PosFailure(PosFailure.Kind.INVALID_RESPONSE)
}

/** Vendor IDs may be JSON strings or integers; booleans and decimal IDs are rejected. */
internal fun JsonObject.posId(key: String): String = posText(key)?.also {
    require(it.isNotBlank() && it.length <= 200)
} ?: throw PosFailure(PosFailure.Kind.INVALID_RESPONSE)

internal fun JsonObject.posText(key: String): String? {
    val value = this[key] ?: return null
    if (value is JsonNull) return null
    require(value is JsonPrimitive)
    require(value.isString || value.content.matches(Regex("[0-9]+")))
    return value.content
}

internal fun JsonObject.posArray(key: String, optional: Boolean = false): JsonArray {
    val value = this[key]
    if (optional && (value == null || value is JsonNull)) return JsonArray(emptyList())
    return value as JsonArray
}

internal fun JsonObject.posFlag(key: String, default: Boolean = false): Boolean {
    val value = this[key] ?: return default
    require(value is JsonPrimitive)
    return when (value.content) {
        "1", "true" -> true
        "0", "false" -> false
        else -> throw PosFailure(PosFailure.Kind.INVALID_RESPONSE)
    }
}

/** Normalize exact amounts without floating point or unbounded exponent expansion. */
internal fun posPrice(value: JsonElement?, minorUnits: Boolean = false): String? {
    if (value == null || value is JsonNull) return null
    require(value is JsonPrimitive && value.content.length <= 64)
    val decimal = BigDecimal(value.content)
    require(decimal.signum() >= 0 && decimal.precision() <= 30 && decimal.scale() in -12..12)
    if (minorUnits) require(decimal.stripTrailingZeros().scale() <= 0)
    return (if (minorUnits) decimal.movePointLeft(2) else decimal).toPlainString()
}

/** Stable, sanitized failure. Provider payloads and network exception causes stay private. */
class PosFailure(val kind: Kind) : RuntimeException(kind.name) {
    enum class Kind { AUTHENTICATION, ORGANIZATION_ACCESS, MENU_ACCESS, RATE_LIMITED, UNAVAILABLE, INVALID_RESPONSE }
}

internal data class PosHttpReply(val status: Int, val body: String) {
    override fun toString() = "PosHttpReply(status=$status, body=[redacted])"
}

internal const val MAX_POS_BODY_BYTES = 5 * 1024 * 1024

internal class LimitedPosBodySubscriber : HttpResponse.BodySubscriber<String> {
    private val result = CompletableFuture<String>()
    private val bytes = ByteArrayOutputStream()
    private lateinit var subscription: Flow.Subscription

    override fun getBody() = result
    override fun onSubscribe(value: Flow.Subscription) {
        subscription = value
        subscription.request(1)
    }
    override fun onNext(buffers: List<ByteBuffer>) {
        if (result.isDone) return
        val size = buffers.sumOf { it.remaining().toLong() }
        if (size + bytes.size() > MAX_POS_BODY_BYTES) {
            subscription.cancel()
            result.completeExceptionally(PosFailure(PosFailure.Kind.INVALID_RESPONSE))
            return
        }
        buffers.forEach { buffer ->
            val chunk = ByteArray(buffer.remaining())
            buffer.get(chunk)
            bytes.write(chunk)
        }
        subscription.request(1)
    }
    override fun onError(error: Throwable) {
        result.completeExceptionally(PosFailure(PosFailure.Kind.UNAVAILABLE))
    }
    override fun onComplete() {
        result.complete(bytes.toString(Charsets.UTF_8))
    }
}

