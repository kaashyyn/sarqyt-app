package com.sarqyt.server

import com.sarqyt.model.Category
import com.sarqyt.model.ListingKind
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.KZ_ZONE
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.service.CatalogService
import com.sarqyt.server.service.MerchantService
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Срок службы бокса.
 *
 * Вчерашние боксы висели вечно: витрина отсекала их по времени в каждом
 * запросе, а в кабинете заведения и в уже загруженном списке приложения
 * они оставались — «Опубликованные» копились с первого дня работы, и
 * каждое утро сегодняшние приходилось искать среди позавчерашних.
 */
class ListingExpiryTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:expiry-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "SEED_ON_START" -> "false"
            else -> null
        }
    }

    private lateinit var merchants: MerchantService
    private lateinit var catalog: CatalogService
    private val shopId = "merchant-1"

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Merchants.insert {
                it[id] = shopId
                it[name] = "Пекарня"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = "https://example.invalid/shop.jpg"
                it[serviceFee] = 350
                it[createdAt] = Instant.now()
            }
        }
        merchants = MerchantService(config)
        catalog = CatalogService()
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    @Test
    fun `вечер и утро следующего дня — одно окно с перерывом на ночь`() {
        val today = LocalDate.now(KZ_ZONE)
        val published = merchants.createListing(
            merchantId = shopId, description = "", price = 1000, oldPrice = 2000, bags = 3,
            date = today.toString(), from = "00:00", to = "00:01",
            morningFrom = "08:00", morningTo = "10:00",
        )
        val row = transaction { Listings.selectAll().where { Listings.id eq published.id.toLong() }.first() }
        val tomorrow = today.plusDays(1)
        // Заказ живёт до утреннего конца: «не забрали» и снятие с витрины
        // считаются по нему, а не по вечернему.
        assertEquals(tomorrow.atTime(10, 0).atZone(KZ_ZONE).toInstant(), row[Listings.pickupTo])
        assertEquals(today.atTime(0, 1).atZone(KZ_ZONE).toInstant(), row[Listings.pauseFrom])
        assertEquals(tomorrow.atTime(8, 0).atZone(KZ_ZONE).toInstant(), row[Listings.pauseTo])
        // Вечер уже прошёл, но бокс на витрине — его заберут утром.
        val fromCatalog = catalog.listings().first { it.id == published.id }
        assertEquals("Завтра, 08:00 – 10:00", fromCatalog.pickupTime)
        assertTrue(fromCatalog.isPausedAt(Instant.now().epochSecond))
    }

    /** Бокс с окном выдачи в заданные сутки; часы — местные, казахстанские. */
    private fun listing(day: LocalDate, from: String = "19:00", to: String = "21:00"): Long = transaction {
        Listings.insertAndGetId {
            it[merchantId] = shopId
            it[kind] = ListingKind.SURPRISE_BOX
            it[title] = ""
            it[photoUrl] = ""
            it[description] = "Остатки смены"
            it[price] = 1490
            it[oldPrice] = 4000
            it[bagsTotal] = 3
            it[bagsLeft] = 3
            it[pickupFrom] = day.atTime(from.take(2).toInt(), 0).atZone(KZ_ZONE).toInstant()
            it[pickupTo] = day.atTime(to.take(2).toInt(), 0).atZone(KZ_ZONE).toInstant()
            it[createdAt] = Instant.now()
        }.value
    }

    private fun today(): LocalDate = LocalDate.now(KZ_ZONE)

    @Test
    fun `вчерашний бокс уходит из кабинета, сегодняшний остаётся`() {
        val yesterday = listing(today().minusDays(1))
        val tomorrow = listing(today().plusDays(1))

        val visible = merchants.listings(shopId).map { it.id.toLong() }

        assertTrue(tomorrow in visible, "завтрашний бокс должен остаться в кабинете")
        assertTrue(yesterday !in visible, "вчерашний бокс не должен висеть в кабинете")
    }

    /**
     * Окно закрылось час назад — на витрине бокса уже нет, а в кабинете
     * он до полуночи есть: по нему считается выручка дня.
     */
    @Test
    fun `закрытое сегодня окно видно заведению, но не покупателю`() {
        val closed = transaction {
            Listings.insertAndGetId {
                it[merchantId] = shopId
                it[kind] = ListingKind.SURPRISE_BOX
                it[title] = ""
                it[photoUrl] = ""
                it[description] = "Утренние остатки"
                it[price] = 990
                it[oldPrice] = 2500
                it[bagsTotal] = 2
                it[bagsLeft] = 2
                // Окно обязано закрыться сегодня по Казахстану: «час назад» сразу
                // после полуночи — это уже вчера, и тест падал с 00:00 до 01:00.
                val startOfToday = today().atStartOfDay(KZ_ZONE).toInstant()
                val now = Instant.now()
                it[pickupFrom] = maxOf(startOfToday, now.minusSeconds(3 * 3600))
                it[pickupTo] = maxOf(startOfToday.plusSeconds(1), now.minusSeconds(3600)).coerceAtMost(now.minusMillis(1))
                it[createdAt] = Instant.now()
            }.value
        }

        assertTrue(merchants.listings(shopId).any { it.id.toLong() == closed })
        assertTrue(catalog.listings().none { it.id.toLong() == closed })
        assertNull(catalog.listing(closed), "по прямой ссылке закрытый бокс тоже не отдаётся")
    }

    @Test
    fun `уборка снимает с публикации только то, чьи сутки прошли`() {
        val old = listing(today().minusDays(2))
        val todayBox = listing(today())

        assertEquals(1, merchants.expireStaleListings())

        transaction {
            assertEquals(false, Listings.selectAll().where { Listings.id eq old }.first()[Listings.active])
            assertEquals(true, Listings.selectAll().where { Listings.id eq todayBox }.first()[Listings.active])
        }

        // Повторный проход уже ничего не находит: снятое снимать нечего.
        assertEquals(0, merchants.expireStaleListings())
    }

    @Test
    fun `бокс приезжает клиенту со сроком службы`() {
        val id = listing(today().plusDays(1))
        val fromCatalog = catalog.listings().first { it.id.toLong() == id }
        val expected = transaction {
            Listings.selectAll().where { Listings.id eq id }.first()[Listings.pickupTo].epochSecond
        }

        assertEquals(expected, fromCatalog.expiresAt)
        val expectedStart = transaction {
            Listings.selectAll().where { Listings.id eq id }.first()[Listings.pickupFrom].epochSecond
        }
        assertEquals(expectedStart, fromCatalog.startsAt, "начало окна нужно приложению для «можно забирать»")
        assertNotNull(catalog.listing(id))
        assertTrue(fromCatalog.isExpiredAt(expected + 1), "после конца окна карточка считается просроченной")
        assertTrue(!fromCatalog.isExpiredAt(expected - 1))
    }
}
