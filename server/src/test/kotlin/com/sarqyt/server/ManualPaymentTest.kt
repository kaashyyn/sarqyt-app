package com.sarqyt.server

import com.sarqyt.api.ErrorCode
import com.sarqyt.api.PaymentStatus
import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Payments
import com.sarqyt.server.db.Users
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.service.AdminService
import com.sarqyt.server.service.OrderService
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
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Оплата удалённым счётом Kaspi Pay: покупатель резервирует бокс,
 * счёт выставляет человек, подтверждение приходит из админки.
 *
 * Главное, что тут проверяется, — что бокс не уходит бесплатно:
 * резерв без подтверждения заказом не становится.
 */
class ManualPaymentTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:manual-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "PAYMENTS_SIMULATED" -> "false"
            "PAYMENTS_MANUAL" -> "true"
            else -> null
        }
    }

    private lateinit var orders: OrderService
    private lateinit var admin: AdminService
    private var listingId = 0L
    private val userId = "user-1"
    private val noPhoneUserId = "user-2"

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Users.insert {
                it[id] = userId
                it[email] = "guest@example.com"
                it[phone] = "+77001234567"
                it[firstName] = "Таир"
                it[createdAt] = Instant.now()
            }
            // Аккаунт без телефона: после переезда на почту это норма,
            // и заказ такого человека не должен молча зависнуть.
            Users.insert {
                it[id] = noPhoneUserId
                it[email] = "nophone@example.com"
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
                it[price] = 1000
                it[oldPrice] = 3000
                it[bagsTotal] = 2
                it[bagsLeft] = 2
                it[pickupFrom] = Instant.now()
                it[pickupTo] = Instant.now().plus(2, ChronoUnit.HOURS)
                it[createdAt] = Instant.now()
            }.value
        }
        orders = OrderService(config)
        admin = AdminService(config, Monitoring(secretSegment = ""), orders)
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    private fun bagsLeft(): Int = transaction {
        Listings.selectAll().where { Listings.id eq listingId }.first()[Listings.bagsLeft]
    }

    @Test
    fun `в ручном режиме ссылки на оплату нет, а номер для счёта есть`() {
        val intent = orders.initPayment(userId, listingId)

        assertTrue(intent.manual, "клиент должен знать, что платить самому негде")
        assertEquals("", intent.kaspiUrl, "ссылки для самостоятельной оплаты не существует")
        assertEquals("+77001234567", intent.invoicePhone)
        assertEquals(1380, intent.amount, "1000 за бокс + цена за сервис 350 + 3% от 1000")
    }

    @Test
    fun `повтор по тому же ключу отдаёт тот же платёж и тот же номер`() {
        val first = orders.initPayment(userId, listingId, idempotencyKey = "retry-1")

        val again = orders.initPayment(userId, listingId, idempotencyKey = "retry-1")

        assertEquals(first.paymentId, again.paymentId, "повтор не должен заводить второй платёж")
        assertEquals(1, bagsLeft(), "и не должен резервировать второй бокс")
        // Раньше ответ на повтор уходил с пустым номером, и приложение
        // после ретрая на плохой сети перестраивало экран без единственного
        // места, где показан номер для счёта.
        assertEquals("+77001234567", again.invoicePhone)
    }

    @Test
    fun `в ответе есть срок, сколько бокс держится за покупателем`() {
        val intent = orders.initPayment(userId, listingId)

        // Клиент по этому сроку опрашивает статус: с зашитыми у себя
        // тремя минутами он объявлял оплату непрошедшей, пока платёж
        // был жив ещё час с лишним.
        assertEquals(orders.paymentTtlMinutes.toInt(), intent.expiresInMinutes)
        assertTrue(intent.expiresInMinutes > 0)
    }

    @Test
    fun `без телефона заказ не оформляется — счёт выставлять некуда`() {
        val e = assertFailsWith<ApiException> { orders.initPayment(noPhoneUserId, listingId) }

        assertEquals(400, e.status)
        assertEquals(ErrorCode.PHONE_REQUIRED, e.code)
        assertEquals(2, bagsLeft(), "бокс не должен уходить с витрины из-за отказа")
    }

    @Test
    fun `резерв без подтверждения заказом не становится`() {
        orders.initPayment(userId, listingId)

        assertEquals(1, bagsLeft(), "бокс зарезервирован")
        val paid = transaction {
            Payments.selectAll().where { Payments.status eq PaymentStatus.SUCCESS }.count()
        }
        assertEquals(0, paid, "никто не платил — заказа быть не должно")
    }

    @Test
    fun `подтверждение из админки создаёт заказ с кодом выдачи`() {
        val intent = orders.initPayment(userId, listingId)

        val order = orders.confirmPayment(intent.paymentId, kaspiId = "manual")

        assertTrue(order.pickupCode.isNotBlank())
        assertEquals(1380, order.pricePaid)
        assertEquals(1, bagsLeft())
    }

    @Test
    fun `очередь на счёт показывает всё, что нужно для выставления`() {
        orders.initPayment(userId, listingId)

        val pending = admin.pendingPayments(orders.paymentTtlMinutes)

        assertEquals(1, pending.size)
        val p = pending.first()
        assertEquals("+77001234567", p.customerPhone, "номер нужен целиком: по нему выставляют счёт")
        assertEquals("Таир", p.customerName)
        assertEquals(1380, p.amount)
        assertEquals("Пекарня", p.merchant)
        assertTrue(p.expiresInMinutes > 0, "должно быть видно, сколько осталось до возврата бокса")
    }

    @Test
    fun `подтверждённый платёж уходит из очереди`() {
        val intent = orders.initPayment(userId, listingId)
        orders.confirmPayment(intent.paymentId, kaspiId = "manual")

        assertEquals(0, admin.pendingPayments(orders.paymentTtlMinutes).size)
    }

    @Test
    fun `отмена возвращает бокс на витрину`() {
        val intent = orders.initPayment(userId, listingId)
        assertEquals(1, bagsLeft())

        orders.failPayment(intent.paymentId)

        assertEquals(2, bagsLeft(), "не дождались оплаты — бокс должен вернуться")
        assertEquals(0, admin.pendingPayments(orders.paymentTtlMinutes).size)
    }

    @Test
    fun `ручному режиму не нужен секрет вебхука`() {
        // Проверка Config: вебхука в этом режиме нет вовсе, требовать
        // секрет подписи не от кого — а раньше сервер бы не стартовал.
        val c = Config.fromEnv { key ->
            when (key) {
                "PAYMENTS_SIMULATED" -> "false"
                "PAYMENTS_MANUAL" -> "true"
                "JWT_SECRET" -> "x".repeat(40)
                "CORS_HOSTS" -> "sarqytapp.com"
                // Почта настоящая: иначе сработает более общая проверка
                // про демо-режим и до вебхука дело не дойдёт.
                "EMAIL_API_KEY" -> "re_test"
                "EMAIL_FROM" -> "Sarqyt <no@sarqytapp.com>"
                else -> null
            }
        }
        c.validate()
    }
}
