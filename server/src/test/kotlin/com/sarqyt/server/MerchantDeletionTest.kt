package com.sarqyt.server

import com.sarqyt.api.CreateMerchantRequest
import com.sarqyt.model.Category
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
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
import java.time.Duration
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Удаление заведения из админки.
 *
 * Карточек, которые так и не заработали, со временем набирается больше,
 * чем живых: завели с чужих слов, продублировали адрес, создали для
 * проверки Apple. Выключение их не убирает, поэтому удаление нужно —
 * но ровно до той границы, за которой начинаются деньги.
 */
class MerchantDeletionTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:delete-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "JWT_SECRET" -> "x".repeat(40)
            else -> null
        }
    }

    private lateinit var admin: AdminService

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction { SchemaUtils.create(*ALL_TABLES) }
        admin = AdminService(config, Monitoring(), OrderService(config))
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    private fun venue(name: String = "Buna Tea", address: String = "ул. Рыскулбекова, 26/1"): String =
        admin.createMerchant(
            CreateMerchantRequest(
                name = name, city = "almaty", address = address, category = Category.COFFEE,
                lat = 43.206150, lng = 76.878149, ownerEmail = "", active = true,
            ),
        ).merchantId

    private fun listing(merchant: String): Long = transaction {
        val now = Instant.now()
        Listings.insertAndGetId {
            it[merchantId] = merchant
            it[description] = "Выпечка"
            it[price] = 1500
            it[oldPrice] = 4000
            it[bagsTotal] = 3
            it[bagsLeft] = 2
            it[pickupFrom] = now
            it[pickupTo] = now.plus(Duration.ofHours(3))
            it[createdAt] = now
        }.value
    }

    private fun order(listing: Long) = transaction {
        Users.insert {
            it[id] = "user-1"
            it[email] = "buyer@example.com"
            it[createdAt] = Instant.now()
        }
        Orders.insert {
            it[id] = "ORD-1"
            it[userId] = "user-1"
            it[listingId] = listing
            it[status] = OrderStatus.ACTIVE
            it[pickupCode] = "1234"
            it[pricePaid] = 1850
            it[savedMoney] = 2500
            it[createdAt] = Instant.now()
        }
    }

    @Test fun `заведение без заказов удаляется вместе со своими боксами`() {
        val id = venue()
        listing(id)

        admin.deleteMerchant(id)

        assertEquals(0, transaction { Merchants.selectAll().count() })
        assertEquals(0, transaction { Listings.selectAll().count() })
    }

    @Test fun `заведение с заказами удалить нельзя`() {
        val id = venue()
        order(listing(id))

        val refused = assertFailsWith<ApiException> { admin.deleteMerchant(id) }

        assertEquals(409, refused.status)
        // Отказ обязан быть полным: карточка нужна как основание под платежом.
        assertEquals(1, transaction { Merchants.selectAll().count() })
        assertEquals(1, transaction { Listings.selectAll().count() })
    }

    @Test fun `удаление не задевает соседние заведения`() {
        val first = venue()
        val second = venue(name = "Flask Coffee", address = "Улица Курмангазы, 54")
        listing(first)
        listing(second)

        admin.deleteMerchant(first)

        assertEquals(second, transaction { Merchants.selectAll().single()[Merchants.id] })
        assertEquals(1, transaction { Listings.selectAll().count() })
    }

    @Test fun `несуществующее заведение даёт 404`() {
        assertEquals(404, assertFailsWith<ApiException> { admin.deleteMerchant("нет-такого") }.status)
    }
}
