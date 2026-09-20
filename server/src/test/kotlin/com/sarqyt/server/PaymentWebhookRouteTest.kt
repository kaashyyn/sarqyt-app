package com.sarqyt.server

import com.sarqyt.api.serviceFeeFor
import com.sarqyt.api.Api
import com.sarqyt.api.KZT
import com.sarqyt.api.PaymentStatus
import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.Payments
import com.sarqyt.server.db.Users
import com.sarqyt.server.security.hmacSha256
import com.sarqyt.server.service.Checkout
import com.sarqyt.server.service.OrderService
import com.sarqyt.server.service.PaymentProvider
import com.sarqyt.api.PaymentProvider as ApiPaymentProvider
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
 * Вебхук провайдера на уровне HTTP: подпись, повторы, мусор в теле.
 *
 * Сервисные проверки живут в [PaymentFlowTest]; здесь важно ровно то,
 * что происходит до вызова сервиса, — пустит ли эндпоинт запрос внутрь.
 */
class PaymentWebhookRouteTest {

    private val secret = "webhook-secret-for-tests"

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:hook-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "PAYMENTS_SIMULATED" -> "false"
            "PAYMENTS_MANUAL" -> "false"
            "KASPI_WEBHOOK_SECRET" -> secret
            else -> null
        }
    }

    private lateinit var orders: OrderService
    private var listingId = 0L
    private val buyer = "user-buyer"

    private object FakeProvider : PaymentProvider {
        override val id = ApiPaymentProvider.KASPI
        override fun checkout(paymentId: String, amount: Int) = Checkout(provider = id, url = "https://pay.example.invalid/$paymentId")
    }

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Users.insert {
                it[id] = buyer
                it[email] = "buyer@example.com"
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
        orders = OrderService(config, provider = FakeProvider)
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    /**
     * Поднимается весь модуль: вебхук проверяется вместе с обработкой
     * ошибок и заголовками, то есть ровно в том виде, в каком его увидит
     * провайдер. Свой [orders] с подменённым провайдером работает с той же
     * базой — платежи, созданные им, видны роутам модуля.
     */
    private fun Application.server() = module(config)

    private suspend fun io.ktor.client.HttpClient.sendWebhook(
        body: String,
        signature: String? = null,
        timestamp: Long = Instant.now().epochSecond,
    ): HttpResponse = post(Api.Payments.WEBHOOK) {
        header("X-Kaspi-Timestamp", timestamp.toString())
        header("X-Kaspi-Signature", signature ?: hmacSha256(secret, "$timestamp.$body"))
        setBody(body)
    }

    private fun newPaymentId(): String = orders.initPayment(buyer, listingId).paymentId

    private fun ordersCount(): Long = transaction { Orders.selectAll().count() }

    private fun statusOf(paymentId: String): PaymentStatus = transaction {
        Payments.selectAll().where { Payments.id eq paymentId }.first()[Payments.status]
    }

    @Test
    fun `подписанный вебхук закрывает платёж`() = testApplication {
        application { server() }
        val paymentId = newPaymentId()

        val response = client.sendWebhook(
            """{"paymentId":"$paymentId","status":"SUCCESS","kaspiPaymentId":"kaspi-1","amount":$TOTAL,"currency":"$KZT"}""",
        )

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(PaymentStatus.SUCCESS, statusOf(paymentId))
        assertEquals(1, ordersCount())
    }

    @Test
    fun `три доставки одного события дают один заказ`() = testApplication {
        application { server() }
        val paymentId = newPaymentId()
        val body =
            """{"paymentId":"$paymentId","status":"SUCCESS","kaspiPaymentId":"kaspi-1","amount":$TOTAL,"currency":"$KZT"}"""

        repeat(3) {
            assertEquals(HttpStatusCode.OK, client.sendWebhook(body).status, "повтор обязан отвечать 200")
        }

        assertEquals(1, ordersCount(), "провайдер повторяет доставку — заказ должен остаться один")
    }

    @Test
    fun `подделанная подпись не проходит`() = testApplication {
        application { server() }
        val paymentId = newPaymentId()

        val response = client.sendWebhook(
            """{"paymentId":"$paymentId","status":"SUCCESS","amount":$TOTAL}""",
            signature = "0".repeat(64),
        )

        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals(PaymentStatus.PENDING, statusOf(paymentId))
        assertEquals(0, ordersCount())
    }

    @Test
    fun `старая метка времени не проходит — это повтор перехваченного запроса`() = testApplication {
        application { server() }
        val paymentId = newPaymentId()
        val old = Instant.now().minus(30, ChronoUnit.MINUTES).epochSecond

        val response = client.sendWebhook(
            """{"paymentId":"$paymentId","status":"SUCCESS","amount":$TOTAL}""",
            timestamp = old,
        )

        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals(0, ordersCount())
    }

    @Test
    fun `заниженная сумма отклоняется на уровне HTTP`() = testApplication {
        application { server() }
        val paymentId = newPaymentId()

        val response = client.sendWebhook(
            """{"paymentId":"$paymentId","status":"SUCCESS","kaspiPaymentId":"k-2","amount":1,"currency":"$KZT"}""",
        )

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals(0, ordersCount())
        assertEquals(PaymentStatus.PENDING, statusOf(paymentId))
    }

    @Test
    fun `нечитаемое тело не роняет сервер`() = testApplication {
        application { server() }

        val response = client.sendWebhook("это не json")

        assertEquals(HttpStatusCode.BadRequest, response.status)
    }

    @Test
    fun `слишком большое тело не читается`() = testApplication {
        application { server() }

        val response = client.sendWebhook("{\"padding\":\"${"x".repeat(9000)}\"}")

        assertEquals(HttpStatusCode.PayloadTooLarge, response.status)
    }
}

/** Цена бокса плюс сервисный сбор — столько платит покупатель. */
private val TOTAL = 1200 + serviceFeeFor(1200)
