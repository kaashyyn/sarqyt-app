package com.sarqyt.server

import com.sarqyt.server.service.KaspiShopClient
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpHeaders
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import javax.net.ssl.SSLSession
import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Разбор ответа API Магазина и форма запроса.
 *
 * Живой Kaspi здесь не нужен и не годится: проверяется, что мы просим
 * ровно оплаченные заказы за нужное окно и не роняем сверку на ответе
 * неожиданной формы. Сеть подменена, потому что токен выдаётся только
 * настоящему магазину.
 */
class KaspiShopClientTest {

    /** Запоминает запрос и отдаёт заранее заданный ответ. */
    private class FakeHttp(
        private val status: Int,
        private val body: String,
    ) : HttpClient() {
        var lastUri: URI? = null
        var lastToken: String? = null

        override fun <T : Any?> send(
            request: HttpRequest,
            handler: HttpResponse.BodyHandler<T>,
        ): HttpResponse<T> {
            lastUri = request.uri()
            lastToken = request.headers().firstValue("X-Auth-Token").orElse(null)
            @Suppress("UNCHECKED_CAST")
            return FakeResponse(status, body, request) as HttpResponse<T>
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
    }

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

    /** Ответ в том виде, в каком его описывает документация Kaspi. */
    private val sample = """
        {
          "data": [{
            "type": "orders",
            "id": "orderID",
            "attributes": {
              "code": "ordercode",
              "totalPrice": 1350,
              "customer": {"firstName": "Иван", "lastName": "Иванов", "cellPhone": "7770000000"},
              "state": "PICKUP",
              "status": "APPROVED_BY_BANK",
              "creationDate": 1479470446241
            }
          }],
          "meta": {"pageCount": 1, "totalCount": 1}
        }
    """.trimIndent()

    @Test
    fun `оплаченные заказы разбираются из ответа`() {
        val http = FakeHttp(200, sample)
        val client = KaspiShopClient("secret-token", "https://kaspi.invalid/shop/api/v2", http)

        val orders = client.paidOrdersSince(java.time.Instant.ofEpochMilli(1_479_000_000_000))

        assertEquals(1, orders.size)
        val order = orders.first()
        assertEquals("orderID", order.id)
        assertEquals("ordercode", order.code)
        assertEquals(1350, order.totalPrice)
        assertEquals("7770000000", order.customerPhone)
    }

    @Test
    fun `запрос уходит с токеном и фильтром по оплаченным`() {
        val http = FakeHttp(200, sample)
        val client = KaspiShopClient("secret-token", "https://kaspi.invalid/shop/api/v2", http)

        client.paidOrdersSince(java.time.Instant.ofEpochMilli(1_479_000_000_000))

        assertEquals("secret-token", http.lastToken)
        val uri = http.lastUri.toString()
        assertTrue(uri.contains("filter[orders][status]=APPROVED_BY_BANK"), "просим только оплаченные: $uri")
        assertTrue(uri.contains("1479000000000"), "и только за нужное окно: $uri")
    }

    @Test
    fun `ошибка Магазина не роняет сверку`() {
        // 401 при протухшем токене — обычное дело; сверка должна пропустить
        // круг, а не уронить сервер и не закрыть платежи вслепую.
        val client = KaspiShopClient("stale", "https://kaspi.invalid/shop/api/v2", FakeHttp(401, "nope"))

        assertEquals(emptyList(), client.paidOrdersSince(java.time.Instant.now()))
    }

    @Test
    fun `заказ без обязательных полей пропускается, остальные разбираются`() {
        val mixed = """
            {"data": [
              {"type": "orders", "id": "bad", "attributes": {"code": "no-total"}},
              {"type": "orders", "id": "good", "attributes": {
                "code": "ok", "totalPrice": 700, "creationDate": 1479470446241,
                "customer": {"cellPhone": "7010000000"}}}
            ]}
        """.trimIndent()
        val client = KaspiShopClient("t", "https://kaspi.invalid/shop/api/v2", FakeHttp(200, mixed))

        val orders = client.paidOrdersSince(java.time.Instant.now())

        assertEquals(1, orders.size)
        assertEquals("ok", orders.first().code)
    }

    @Test
    fun `не-JSON в ответе не роняет сверку`() {
        val client = KaspiShopClient("t", "https://kaspi.invalid/shop/api/v2", FakeHttp(200, "<html>502</html>"))

        assertEquals(emptyList(), client.paidOrdersSince(java.time.Instant.now()))
    }
}
