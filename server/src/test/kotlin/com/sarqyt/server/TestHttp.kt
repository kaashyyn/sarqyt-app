package com.sarqyt.server

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpHeaders
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.ByteBuffer
import java.util.Optional
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Flow
import javax.net.ssl.SSLSession

/** Что записал о запросе [ScriptedHttp]. */
data class RecordedRequest(
    val uri: URI,
    val method: String,
    val body: String,
    val headers: Map<String, String>,
)

/**
 * HTTP-клиент, отвечающий по сценарию.
 *
 * Нужен там, где за сетью стоит чужой платёжный шлюз: ключ выдаётся
 * только настоящему проекту, а проверять надо как раз то, что мы делаем
 * с его ответами — включая те, которые в живой системе не воспроизвести
 * по заказу (истёкшая подписка, порванная сессия кассы, обрыв связи).
 *
 * Ответы отдаются по очереди; последний повторяется, если запросов
 * оказалось больше. [fail] заставляет клиент бросить IOException —
 * так выглядит недоступная сеть.
 */
class ScriptedHttp(private val responses: List<Pair<Int, String>>) : HttpClient() {

    constructor(status: Int, body: String) : this(listOf(status to body))

    /** Все запросы в порядке отправки. */
    val requests = mutableListOf<RecordedRequest>()

    /** Сеть недоступна: каждый запрос заканчивается исключением. */
    var fail: Boolean = false

    val calls: Int get() = requests.size

    override fun <T : Any?> send(
        request: HttpRequest,
        handler: HttpResponse.BodyHandler<T>,
    ): HttpResponse<T> {
        requests += RecordedRequest(
            uri = request.uri(),
            method = request.method(),
            body = request.bodyPublisher().map(::readBody).orElse(""),
            // Имена приводятся к нижнему регистру: в HTTP они
            // регистронезависимы, и тест не должен угадывать написание.
            headers = request.headers().map()
                .map { (name, values) -> name.lowercase() to values.firstOrNull().orEmpty() }
                .toMap(),
        )
        if (fail) throw java.io.IOException("сеть недоступна")

        val (status, body) = responses[minOf(requests.size - 1, responses.size - 1)]
        @Suppress("UNCHECKED_CAST")
        return FakeResponse(status, body, request) as HttpResponse<T>
    }

    /**
     * Тело запроса из BodyPublisher.
     *
     * Публикатор отдаёт байты подписчику асинхронно, поэтому дождаться
     * его приходится явно: без ожидания тест иногда видел пустое тело.
     */
    private fun readBody(publisher: HttpRequest.BodyPublisher): String {
        val chunks = mutableListOf<ByteBuffer>()
        val done = CountDownLatch(1)
        publisher.subscribe(object : Flow.Subscriber<ByteBuffer> {
            override fun onSubscribe(subscription: Flow.Subscription) = subscription.request(Long.MAX_VALUE)
            override fun onNext(item: ByteBuffer) { chunks += item }
            override fun onError(throwable: Throwable) = done.countDown()
            override fun onComplete() = done.countDown()
        })
        done.await()
        return chunks.joinToString("") { Charsets.UTF_8.decode(it).toString() }
    }

    // Остальное HttpClient не используется — реализовано заглушками.
    override fun cookieHandler() = Optional.empty<java.net.CookieHandler>()
    override fun connectTimeout() = Optional.empty<java.time.Duration>()
    override fun followRedirects() = Redirect.NEVER
    override fun proxy() = Optional.empty<java.net.ProxySelector>()
    override fun sslContext() = javax.net.ssl.SSLContext.getDefault()
    override fun sslParameters() = javax.net.ssl.SSLParameters()
    override fun authenticator() = Optional.empty<java.net.Authenticator>()
    override fun version() = Version.HTTP_1_1
    override fun executor() = Optional.empty<java.util.concurrent.Executor>()
    override fun <T : Any?> sendAsync(
        request: HttpRequest,
        handler: HttpResponse.BodyHandler<T>,
    ) = throw UnsupportedOperationException()
    override fun <T : Any?> sendAsync(
        request: HttpRequest,
        handler: HttpResponse.BodyHandler<T>,
        pushPromiseHandler: HttpResponse.PushPromiseHandler<T>?,
    ) = throw UnsupportedOperationException()

    private class FakeResponse(
        private val status: Int,
        private val body: String,
        private val request: HttpRequest,
    ) : HttpResponse<String> {
        override fun statusCode() = status
        override fun request() = request
        override fun previousResponse() = Optional.empty<HttpResponse<String>>()
        override fun headers(): HttpHeaders = HttpHeaders.of(emptyMap()) { _, _ -> true }
        override fun body() = body
        override fun sslSession() = Optional.empty<SSLSession>()
        override fun uri(): URI = request.uri()
        override fun version() = HttpClient.Version.HTTP_1_1
    }
}
