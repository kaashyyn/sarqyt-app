package com.sarqyt.server

import com.sarqyt.model.Category
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.AdminService
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.service.AuthService
import com.sarqyt.server.service.OrderService
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/**
 * Отмена заказа — только через поддержку.
 *
 * Закрыто на сервере, а не одной кнопкой: старые версии приложения
 * её ещё показывают. Поддержка отменяет из админки в любой момент.
 */
class OrderCancelRouteTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:order-cancel-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "SEED_ON_START" -> "false"
            else -> null
        }
    }

    private val userId = "user-cancel"

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Users.insert {
                it[id] = userId
                it[email] = "guest@example.com"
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
                it[createdAt] = Instant.now()
            }
        }
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    /** Оплаченный заказ на бокс, окно выдачи которого кончается через [minutesLeft]. */
    private fun paidOrder(minutesLeft: Long): String {
        val listingId = transaction {
            Listings.insertAndGetId {
                it[merchantId] = "mch-1"
                it[description] = "Бокс"
                it[price] = 1000
                it[oldPrice] = 3000
                it[bagsTotal] = 3
                it[bagsLeft] = 3
                it[pickupFrom] = Instant.now().minus(10, ChronoUnit.MINUTES)
                it[pickupTo] = Instant.now().plus(minutesLeft, ChronoUnit.MINUTES)
                it[createdAt] = Instant.now()
            }.value
        }
        val orders = OrderService(config)
        val intent = orders.initPayment(userId, listingId)
        return orders.confirmPayment(intent.paymentId, "kaspi-${intent.paymentId}").id
    }

    @Test
    fun `покупатель не отменяет заказ сам — даже из старой версии приложения`() = testApplication {
        application { module(config) }
        val orderId = paidOrder(minutesLeft = 180)
        val token = AuthService(config).issueToken(userId)

        val response = client.patch("/api/v1/orders/$orderId/cancel") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }

        assertEquals(HttpStatusCode.Forbidden, response.status)
        assertContains(response.bodyAsText(), "поддержку")
    }

    @Test
    fun `админ отменяет и в последний час`() {
        val orderId = paidOrder(minutesLeft = 20)
        val admin = AdminService(config, Monitoring(secretSegment = ""), OrderService(config))

        assertEquals(OrderStatus.CANCELLED, admin.cancelOrder(orderId).status)
    }
}
