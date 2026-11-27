package com.sarqyt.server

import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.PushTokens
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.PushSender
import com.sarqyt.server.service.PushService
import com.sarqyt.server.service.SendResult
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Duration
import java.time.Instant
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Кому и когда уходит пуш о новом боксе. Главное — не превратить
 * полезное уведомление в шум: тихие часы, лимит в день, одно заведение
 * не чаще раза в несколько часов.
 */
class PushServiceTest {

    /** 13 сентября, 12:00 по Казахстану. */
    private val noon = Instant.parse("2026-09-13T07:00:00Z")

    private class RecordingSender(private val invalid: Set<String> = emptySet()) : PushSender {
        val sent = mutableListOf<Pair<String, Map<String, String>>>()
        override fun send(token: String, title: String, body: String, data: Map<String, String>): SendResult {
            if (token in invalid) return SendResult.INVALID_TOKEN
            sent += token to data
            return SendResult.OK
        }
    }

    @BeforeTest
    fun setUp() {
        Database.connect("jdbc:h2:mem:push-svc-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1", driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            user("asan", "almaty", "tok-asan")
            user("maria", "almaty", "tok-maria")
            user("erlan", "astana", "tok-erlan")
            merchant("paul", "almaty")
            merchant("navat", "almaty")
            merchant("salam", "almaty")
        }
    }

    private fun user(id: String, city: String, token: String, marketing: Boolean = true) {
        Users.insert {
            it[Users.id] = id
            it[email] = "$id@example.kz"
            it[Users.city] = city
            it[createdAt] = Instant.now()
            if (marketing) it[marketingPushAt] = Instant.now()
        }
        PushTokens.insert {
            it[userId] = id
            it[PushTokens.token] = token
            it[platform] = "ios"
            it[createdAt] = Instant.now()
        }
    }

    private fun merchant(id: String, city: String) {
        Merchants.insert {
            it[Merchants.id] = id
            it[name] = id.replaceFirstChar { c -> c.uppercase() }
            it[category] = Category.BAKERY
            it[Merchants.city] = city
            it[lat] = 43.25
            it[lng] = 76.95
            it[address] = "Абая, 1"
            it[imageUrl] = ""
            it[createdAt] = Instant.now()
        }
    }

    private fun listing(merchantId: String, bags: Int = 3, active: Boolean = true): Long = transaction {
        Listings.insertAndGetId {
            it[Listings.merchantId] = merchantId
            it[description] = "Бокс"
            it[price] = 1500
            it[oldPrice] = 4000
            it[bagsTotal] = 3
            it[bagsLeft] = bags
            it[pickupFrom] = noon.plus(Duration.ofHours(8))
            it[pickupTo] = noon.plus(Duration.ofHours(9))
            it[Listings.active] = active
            it[createdAt] = noon
        }.value
    }

    @Test
    fun `пуш получают только люди из города заведения`() {
        val sender = RecordingSender()
        val service = PushService(sender, clock = { noon })

        val delivered = service.deliverNewListing(listing("paul"))

        assertEquals(2, delivered)
        assertEquals(setOf("tok-asan", "tok-maria"), sender.sent.map { it.first }.toSet())
        assertEquals("paul", sender.sent.first().second["merchantId"])
        assertEquals("new_listing", sender.sent.first().second["type"])
    }

    @Test
    fun `без согласия на рекламу пуш о новом боксе не уходит`() {
        transaction { user("dana", "almaty", "tok-dana", marketing = false) }
        val sender = RecordingSender()

        PushService(sender, clock = { noon }).deliverNewListing(listing("paul"))

        assertTrue("tok-dana" !in sender.sent.map { it.first }, "Пуш о боксе — реклама: только по согласию")
    }

    @Test
    fun `ночью пуши не уходят`() {
        val sender = RecordingSender()
        val night = Instant.parse("2026-09-13T19:30:00Z") // 00:30 по Казахстану

        assertEquals(0, PushService(sender, clock = { night }).deliverNewListing(listing("paul")))
        assertTrue(sender.sent.isEmpty())
    }

    @Test
    fun `одно заведение не шлёт пуш чаще раза в три часа`() {
        val sender = RecordingSender()
        val service = PushService(sender, clock = { noon })

        service.deliverNewListing(listing("paul"))
        val second = service.deliverNewListing(listing("paul"))

        assertEquals(0, second, "вторая позиция той же пекарни пуша не даёт")
        val later = PushService(sender, clock = { noon.plus(Duration.ofHours(4)) })
        assertEquals(2, later.deliverNewListing(listing("paul")))
    }

    @Test
    fun `не больше двух пушей о боксах в день`() {
        val sender = RecordingSender()
        val service = PushService(sender, clock = { noon })

        service.deliverNewListing(listing("paul"))
        service.deliverNewListing(listing("navat"))
        val third = service.deliverNewListing(listing("salam"))

        assertEquals(0, third)
        assertEquals(4, sender.sent.size)
    }

    @Test
    fun `разобранный или снятый бокс не рассылается`() {
        val sender = RecordingSender()
        val service = PushService(sender, clock = { noon })

        assertEquals(0, service.deliverNewListing(listing("paul", bags = 0)))
        assertEquals(0, service.deliverNewListing(listing("navat", active = false)))
        assertTrue(sender.sent.isEmpty())
    }

    @Test
    fun `недействительный токен удаляется`() {
        val sender = RecordingSender(invalid = setOf("tok-maria"))

        PushService(sender, clock = { noon }).deliverNewListing(listing("paul"))

        val left = transaction { PushTokens.selectAll().map { it[PushTokens.token] }.toSet() }
        assertEquals(setOf("tok-asan", "tok-erlan"), left)
    }

    @Test
    fun `expired listings are never announced`() {
        val sender = RecordingSender()
        assertEquals(0, PushService(sender, clock = { noon.plus(Duration.ofDays(1)) }).deliverNewListing(listing("paul")))
        assertTrue(sender.sent.isEmpty())
    }

    @Test
    fun `one sender exception does not stop other recipients`() {
        val sender = PushSender { token, _, _, _ ->
            if (token == "tok-asan") throw IllegalStateException("network")
            SendResult.OK
        }
        assertEquals(1, PushService(sender, clock = { noon }).deliverNewListing(listing("paul")))
    }

    @Test
    fun `без ключа Firebase рассылки нет`() {
        assertEquals(0, PushService(null, clock = { noon }).deliverNewListing(listing("paul")))
    }
}
