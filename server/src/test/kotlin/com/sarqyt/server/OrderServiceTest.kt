package com.sarqyt.server

import com.sarqyt.api.PaymentStatus
import com.sarqyt.model.Category
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.MerchantService
import com.sarqyt.server.service.OrderService
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Тесты на бизнес-правила, из-за которых в клиенте были баги:
 * перепродажа бокса, накрутка эко-статистики отменами и повторная выдача.
 */
class OrderServiceTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:test-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "SEED_ON_START" -> "false"
            else -> null
        }
    }

    private lateinit var orders: OrderService
    private lateinit var merchants: MerchantService
    private var listingId = 0L
    private val userId = "user-1"
    private val shopId = "merchant-1"

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*com.sarqyt.server.db.ALL_TABLES)

            Users.insert {
                it[id] = userId
                it[phone] = "+77001234567"
                it[createdAt] = Instant.now()
            }
            Merchants.insert {
                it[id] = shopId
                it[name] = "Тестовая пекарня"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = "https://example.invalid/x.jpg"
                it[loginCode] = "TEST-1"
                it[createdAt] = Instant.now()
            }
            listingId = Listings.insertAndGetId {
                it[Listings.merchantId] = shopId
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
        merchants = MerchantService(config)
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*com.sarqyt.server.db.ALL_TABLES) }

    private fun bagsLeft(): Int = transaction {
        Listings.selectAll().where { Listings.id eq listingId }.first()[Listings.bagsLeft]
    }

    private fun buy(): com.sarqyt.model.Order {
        val intent = orders.initPayment(userId, listingId)
        return orders.confirmPayment(intent.paymentId, "kaspi-${intent.paymentId}")
    }

    @Test
    fun `бокс нельзя продать больше, чем есть`() {
        buy()
        buy()
        assertEquals(0, bagsLeft())

        val e = assertFailsWith<ApiException> { orders.initPayment(userId, listingId) }
        assertEquals(com.sarqyt.api.ErrorCode.SOLD_OUT, e.code)
        assertEquals(0, bagsLeft(), "неудачная попытка не должна уводить остаток в минус")
    }

    @Test
    fun `резерв бокса происходит до подтверждения оплаты`() {
        orders.initPayment(userId, listingId)
        assertEquals(1, bagsLeft(), "бокс должен быть занят сразу, иначе его купит второй покупатель")
        assertTrue(orders.orders(userId).isEmpty(), "заказа быть не должно, пока оплата не подтверждена")
    }

    @Test
    fun `неудачная оплата возвращает бокс на витрину`() {
        val intent = orders.initPayment(userId, listingId)
        assertEquals(1, bagsLeft())
        orders.failPayment(intent.paymentId)
        assertEquals(2, bagsLeft())
        assertTrue(orders.orders(userId).isEmpty())
    }

    @Test
    fun `повторный вебхук не создаёт второй заказ`() {
        val intent = orders.initPayment(userId, listingId)
        val first = orders.confirmPayment(intent.paymentId, "kaspi-1")
        val second = orders.confirmPayment(intent.paymentId, "kaspi-1")

        assertEquals(first.id, second.id)
        assertEquals(1, orders.orders(userId).size)
        val (status, _) = orders.paymentStatus(userId, intent.paymentId)
        assertEquals(PaymentStatus.SUCCESS, status)
    }

    @Test
    fun `отменённый заказ не учитывается в накопленной экономии`() {
        val order = buy()
        val (moneyBefore, co2Before) = orders.savings(userId)
        assertEquals(2000, moneyBefore, "3000 − 1000")
        assertTrue(co2Before > 0f)

        orders.cancel(userId, order.id)

        val (moneyAfter, co2After) = orders.savings(userId)
        assertEquals(0, moneyAfter, "именно этот счётчик раньше накручивался отменами")
        assertEquals(0f, co2After)
        assertEquals(2, bagsLeft(), "бокс должен вернуться на витрину")
    }

    @Test
    fun `неявка остаётся в выручке заведения, но не возвращает бокс`() {
        val order = buy()
        merchants.markNoShow(shopId, order.id)

        assertEquals(1, bagsLeft(), "еда собрана и списана — бокс не возвращается")
        val payouts = merchants.payouts(shopId)
        assertEquals(1000, payouts.gross)
        assertEquals(250, payouts.commission, "комиссия 25%")
        assertEquals(750, payouts.net)

        val (money, _) = orders.savings(userId)
        assertEquals(0, money, "покупателю неявка экономию не засчитывает")
    }

    @Test
    fun `выдача по коду закрывает заказ и повторно не срабатывает`() {
        val order = buy()
        assertTrue(order.pickupCode.isNotBlank())

        val closed = merchants.confirmPickup(shopId, order.pickupCode)
        assertEquals(OrderStatus.PICKED_UP, closed.status)

        val e = assertFailsWith<ApiException> { merchants.confirmPickup(shopId, order.pickupCode) }
        assertEquals(com.sarqyt.api.ErrorCode.ORDER_ALREADY_CLOSED, e.code)
    }

    @Test
    fun `чужой код не выдаётся другим заведением`() {
        val order = buy()
        transaction {
            Merchants.insert {
                it[id] = "merchant-2"
                it[name] = "Другое заведение"
                it[category] = Category.CAFE
                it[city] = "astana"
                it[lat] = 51.1
                it[lng] = 71.4
                it[address] = "Достык, 1"
                it[imageUrl] = "https://example.invalid/y.jpg"
                it[loginCode] = "TEST-2"
                it[createdAt] = Instant.now()
            }
        }
        val e = assertFailsWith<ApiException> { merchants.confirmPickup("merchant-2", order.pickupCode) }
        assertEquals(com.sarqyt.api.ErrorCode.ORDER_NOT_FOUND, e.code)
    }

    @Test
    fun `нельзя отменить чужой заказ`() {
        val order = buy()
        val e = assertFailsWith<ApiException> { orders.cancel("user-other", order.id) }
        assertEquals(com.sarqyt.api.ErrorCode.ORDER_NOT_FOUND, e.code)
    }

    @Test
    fun `заказ по закрывшемуся окну выдачи не оформляется`() {
        val expired = transaction {
            Listings.insertAndGetId {
                it[Listings.merchantId] = shopId
                it[description] = "Просроченный бокс"
                it[price] = 500
                it[oldPrice] = 1500
                it[bagsTotal] = 5
                it[bagsLeft] = 5
                it[pickupFrom] = Instant.now().minus(3, ChronoUnit.HOURS)
                it[pickupTo] = Instant.now().minus(1, ChronoUnit.HOURS)
                it[createdAt] = Instant.now()
            }.value
        }
        val e = assertFailsWith<ApiException> { orders.initPayment(userId, expired) }
        assertEquals(com.sarqyt.api.ErrorCode.PICKUP_WINDOW_PASSED, e.code)
    }

    @Test
    fun `заказ содержит код выдачи и сумму`() {
        val order = buy()
        assertNotNull(order.pickupCode)
        // Шесть цифр вместо четырёх: четырёхзначный код подбирался и мог
        // совпасть с чужим активным заказом того же заведения.
        assertEquals(6, order.pickupCode.length)
        assertEquals(1000, order.pricePaid)
        assertEquals(2000, order.savedMoney)
        assertEquals(OrderStatus.ACTIVE, order.status)
    }
}
