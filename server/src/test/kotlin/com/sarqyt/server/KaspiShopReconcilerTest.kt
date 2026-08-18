package com.sarqyt.server

import com.sarqyt.api.PaymentStatus
import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.Payments
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.KaspiShopClient
import com.sarqyt.server.service.KaspiShopOrder
import com.sarqyt.server.service.KaspiShopReconciler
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
import kotlin.test.assertTrue

/**
 * Автоподтверждение оплаты по заказам Магазина на Kaspi.kz.
 *
 * Магазин здесь подставной: сверка — это про сопоставление заказа с нашим
 * платежом, и проверять на живом Kaspi нечего, пока не решено, какой заказ
 * какому платежу соответствует. Сеть закрывает [KaspiShopClient], у него
 * своя ответственность — разбор ответа.
 *
 * Главное, что тут проверяется: боксы не раздаются по чужим оплатам.
 */
class KaspiShopReconcilerTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:shop-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "PAYMENTS_SIMULATED" -> "false"
            "PAYMENTS_MANUAL" -> "true"
            else -> null
        }
    }

    /** Магазин, который отдаёт ровно то, что положили. */
    private class FakeShop(var orders: List<KaspiShopOrder> = emptyList()) :
        KaspiShopClient(token = "test", baseUrl = "http://shop.invalid") {

        /** Какие заказы мы отметили принятыми. */
        val accepted = mutableListOf<String>()

        override fun paidOrdersSince(since: Instant, limit: Int) = orders

        override fun acceptOrder(orderId: String, code: String): Boolean {
            accepted += code
            return true
        }
    }

    private lateinit var orders: OrderService
    private lateinit var shop: FakeShop
    private lateinit var reconciler: KaspiShopReconciler
    private var listingId = 0L
    private val userId = "user-1"
    private val otherId = "user-2"

    private fun shopOrder(
        code: String,
        amount: Int,
        phone: String,
        id: String = "kaspi-$code",
    ) = KaspiShopOrder(
        id = id,
        code = code,
        totalPrice = amount,
        customerPhone = phone,
        status = KaspiShopClient.STATUS_APPROVED_BY_BANK,
        createdAt = Instant.now(),
    )

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Users.insert {
                it[id] = userId
                it[email] = "guest@example.com"
                it[phone] = "+77074082585"
                it[firstName] = "Сынгыс"
                it[createdAt] = Instant.now()
            }
            Users.insert {
                it[id] = otherId
                it[email] = "other@example.com"
                it[phone] = "+77011112233"
                it[firstName] = "Другой"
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
                it[bagsTotal] = 5
                it[bagsLeft] = 5
                it[pickupFrom] = Instant.now()
                it[pickupTo] = Instant.now().plus(2, ChronoUnit.HOURS)
                it[createdAt] = Instant.now()
            }.value
        }
        orders = OrderService(config)
        shop = FakeShop()
        reconciler = KaspiShopReconciler(shop, orders)
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    private fun statusOf(paymentId: String): PaymentStatus = transaction {
        Payments.selectAll().where { Payments.id eq paymentId }.first()[Payments.status]
    }

    private fun ordersCount(): Long = transaction { Orders.selectAll().count() }

    @Test
    fun `оплаченный заказ Магазина закрывает наш платёж`() {
        val intent = orders.initPayment(userId, listingId)
        // Kaspi отдаёт номер без плюса и кода страны — сопоставление
        // идёт по последним десяти цифрам, а не по строке целиком.
        shop.orders = listOf(shopOrder("K-1", intent.amount, "7074082585"))

        val closed = reconciler.reconcileOnce()

        assertEquals(1, closed)
        assertEquals(PaymentStatus.SUCCESS, statusOf(intent.paymentId))
        assertEquals(1, ordersCount(), "должен появиться заказ с кодом выдачи")
        assertEquals(listOf("K-1"), shop.accepted, "заказ в Магазине отмечается принятым")
    }

    @Test
    fun `чужая оплата на ту же сумму не закрывает платёж`() {
        val intent = orders.initPayment(userId, listingId)
        shop.orders = listOf(shopOrder("K-2", intent.amount, "7017778899"))

        val closed = reconciler.reconcileOnce()

        assertEquals(0, closed)
        assertEquals(PaymentStatus.PENDING, statusOf(intent.paymentId))
        assertEquals(0, ordersCount())
    }

    @Test
    fun `оплата на другую сумму не закрывает платёж`() {
        val intent = orders.initPayment(userId, listingId)
        // Бокс за 1350 не должен закрываться переводом на 100.
        shop.orders = listOf(shopOrder("K-3", 100, "7074082585"))

        val closed = reconciler.reconcileOnce()

        assertEquals(0, closed)
        assertEquals(PaymentStatus.PENDING, statusOf(intent.paymentId))
    }

    @Test
    fun `один заказ Магазина закрывает только один платёж`() {
        val first = orders.initPayment(userId, listingId)
        val second = orders.initPayment(userId, listingId)
        // Два одинаковых платежа одного человека, одна оплата.
        shop.orders = listOf(shopOrder("K-4", first.amount, "+7 707 408 25 85"))

        val closed = reconciler.reconcileOnce()

        assertEquals(1, closed)
        val statuses = listOf(statusOf(first.paymentId), statusOf(second.paymentId))
        assertEquals(1, statuses.count { it == PaymentStatus.SUCCESS })
        assertEquals(1, statuses.count { it == PaymentStatus.PENDING })
    }

    @Test
    fun `повторный круг сверки не создаёт второй заказ`() {
        val intent = orders.initPayment(userId, listingId)
        shop.orders = listOf(shopOrder("K-5", intent.amount, "7074082585"))

        reconciler.reconcileOnce()
        val closedAgain = reconciler.reconcileOnce()

        assertEquals(0, closedAgain, "тот же заказ Магазина второй раз ничего не закрывает")
        assertEquals(1, ordersCount())
        assertEquals(PaymentStatus.SUCCESS, statusOf(intent.paymentId))
    }

    @Test
    fun `заказ Магазина без нашего платежа просто игнорируется`() {
        // Человек купил в Магазине напрямую, минуя приложение: это
        // нормальная ситуация, а не сбой сверки.
        shop.orders = listOf(shopOrder("K-6", 5000, "7074082585"))

        val closed = reconciler.reconcileOnce()

        assertEquals(0, closed)
        assertEquals(0, ordersCount())
        assertTrue(shop.accepted.isEmpty(), "чужой заказ мы не принимаем")
    }

    @Test
    fun `платёж другого покупателя закрывается своей оплатой`() {
        val mine = orders.initPayment(userId, listingId)
        val theirs = orders.initPayment(otherId, listingId)
        shop.orders = listOf(shopOrder("K-7", theirs.amount, "7011112233"))

        reconciler.reconcileOnce()

        assertEquals(PaymentStatus.SUCCESS, statusOf(theirs.paymentId))
        assertEquals(PaymentStatus.PENDING, statusOf(mine.paymentId), "чужой платёж трогать нельзя")
    }
}
