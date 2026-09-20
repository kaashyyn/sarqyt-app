package com.sarqyt.server

import com.sarqyt.api.serviceFeeFor
import com.sarqyt.api.Api
import com.sarqyt.api.PaymentStatus
import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.Payments
import com.sarqyt.server.db.Users
import com.sarqyt.server.security.hmacSha256
import com.sarqyt.server.service.IPayClient
import com.sarqyt.server.service.IPayProvider
import com.sarqyt.server.service.ManualKaspiProvider
import com.sarqyt.server.service.OrderService
import com.sarqyt.server.service.ProviderPaymentStatus
import com.sarqyt.server.service.QrCreation
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.testing.testApplication
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Вебхук I-Pay на уровне HTTP.
 *
 * Отличий от вебхука Kaspi два, и оба проверяются здесь. Подпись
 * считается от голого тела и без метки времени — значит, от повтора
 * защищает только идемпотентность. И приходит в нём номер операции
 * шлюза, а не наш идентификатор платежа: связь держится на том, что
 * номер сохранён при создании ссылки.
 */
class IPayWebhookRouteTest {

    private val secret = "ipay-webhook-secret"

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:ipayhook-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "PAYMENTS_SIMULATED" -> "false"
            "PAYMENTS_MANUAL" -> "true"
            "IPAY_ENABLED" -> "true"
            "IPAY_API_KEY" -> "kpa_live_test"
            "IPAY_WEBHOOK_SECRET" -> secret
            // Адрес заведомо никуда не ведёт: модуль поднимает своего
            // клиента шлюза, и он не должен ходить в настоящий I-Pay.
            "IPAY_API_URL" -> "https://ipay.invalid/int/v1"
            else -> null
        }
    }

    /** Шлюз, выдающий предсказуемый QR: сеть в этом тесте не участвует. */
    private class FakeIPay : IPayClient(apiKey = "kpa_live_test", baseUrl = "https://ipay.invalid/int/v1") {
        override fun createQr(amount: Int) = QrCreation.Created(OPERATION, "https://pay.kaspi.kz/pay/x", null)
        override fun paymentStatus(operationId: String): ProviderPaymentStatus? = null
    }

    private companion object {
        const val OPERATION = "987654321"
        const val BUYER = "user-buyer"
        val TOTAL = 1200 + serviceFeeFor(1200)
    }

    private lateinit var orders: OrderService
    private var listingId = 0L

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Users.insert {
                it[id] = BUYER
                it[email] = "buyer@example.com"
                it[phone] = "+77001234567"
                it[createdAt] = Instant.now()
            }
            Merchants.insert {
                it[id] = "mch-1"
                it[name] = "Пекарня"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = "https://example.invalid/x.jpg"
                it[serviceFee] = 350
                it[createdAt] = Instant.now()
            }
            listingId = Listings.insertAndGetId {
                it[merchantId] = "mch-1"
                it[description] = "Бокс"
                it[price] = 1200
                it[oldPrice] = 4000
                it[bagsTotal] = 3
                it[bagsLeft] = 3
                it[pickupFrom] = Instant.now()
                it[pickupTo] = Instant.now().plus(2, ChronoUnit.HOURS)
                it[createdAt] = Instant.now()
            }.value
        }
        orders = OrderService(
            config,
            provider = IPayProvider(client = FakeIPay(), fallback = ManualKaspiProvider),
        )
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    private fun Application.server() = module(config)

    private suspend fun io.ktor.client.HttpClient.sendWebhook(
        body: String,
        signature: String? = null,
    ): HttpResponse = post(Api.Payments.IPAY_WEBHOOK) {
        header("X-Webhook-Signature", signature ?: "sha256=" + hmacSha256(secret, body))
        setBody(body)
    }

    private fun success(operation: String = OPERATION, amount: Int = TOTAL) =
        """{"event":"payment.success","paymentId":"$operation","type":"qr","status":"Processed","amount":$amount}"""

    private fun newPayment(): String = orders.initPayment(BUYER, listingId).paymentId

    private fun ordersCount(): Long = transaction { Orders.selectAll().count() }

    private fun statusOf(paymentId: String): PaymentStatus = transaction {
        Payments.selectAll().where { Payments.id eq paymentId }.first()[Payments.status]
    }

    private fun bagsLeft(): Int = transaction {
        Listings.selectAll().where { Listings.id eq listingId }.first()[Listings.bagsLeft]
    }

    @Test
    fun `подписанный вебхук закрывает платёж по номеру операции шлюза`() = testApplication {
        application { server() }
        val paymentId = newPayment()

        val response = client.sendWebhook(success())

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(PaymentStatus.SUCCESS, statusOf(paymentId))
        assertEquals(1, ordersCount())
    }

    @Test
    fun `подделанная подпись не проходит`() = testApplication {
        application { server() }
        val paymentId = newPayment()

        val response = client.sendWebhook(success(), signature = "sha256=" + "0".repeat(64))

        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals(PaymentStatus.PENDING, statusOf(paymentId))
        assertEquals(0, ordersCount())
    }

    @Test
    fun `подпись без префикса sha256 не проходит`() = testApplication {
        // Префикс — часть подписываемого значения по документации шлюза.
        // Принимать голый hex значит принимать две разные схемы сразу.
        application { server() }
        newPayment()

        val body = success()
        val response = client.sendWebhook(body, signature = hmacSha256(secret, body))

        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals(0, ordersCount())
    }

    @Test
    fun `три доставки одного события дают один заказ`() = testApplication {
        // Метки времени в подписи нет, поэтому повтор перехваченного
        // запроса валиден вечно — от него защищает только это.
        application { server() }
        newPayment()

        repeat(3) {
            assertEquals(HttpStatusCode.OK, client.sendWebhook(success()).status, "повтор обязан отвечать 200")
        }

        assertEquals(1, ordersCount())
    }

    @Test
    fun `истёкший QR возвращает бокс на витрину`() = testApplication {
        application { server() }
        val paymentId = newPayment()
        assertEquals(2, bagsLeft())

        val body = """{"event":"payment.expired","paymentId":"$OPERATION","type":"qr","status":"Expired"}"""
        val response = client.sendWebhook(body)

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(PaymentStatus.FAILED, statusOf(paymentId))
        assertEquals(3, bagsLeft())
        assertEquals(0, ordersCount())
    }

    @Test
    fun `отказ покупателя возвращает бокс на витрину`() = testApplication {
        application { server() }
        val paymentId = newPayment()

        val body = """{"event":"payment.failed","paymentId":"$OPERATION","type":"qr","status":"CancelledByUser"}"""
        client.sendWebhook(body)

        assertEquals(PaymentStatus.FAILED, statusOf(paymentId))
        assertEquals(3, bagsLeft())
    }

    @Test
    fun `заниженная сумма не закрывает заказ`() = testApplication {
        application { server() }
        val paymentId = newPayment()

        val response = client.sendWebhook(success(amount = 1))

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals(PaymentStatus.PENDING, statusOf(paymentId))
        assertEquals(0, ordersCount())
    }

    @Test
    fun `чужая операция не роняет вебхук и не заставляет шлюз ретраить`() = testApplication {
        // Тот же проект шлюза могут использовать и вручную, из кабинета.
        // Такое уведомление — не атака и не ошибка: подпись верна, просто
        // операция не наша. Ответить ошибкой значит обречь шлюз на повторы.
        application { server() }
        val paymentId = newPayment()

        val response = client.sendWebhook(success(operation = "111111"))

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(PaymentStatus.PENDING, statusOf(paymentId))
        assertEquals(0, ordersCount())
    }

    @Test
    fun `нечитаемое тело отклоняется после проверки подписи`() = testApplication {
        application { server() }

        val response = client.sendWebhook("{не json")

        assertEquals(HttpStatusCode.BadRequest, response.status)
    }
}
