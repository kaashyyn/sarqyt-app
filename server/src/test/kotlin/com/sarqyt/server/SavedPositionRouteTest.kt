package com.sarqyt.server

import com.sarqyt.api.*
import com.sarqyt.model.Category
import com.sarqyt.model.Listing
import com.sarqyt.server.db.*
import com.sarqyt.server.service.AuthService
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import io.ktor.server.testing.testApplication
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.time.LocalDate
import kotlin.test.*

/** Full HTTP contract, including authentication, body decoding and persistence. */
class SavedPositionRouteTest {
    private val config = Config.fromEnv { key -> when (key) {
        "DATABASE_URL" -> "jdbc:h2:mem:position-routes-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
        "JWT_SECRET" -> "x".repeat(40)
        "ALLOW_DEMO_MODE" -> "true"
        "SEED_ON_START" -> "false"
        else -> null
    } }
    private lateinit var token: String
    private lateinit var otherToken: String
    private val json = Json { ignoreUnknownKeys = true }
    private val position = SavedPosition("cinnabon", "Синабон", photoUrl = "https://example.com/cinnabon.jpg",
        price = 2000, oldPrice = 3500, from = "19:00", to = "23:00")
    private val url = "${Api.Merchant.POSITIONS}/${position.id}"
    private fun publication(key: String = "request-1", bags: Int = 4) = PublishPositionRequest(
        bags, LocalDate.now(KZ_ZONE).plusDays(1).toString(), key)
    private fun HttpRequestBuilder.authorize(value: String = token) { bearerAuth(value) }
    private inline fun <reified T> HttpRequestBuilder.body(value: T) {
        contentType(ContentType.Application.Json)
        setBody(json.encodeToString(value))
    }

    @BeforeTest fun setup() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            listOf("shop-a", "shop-b").forEach { shop -> Merchants.insert {
                it[id] = shop; it[name] = shop; it[category] = Category.BAKERY
                it[city] = "almaty"; it[lat] = 43.25; it[lng] = 76.94
                it[address] = "Абая, 1"; it[imageUrl] = ""; it[createdAt] = Instant.now()
            } }
        }
        token = AuthService(config).issueToken("shop-a", "merchant")
        otherToken = AuthService(config).issueToken("shop-b", "merchant")
    }
    @AfterTest fun cleanup() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    @Test fun `save publish retry edit withdraw delete and history over HTTP`() = testApplication {
        application { module(config) }
        repeat(2) {
            val response = client.put(url) { authorize(); body(position) }
            assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        }
        val state = json.decodeFromString<MerchantStateResponse>(client.get(Api.Merchant.ME) { authorize() }.bodyAsText())
        assertEquals(listOf(position), state.positions)
        assertTrue(state.listings.isEmpty())
        val response = client.post("$url/publish") { authorize(); body(publication()) }
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val listing = json.decodeFromString<Listing>(response.bodyAsText())
        assertEquals(position.title, listing.title)
        assertEquals(position.photoUrl, listing.imageUrl)
        assertEquals(2000, listing.price)
        assertEquals(3500, listing.oldPrice)
        assertEquals(4, listing.bagsTotal)
        val retry = client.post("$url/publish") { authorize(); body(publication()) }
        assertEquals(listing.id, json.decodeFromString<Listing>(retry.bodyAsText()).id)
        assertEquals(HttpStatusCode.Conflict, client.post("$url/publish") { authorize(); body(publication(bags = 5)) }.status)
        assertEquals(HttpStatusCode.OK, client.put(url) { authorize(); body(position.copy(price = 1700)) }.status)
        assertEquals(HttpStatusCode.OK, client.delete(Api.Merchant.listing(listing.id)) { authorize() }.status)
        assertEquals(HttpStatusCode.OK, client.delete(url) { authorize() }.status)
        val history = json.decodeFromString<PublicationHistoryResponse>(client.get(Api.Merchant.PUBLICATION_HISTORY) { authorize() }.bodyAsText())
        assertEquals(1, history.entries.size)
        assertEquals(2000, history.entries.single().listing.price)
        assertFalse(history.entries.single().active)
        val refreshed = json.decodeFromString<MerchantStateResponse>(client.get(Api.Merchant.ME) { authorize() }.bodyAsText())
        assertTrue(refreshed.positions.isEmpty())
        assertTrue(refreshed.listings.isEmpty())
    }

    @Test fun `every new endpoint requires merchant authentication`() = testApplication {
        application { module(config) }
        assertEquals(HttpStatusCode.Unauthorized, client.put(url) { body(position) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.delete(url).status)
        assertEquals(HttpStatusCode.Unauthorized, client.post("$url/publish") { body(publication()) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get(Api.Merchant.PUBLICATION_HISTORY).status)
        val customer = AuthService(config).issueToken("customer", "user")
        assertEquals(HttpStatusCode.Unauthorized, client.put(url) { authorize(customer); body(position) }.status)
    }

    @Test fun `tomorrow publication preserves pickup date in response dashboard and history`() = testApplication {
        application { module(config) }
        val tomorrow = LocalDate.now(KZ_ZONE).plusDays(1)
        val morning = position.copy(from = "00:00", to = "01:00")
        assertEquals(HttpStatusCode.OK, client.put(url) { authorize(); body(morning) }.status)
        val request = publication().copy(date = tomorrow.toString())
        val response = client.post("$url/publish") { authorize(); body(request) }
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val listing = json.decodeFromString<Listing>(response.bodyAsText())
        assertEquals(tomorrow.atStartOfDay(KZ_ZONE).toEpochSecond(), listing.startsAt)
        assertEquals(tomorrow.atTime(1, 0).atZone(KZ_ZONE).toEpochSecond(), listing.expiresAt)
        assertEquals("Завтра, 00:00 – 01:00", listing.pickupTime)
        val state = json.decodeFromString<MerchantStateResponse>(client.get(Api.Merchant.ME) { authorize() }.bodyAsText())
        assertEquals(listing, state.listings.single())
        val history = json.decodeFromString<PublicationHistoryResponse>(client.get(Api.Merchant.PUBLICATION_HISTORY) { authorize() }.bodyAsText())
        assertEquals(tomorrow.toString(), history.entries.single().date)
        assertEquals(listing, history.entries.single().listing)
    }

    @Test fun `same position id in two venues stays isolated`() = testApplication {
        application { module(config) }
        assertEquals(HttpStatusCode.OK, client.put(url) { authorize(); body(position) }.status)
        assertEquals(HttpStatusCode.NotFound, client.post("$url/publish") { authorize(otherToken); body(publication()) }.status)
        val other = position.copy(title = "Другой десерт", price = 1000)
        assertEquals(HttpStatusCode.OK, client.put(url) { authorize(otherToken); body(other) }.status)
        assertEquals(HttpStatusCode.OK, client.delete(url) { authorize(otherToken) }.status)
        val state = json.decodeFromString<MerchantStateResponse>(client.get(Api.Merchant.ME) { authorize() }.bodyAsText())
        assertEquals(listOf(position), state.positions)
        client.post("$url/publish") { authorize(); body(publication()) }
        val history = json.decodeFromString<PublicationHistoryResponse>(client.get(Api.Merchant.PUBLICATION_HISTORY) { authorize(otherToken) }.bodyAsText())
        assertTrue(history.entries.isEmpty())
    }

    @Test fun `invalid JSON id fields quantity and expired day are rejected without history`() = testApplication {
        application { module(config) }
        assertEquals(HttpStatusCode.BadRequest, client.put("${Api.Merchant.POSITIONS}/different") { authorize(); body(position) }.status)
        assertEquals(HttpStatusCode.BadRequest, client.put(url) { authorize(); contentType(ContentType.Application.Json); setBody("{}") }.status)
        assertEquals(HttpStatusCode.BadRequest, client.put(url) { authorize(); body(position.copy(photoUrl = "")) }.status)
        client.put(url) { authorize(); body(position) }
        for (count in listOf(0, -1, 100)) assertEquals(HttpStatusCode.BadRequest,
            client.post("$url/publish") { authorize(); body(publication(bags = count)) }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("$url/publish") {
            authorize(); body(publication().copy(date = LocalDate.now(KZ_ZONE).minusDays(1).toString()))
        }.status)
        val history = json.decodeFromString<PublicationHistoryResponse>(client.get(Api.Merchant.PUBLICATION_HISTORY) { authorize() }.bodyAsText())
        assertTrue(history.entries.isEmpty())
    }

    @Test fun `browser can save a position using PUT`() = testApplication {
        application { module(config) }
        val response = client.options(url) {
            header(HttpHeaders.Origin, "https://sarqytapp.com")
            header(HttpHeaders.AccessControlRequestMethod, "PUT")
            header(HttpHeaders.AccessControlRequestHeaders, "authorization,content-type")
        }
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        assertTrue(response.headers[HttpHeaders.AccessControlAllowMethods].orEmpty().contains("PUT"))
    }
}
