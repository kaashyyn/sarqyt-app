package com.sarqyt.server

import com.sarqyt.api.serviceFeeFor
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.KZT
import com.sarqyt.api.PaymentStatus
import com.sarqyt.model.Category
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.Payments
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.Checkout
import com.sarqyt.server.service.OrderService
import com.sarqyt.server.service.PaymentProvider
import com.sarqyt.api.PaymentProvider as ApiPaymentProvider
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Оплата боевым провайдером: резерв → платёж → подтверждение вебхуком.
 *
 * Проверяется то, что стоит денег: сумма считается сервером, повторный
 * вебхук не создаёт второй заказ, чужой платёж не виден и не подтверждается.
 */
class PaymentFlowTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:pay-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            // Ни симуляции, ни ручного режима: путь тот же, что в бою.
            "PAYMENTS_SIMULATED" -> "false"
            "PAYMENTS_MANUAL" -> "false"
            "KASPI_WEBHOOK_SECRET" -> "test-webhook-secret"
            else -> null
        }
    }

    private lateinit var orders: OrderService
    private var listingId = 0L
    private val buyer = "user-buyer"
    private val stranger = "user-stranger"

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            listOf(buyer to "buyer@example.com", stranger to "stranger@example.com").forEach { (id, mail) ->
                Users.insert {
                    it[Users.id] = id
                    it[email] = mail
                    it[firstName] = "Тест"
                    it[createdAt] = Instant.now()
                }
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
        // Боевой Kaspi здесь недоступен: спецификацию и реквизиты выдают
        // по договору. Провайдер подменяется имитацией, которая ведёт себя
        // как настоящий — отдаёт ссылку на оплату; всё, что проверяют тесты
        // ниже (сумма, идемпотентность, сверка, транзакция), от протокола
        // провайдера не зависит.
        orders = OrderService(config, provider = FakeKaspiProvider)
    }

    /** Имитация внешнего провайдера: выдаёт ссылку и ничего не решает. */
    private object FakeKaspiProvider : PaymentProvider {
        override val id = ApiPaymentProvider.KASPI
        override fun checkout(paymentId: String, amount: Int) =
            Checkout(provider = id, url = "https://pay.example.invalid/$paymentId")
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    private fun bagsLeft(): Int = transaction {
        Listings.selectAll().where { Listings.id eq listingId }.first()[Listings.bagsLeft]
    }

    private fun ordersCount(): Long = transaction { Orders.selectAll().count() }

    // ── Позитивный путь ──────────────────────────────────────

    @Test
    fun `сумму считает сервер, а не клиент`() {
        val intent = orders.initPayment(buyer, listingId)

        // 1200 за бокс + цена за сервис (serviceFeeFor(1200)). Клиент в запросе передаёт
        // только идентификатор предложения — подставить свою сумму негде.
        assertEquals(TOTAL, intent.amount)
        assertEquals(KZT, intent.currency)
        assertEquals(2, bagsLeft(), "бокс зарезервирован под платёж")
    }

    @Test
    fun `подтверждение вебхуком создаёт заказ и закрывает платёж`() {
        val intent = orders.initPayment(buyer, listingId)

        val order = orders.confirmPayment(intent.paymentId, kaspiId = "kaspi-1", paidAmount = TOTAL, paidCurrency = KZT)

        assertEquals(OrderStatus.ACTIVE, order.status)
        assertEquals(TOTAL, order.pricePaid)
        assertTrue(order.pickupCode.isNotBlank(), "без кода выдачи заказ не забрать")

        val view = orders.paymentView(buyer, intent.paymentId)
        assertEquals(PaymentStatus.SUCCESS, view.status)
        assertEquals(TOTAL, view.amount)
        assertEquals(KZT, view.currency)
        assertEquals(order.id, view.order?.id)
    }

    // ── Идемпотентность ──────────────────────────────────────

    @Test
    fun `три одинаковых вебхука дают один заказ`() {
        val intent = orders.initPayment(buyer, listingId)

        val first = orders.confirmPayment(intent.paymentId, "kaspi-1", TOTAL, KZT)
        val second = orders.confirmPayment(intent.paymentId, "kaspi-1", TOTAL, KZT)
        val third = orders.confirmPayment(intent.paymentId, "kaspi-1", TOTAL, KZT)

        assertEquals(first.id, second.id)
        assertEquals(first.id, third.id)
        assertEquals(1, ordersCount(), "повтор доставки не создаёт второй заказ")
        assertEquals(2, bagsLeft(), "и не снимает второй бокс с витрины")
    }

    @Test
    fun `повтор запроса с тем же ключом идемпотентности не резервирует второй бокс`() {
        val first = orders.initPayment(buyer, listingId, idempotencyKey = "retry-1")
        val second = orders.initPayment(buyer, listingId, idempotencyKey = "retry-1")

        assertEquals(first.paymentId, second.paymentId)
        assertEquals(2, bagsLeft(), "ретрай на плохой сети не должен съедать боксы")
    }

    // ── Безопасность ─────────────────────────────────────────

    @Test
    fun `чужой платёж не виден по идентификатору`() {
        val intent = orders.initPayment(buyer, listingId)
        orders.confirmPayment(intent.paymentId, "kaspi-1", TOTAL, KZT)

        // Идентификатор платежа мог утечь — этого не должно хватать,
        // чтобы прочитать чужой заказ вместе с кодом выдачи.
        val e = assertFailsWith<ApiException> { orders.paymentView(stranger, intent.paymentId) }
        assertEquals(404, e.status)
    }

    @Test
    fun `заниженная сумма не закрывает заказ`() {
        val intent = orders.initPayment(buyer, listingId)

        val e = assertFailsWith<ApiException> {
            orders.confirmPayment(intent.paymentId, "kaspi-1", paidAmount = 1, paidCurrency = KZT)
        }

        assertEquals(400, e.status)
        assertEquals(ErrorCode.PAYMENT_FAILED, e.code)
        assertEquals(0, ordersCount(), "заказа быть не должно")
        assertEquals(PaymentStatus.PENDING, statusOf(intent.paymentId), "платёж остаётся неоплаченным")
    }

    @Test
    fun `чужая валюта не закрывает заказ`() {
        val intent = orders.initPayment(buyer, listingId)

        val e = assertFailsWith<ApiException> {
            orders.confirmPayment(intent.paymentId, "kaspi-1", paidAmount = TOTAL, paidCurrency = "USD")
        }

        assertEquals(400, e.status)
        assertEquals(0, ordersCount(), "сумма в другой валюте — это не тенге")
    }

    @Test
    fun `номер платежа провайдера не переиспользуется между платежами`() {
        val first = orders.initPayment(buyer, listingId)
        orders.confirmPayment(first.paymentId, "kaspi-1", TOTAL, KZT)

        val second = orders.initPayment(buyer, listingId)
        val e = assertFailsWith<ApiException> {
            orders.confirmPayment(second.paymentId, "kaspi-1", TOTAL, KZT)
        }

        assertEquals(409, e.status)
        assertEquals(1, ordersCount(), "одна оплата — один заказ")
    }

    // ── Отказы ───────────────────────────────────────────────

    @Test
    fun `неизвестный платёж не подтверждается`() {
        val e = assertFailsWith<ApiException> {
            orders.confirmPayment("нет-такого", "kaspi-1", TOTAL, KZT)
        }
        assertEquals(404, e.status)
    }

    @Test
    fun `протухший резерв возвращает бокс и больше не оплачивается`() {
        val intent = orders.initPayment(buyer, listingId)
        assertEquals(2, bagsLeft())

        // Отматываем срок резерва в прошлое. Именно срок, а не создание:
        // с появлением QR его назначает провайдер, и в платеже он лежит
        // отдельным полем.
        transaction {
            Payments.update({ Payments.id eq intent.paymentId }) {
                it[Payments.expiresAt] = Instant.now().minus(5, ChronoUnit.MINUTES)
            }
        }
        val released = orders.releaseStalePayments()

        assertEquals(1, released)
        assertEquals(3, bagsLeft(), "бокс вернулся на витрину")
        val e = assertFailsWith<ApiException> {
            orders.confirmPayment(intent.paymentId, "kaspi-late", TOTAL, KZT)
        }
        assertEquals(409, e.status, "оплата после возврата бокса не должна создавать заказ")
        assertEquals(0, ordersCount())
    }

    @Test
    fun `отказ провайдера возвращает бокс`() {
        val intent = orders.initPayment(buyer, listingId)

        orders.failPayment(intent.paymentId)

        assertEquals(3, bagsLeft())
        assertEquals(PaymentStatus.FAILED, statusOf(intent.paymentId))
        assertEquals(0, ordersCount())
    }

    @Test
    fun `в платеже сохраняются провайдер, валюта и номер провайдера`() {
        val intent = orders.initPayment(buyer, listingId)
        orders.confirmPayment(intent.paymentId, "kaspi-77", TOTAL, KZT)

        transaction {
            val row = Payments.selectAll().where { Payments.id eq intent.paymentId }.first()
            assertEquals("kaspi-77", row[Payments.providerPaymentId])
            assertEquals(KZT, row[Payments.currency])
            assertNotNull(row[Payments.confirmedAt], "момент оплаты обязан быть записан")
            assertNotNull(row[Payments.orderId])
        }
    }

    @Test
    fun `платёж без подтверждения не имеет заказа`() {
        val intent = orders.initPayment(buyer, listingId)

        val view = orders.paymentView(buyer, intent.paymentId)

        assertEquals(PaymentStatus.PENDING, view.status)
        assertNull(view.order, "заказ появляется только после денег")
    }

    private fun statusOf(paymentId: String): PaymentStatus = transaction {
        Payments.selectAll().where { Payments.id eq paymentId }.first()[Payments.status]
    }
}

/** Цена бокса плюс сервисный сбор — столько платит покупатель. */
private val TOTAL = 1200 + serviceFeeFor(1200)
