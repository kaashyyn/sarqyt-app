package com.sarqyt.server

import com.sarqyt.api.SocialNetwork
import com.sarqyt.api.SocialSnapshotRequest
import com.sarqyt.model.Category
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.KZ_ZONE
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.ReferralClicks
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.TractionService
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Трекшн: цифры, которые показывают инвестору.
 *
 * Проверяется ровно то, на чём такой экран врёт чаще всего: отменённый
 * заказ, посчитанный в выручку, удалённый аккаунт в росте аудитории
 * и «повторные покупки», в которые попал человек с одним заказом.
 */
class TractionTest {

    private val traction = TractionService()
    private var listingId = 0L

    @BeforeTest
    fun setUp() {
        Database.connect(
            "jdbc:h2:mem:traction-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
            driver = "org.h2.Driver",
        )
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Merchants.insert {
                it[id] = "m-1"
                it[name] = "Пекарня"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = "https://example.invalid/x.jpg"
                it[createdAt] = Instant.now()
            }
            listingId = Listings.insertAndGetId {
                it[merchantId] = "m-1"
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
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    // ── Люди и деньги ────────────────────────────────────────

    @Test
    fun `удалённые аккаунты не считаются в росте`() {
        user("alive")
        user("gone", deletedAt = Instant.now())

        assertEquals(1, traction.traction().product.usersTotal)
    }

    @Test
    fun `отменённый заказ не попадает ни в выручку, ни в сбор`() {
        user("u-1")
        order("o-1", "u-1", pricePaid = 1150, serviceFee = 150)
        order("o-2", "u-1", pricePaid = 1150, serviceFee = 150, status = OrderStatus.CANCELLED)

        val p = traction.traction().product
        assertEquals(1, p.ordersTotal)
        assertEquals(1150, p.gmvTotal)
        assertEquals(150, p.feeTotal)
        assertEquals(1150, p.avgCheck)
    }

    @Test
    fun `повторным считается покупатель со вторым заказом, а не со вторым боксом в одном`() {
        user("once")
        user("twice")
        order("o-1", "once")
        order("o-2", "twice")
        order("o-3", "twice")

        val p = traction.traction().product
        assertEquals(2, p.buyers)
        assertEquals(1, p.repeatBuyers)
    }

    @Test
    fun `в воронке блогеров остаются только пришедшие по коду`() {
        user("organic")
        user("from-blogger", referredBy = "aizhan")
        order("o-1", "organic")
        transaction {
            ReferralClicks.insert {
                it[code] = "aizhan"
                it[platform] = "ios"
                it[createdAt] = Instant.now()
            }
        }

        val f = traction.traction().funnel
        assertEquals(1, f.referralClicks)
        assertEquals(1, f.referredUsers)
        // Пришедший по ссылке заказ пока не сделал — в последнюю
        // ступень попадает только заказ органического покупателя.
        assertEquals(0, f.referredBuyers)
        assertEquals(1, f.firstOrder)
    }

    @Test
    fun `график отдаёт тридцать дней подряд, включая пустые`() {
        user("u-1")
        order("o-1", "u-1")

        val daily = traction.traction().daily
        assertEquals(30, daily.size)
        assertEquals(LocalDate.now(KZ_ZONE).toString(), daily.last().date)
        assertEquals(1, daily.last().orders)
        assertTrue(daily.dropLast(1).all { it.orders == 0 })
    }

    // ── Соцсети ──────────────────────────────────────────────

    @Test
    fun `повторный замер за ту же дату переписывает прежний`() {
        val date = LocalDate.now(KZ_ZONE).toString()
        traction.saveSnapshot(SocialSnapshotRequest(SocialNetwork.INSTAGRAM, date, followers = 1000))
        val after = traction.saveSnapshot(SocialSnapshotRequest(SocialNetwork.INSTAGRAM, date, followers = 1200))

        assertEquals(1, after.history.size)
        assertEquals(1200, after.latest?.followers)
        // Предыдущего замера нет: строка одна, и стрелке роста не от чего
        // отталкиваться — это честнее, чем показать «+200» к самому себе.
        assertNull(after.previous)
    }

    @Test
    fun `сеть без замеров всё равно присутствует в ответе`() {
        val social = traction.traction().social
        assertEquals(SocialNetwork.entries.size, social.size)
        assertTrue(social.all { it.latest == null && it.history.isEmpty() })
    }

    @Test
    fun `история идёт от старого к новому, а предыдущий замер — второй с конца`() {
        val today = LocalDate.now(KZ_ZONE)
        traction.saveSnapshot(SocialSnapshotRequest(SocialNetwork.TIKTOK, today.minusDays(7).toString(), followers = 500))
        val after = traction.saveSnapshot(SocialSnapshotRequest(SocialNetwork.TIKTOK, today.toString(), followers = 900))

        assertEquals(listOf(500, 900), after.history.map { it.followers })
        assertEquals(500, after.previous?.followers)
    }

    @Test
    fun `замер задним числом не ломает порядок истории`() {
        val today = LocalDate.now(KZ_ZONE)
        traction.saveSnapshot(SocialSnapshotRequest(SocialNetwork.THREADS, today.toString(), followers = 900))
        val after = traction.saveSnapshot(
            SocialSnapshotRequest(SocialNetwork.THREADS, today.minusDays(3).toString(), followers = 700),
        )

        assertEquals(listOf(700, 900), after.history.map { it.followers })
        assertEquals(900, after.latest?.followers)
    }

    @Test
    fun `замер из будущего не принимается`() {
        val tomorrow = LocalDate.now(KZ_ZONE).plusDays(1).toString()
        val e = assertFailsWith<ApiException> {
            traction.saveSnapshot(SocialSnapshotRequest(SocialNetwork.INSTAGRAM, tomorrow, followers = 10))
        }
        assertEquals(400, e.status)
    }

    @Test
    fun `дата не в формате ГГГГ-ММ-ДД не принимается`() {
        val e = assertFailsWith<ApiException> {
            traction.saveSnapshot(SocialSnapshotRequest(SocialNetwork.INSTAGRAM, "20.09.2026", followers = 10))
        }
        assertEquals(400, e.status)
    }

    @Test
    fun `удаление замера убирает его из истории`() {
        val date = LocalDate.now(KZ_ZONE).toString()
        traction.saveSnapshot(SocialSnapshotRequest(SocialNetwork.INSTAGRAM, date, followers = 1000))
        traction.deleteSnapshot(SocialNetwork.INSTAGRAM, date)

        assertTrue(traction.social().first { it.network == SocialNetwork.INSTAGRAM }.history.isEmpty())
        assertFailsWith<ApiException> { traction.deleteSnapshot(SocialNetwork.INSTAGRAM, date) }
    }

    // ── Данные ───────────────────────────────────────────────

    private fun user(id: String, deletedAt: Instant? = null, referredBy: String? = null) = transaction {
        Users.insert {
            it[Users.id] = id
            it[createdAt] = Instant.now()
            it[lastSeenAt] = Instant.now()
            it[Users.deletedAt] = deletedAt
            it[Users.referredBy] = referredBy
        }
    }

    private fun order(
        id: String,
        userId: String,
        pricePaid: Int = 1150,
        serviceFee: Int = 150,
        status: OrderStatus = OrderStatus.ACTIVE,
    ) = transaction {
        Orders.insert {
            it[Orders.id] = id
            it[Orders.userId] = userId
            it[listingId] = this@TractionTest.listingId
            it[Orders.status] = status
            it[pickupCode] = id.takeLast(4)
            it[Orders.pricePaid] = pricePaid
            it[Orders.serviceFee] = serviceFee
            it[savedMoney] = 1850
            it[createdAt] = Instant.now()
        }
    }
}
