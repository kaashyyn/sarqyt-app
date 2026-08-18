package com.sarqyt.server

import com.sarqyt.server.service.IPayClient
import com.sarqyt.server.service.ProviderPaymentStatus
import com.sarqyt.server.service.QrCreation
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Разбор ответов шлюза I-Pay и форма запроса к нему.
 *
 * Живой шлюз здесь не нужен и не годится: ключ выдаётся конкретному
 * проекту, а проверять надо ровно то, что мы делаем с его ответами —
 * включая те, которые по заказу не воспроизвести: истёкшую подписку,
 * порванную сессию кассы, обрыв связи. Все они означают одно и то же:
 * оплата уходит запасным путём, а не падает.
 */
class IPayClientTest {

    private val base = "https://ipay.invalid/int/v1"

    /** Ответ в том виде, в каком его описывает документация. */
    private val created = """
        {
          "StatusCode": 0,
          "Data": {
            "QrOperationId": 123456789,
            "QrToken": "https://pay.kaspi.kz/pay/abcd1234",
            "ExpireDate": "2026-06-11T12:00:00+05:00",
            "Status": "QrTokenCreated",
            "Amount": 1550
          }
        }
    """.trimIndent()

    private fun error(code: String) = """
        {"error": {"code": "$code", "message": "текст", "details": {"kaspiStatusCode": -300000}}}
    """.trimIndent()

    @Test
    fun `QR разбирается из ответа шлюза`() {
        val client = IPayClient("kpa_live_x", baseUrl = base, http = ScriptedHttp(200, created))

        val result = client.createQr(1550)

        val qr = assertIs<QrCreation.Created>(result)
        assertEquals("123456789", qr.operationId)
        assertEquals("https://pay.kaspi.kz/pay/abcd1234", qr.payUrl)
        assertEquals(Instant.parse("2026-06-11T07:00:00Z"), qr.expiresAt)
    }

    @Test
    fun `запрос уходит с ключом, суммой и кассой`() {
        val http = ScriptedHttp(200, created)
        IPayClient("kpa_live_x", cashierId = "cashier-uuid", baseUrl = base, http = http).createQr(1550)

        val request = http.requests.single()
        assertEquals("$base/qr", request.uri.toString())
        assertEquals("kpa_live_x", request.headers["x-api-key"])
        assertTrue(request.body.contains("\"amount\":1550"), "сумма в теле: ${request.body}")
        assertTrue(request.body.contains("\"cashier_id\":\"cashier-uuid\""), "касса в теле: ${request.body}")
    }

    @Test
    fun `с одной кассой параметр не отправляется`() {
        // Пустой cashier_id шлюз отвергает как невалидный UUID, поэтому
        // отсутствующее значение надо не отправлять, а не слать пустым.
        val http = ScriptedHttp(200, created)
        IPayClient("kpa_live_x", baseUrl = base, http = http).createQr(1550)

        assertTrue(!http.requests.single().body.contains("cashier_id"), "пустая касса не уходит")
    }

    @Test
    fun `истёкшая подписка не роняет оплату, а отдаёт код отказа`() {
        val client = IPayClient("kpa_live_x", baseUrl = base, http = ScriptedHttp(402, error("SUBSCRIPTION_EXPIRED")))

        val result = client.createQr(1550)

        assertEquals("SUBSCRIPTION_EXPIRED", assertIs<QrCreation.Unavailable>(result).code)
    }

    @Test
    fun `исчерпанный лимит платежей — тоже отказ, а не исключение`() {
        val client = IPayClient("kpa_live_x", baseUrl = base, http = ScriptedHttp(402, error("PAYMENT_LIMIT_REACHED")))

        assertEquals("PAYMENT_LIMIT_REACHED", assertIs<QrCreation.Unavailable>(client.createQr(1550)).code)
    }

    @Test
    fun `порванная сессия кассы — отказ с её кодом`() {
        // Самый вероятный отказ в бою: кто-то вошёл в Kaspi Pay
        // с телефона кассы, и шлюз потерял сессию.
        val client = IPayClient("kpa_live_x", baseUrl = base, http = ScriptedHttp(409, error("CASHIER_SESSION_EXPIRED")))

        assertEquals("CASHIER_SESSION_EXPIRED", assertIs<QrCreation.Unavailable>(client.createQr(1550)).code)
    }

    @Test
    fun `недоступная сеть — отказ, а не исключение наружу`() {
        val http = ScriptedHttp(200, created).apply { fail = true }
        val client = IPayClient("kpa_live_x", baseUrl = base, http = http)

        assertEquals(IPayClient.CODE_NETWORK, assertIs<QrCreation.Unavailable>(client.createQr(1550)).code)
    }

    @Test
    fun `QR на чужую сумму не показывается покупателю`() {
        // Если шлюз вернул сумму, отличную от запрошенной, показать такой
        // QR — значит взять с человека не те деньги. Вебхук потом отобьёт
        // платёж по несовпадению суммы, но человек уже заплатит.
        val wrong = created.replace("\"Amount\": 1550", "\"Amount\": 1")
        val client = IPayClient("kpa_live_x", baseUrl = base, http = ScriptedHttp(200, wrong))

        assertEquals(IPayClient.CODE_AMOUNT_MISMATCH, assertIs<QrCreation.Unavailable>(client.createQr(1550)).code)
    }

    @Test
    fun `ответ без ссылки на оплату — отказ`() {
        val broken = """{"StatusCode": 0, "Data": {"QrOperationId": 1}}"""
        val client = IPayClient("kpa_live_x", baseUrl = base, http = ScriptedHttp(200, broken))

        assertEquals(IPayClient.CODE_MALFORMED, assertIs<QrCreation.Unavailable>(client.createQr(1550)).code)
    }

    @Test
    fun `статусы платежа раскладываются на оплачено, ждём и потеряно`() {
        fun status(value: String) = IPayClient(
            "kpa_live_x",
            baseUrl = base,
            http = ScriptedHttp(200, """{"StatusCode": 0, "Data": {"Status": "$value"}}"""),
        ).paymentStatus("123")

        assertEquals(ProviderPaymentStatus.PAID, status("Processed"))
        assertEquals(ProviderPaymentStatus.PENDING, status("QrTokenCreated"))
        assertEquals(ProviderPaymentStatus.PENDING, status("Wait"))
        assertEquals(ProviderPaymentStatus.LOST, status("CancelledByUser"))
        assertEquals(ProviderPaymentStatus.LOST, status("Expired"))
        assertEquals(ProviderPaymentStatus.LOST, status("QrTokenDiscarded"))
    }

    @Test
    fun `недоступный шлюз не выдаёт себя за ответ о статусе`() {
        // null — «спросить не удалось». Выдумать здесь LOST значило бы
        // отобрать бокс у человека, который, может быть, уже заплатил.
        val http = ScriptedHttp(200, "").apply { fail = true }

        assertNull(IPayClient("kpa_live_x", baseUrl = base, http = http).paymentStatus("123"))
    }

    private inline fun <reified T> assertIs(value: Any?): T {
        assertTrue(value is T, "ожидали ${T::class.simpleName}, получили $value")
        return value as T
    }
}
