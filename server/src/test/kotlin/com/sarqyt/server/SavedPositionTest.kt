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
import org.jetbrains.exposed.sql.update
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import com.sarqyt.api.SavedPosition
import com.sarqyt.api.PublishPositionRequest
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Persistent catalogue, publication retries, history and venue isolation. */
class SavedPositionTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:positions-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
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

    private fun position() = SavedPosition("cinnabon", "Синабон", photoUrl = "https://example.com/cinnabon.jpg",
        price = 2000, oldPrice = 3500, from = "00:00", to = "23:59")
    private fun request(key: String = "publication-1", bags: Int = 5) = PublishPositionRequest(
        bags, LocalDate.now(KZ_ZONE).plusDays(1).toString(), key)

    @Test fun `saved catalogue survives service restart and save retries`() {
        merchants.savePosition(shopId, position())
        merchants.savePosition(shopId, position())
        assertEquals(listOf(position()), MerchantService(config).positions(shopId))
        assertTrue(merchants.listings(shopId).isEmpty(), "Saving must not publish")
    }

    @Test fun `quantity publication uses saved photo prices and name and retries once`() {
        merchants.savePosition(shopId, position())
        val published = merchants.publishPosition(shopId, position().id, request())
        assertEquals(5, published.bagsTotal)
        assertEquals(2000, published.price)
        assertEquals(3500, published.oldPrice)
        assertEquals(position().photoUrl, published.imageUrl)
        assertEquals(position().title, published.title)
        assertEquals(published.id, merchants.publishPosition(shopId, position().id, request()).id)
        assertEquals(1, merchants.publicationHistory(shopId).entries.size)
        assertFailsWith<ApiException> { merchants.publishPosition(shopId, position().id, request(bags = 6)) }
        merchants.publishPosition(shopId, position().id, request("publication-2", 3))
        assertEquals(2, merchants.publicationHistory(shopId).entries.size)
    }

    @Test fun `changing or deleting template preserves previous publications and history`() {
        merchants.savePosition(shopId, position())
        val published = merchants.publishPosition(shopId, position().id, request())
        merchants.savePosition(shopId, position().copy(price = 1500, title = "Новое название"))
        merchants.withdrawListing(shopId, published.id.toLong())
        merchants.deletePosition(shopId, position().id)
        assertTrue(merchants.positions(shopId).isEmpty())
        val entry = MerchantService(config).publicationHistory(shopId).entries.single()
        assertEquals(2000, entry.listing.price)
        assertEquals("Синабон", entry.listing.title)
        assertEquals(false, entry.active)
    }

    @Test fun `another venue cannot read publish or delete saved position`() {
        merchants.savePosition(shopId, position())
        assertTrue(merchants.positions("another-shop").isEmpty())
        assertFailsWith<ApiException> { merchants.publishPosition("another-shop", position().id, request()) }
        merchants.deletePosition("another-shop", position().id)
        assertEquals(1, merchants.positions(shopId).size)
        merchants.publishPosition(shopId, position().id, request())
        assertTrue(merchants.publicationHistory("another-shop").entries.isEmpty())
    }

    @Test fun `invalid template fields and publication quantity are rejected`() {
        listOf(position().copy(title = " "), position().copy(photoUrl = ""), position().copy(photoUrl = "javascript:alert(1)"),
            position().copy(price = 3500), position().copy(price = 0), position().copy(from = "25:00"),
            position().copy(from = "23:59"), position().copy(id = "../bad")).forEach {
            assertFailsWith<ApiException> { merchants.savePosition(shopId, it) }
        }
        merchants.savePosition(shopId, position())
        listOf(0, -1, 100).forEach { count ->
            assertFailsWith<ApiException> { merchants.publishPosition(shopId, position().id, request(bags = count)) }
        }
        assertFailsWith<ApiException> { merchants.publishPosition(shopId, position().id, request("")) }
    }

    @Test fun `expired publications remain in history after daily cleanup`() {
        merchants.savePosition(shopId, position())
        val published = merchants.publishPosition(shopId, position().id, request())
        val yesterday = LocalDate.now(KZ_ZONE).minusDays(1)
        transaction {
            Listings.update({ Listings.id eq published.id.toLong() }) {
                it[pickupFrom] = yesterday.atStartOfDay(KZ_ZONE).toInstant()
                it[pickupTo] = yesterday.atTime(23, 59).atZone(KZ_ZONE).toInstant()
            }
        }
        assertEquals(1, merchants.expireStaleListings())
        assertTrue(merchants.listings(shopId).isEmpty())
        val history = merchants.publicationHistory(shopId).entries.single()
        assertEquals(yesterday.toString(), history.date)
        assertEquals(published.id, history.listing.id)
        assertEquals(false, history.active)
        assertEquals(listOf(position()), merchants.positions(shopId))
    }

    @Test fun `simultaneous retries create one publication and notify once`() {
        merchants.savePosition(shopId, position())
        val notifications = java.util.concurrent.atomic.AtomicInteger()
        merchants.onListingPublished = { notifications.incrementAndGet() }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(6)
        val ready = java.util.concurrent.CountDownLatch(6)
        val start = java.util.concurrent.CountDownLatch(1)
        try {
            val requests = (1..6).map {
                pool.submit<Int> {
                    ready.countDown()
                    check(start.await(10, java.util.concurrent.TimeUnit.SECONDS))
                    merchants.publishPosition(shopId, position().id, request()).id
                }
            }
            assertTrue(ready.await(10, java.util.concurrent.TimeUnit.SECONDS))
            start.countDown()
            val ids = requests.map { it.get(20, java.util.concurrent.TimeUnit.SECONDS) }
            assertEquals(1, ids.distinct().size)
            assertEquals(1, merchants.publicationHistory(shopId).entries.size)
            assertEquals(1, notifications.get())
        } finally {
            start.countDown()
            pool.shutdownNow()
        }
    }

    @Test fun `history pagination includes every publication without overlap`() {
        merchants.savePosition(shopId, position())
        // Количество разное: одинаковая публикация за две минуты — это повтор
        // нажатия и новую запись не создаёт.
        repeat(53) { merchants.publishPosition(shopId, position().id, request("publish-$it", bags = 1 + it)) }
        val first = merchants.publicationHistory(shopId)
        val second = merchants.publicationHistory(shopId, first.nextBefore)
        assertEquals(50, first.entries.size)
        assertEquals(3, second.entries.size)
        assertEquals(53, (first.entries + second.entries).map { it.listing.id }.distinct().size)
        assertNull(second.nextBefore)
    }
}
