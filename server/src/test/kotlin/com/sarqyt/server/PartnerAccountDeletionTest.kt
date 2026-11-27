package com.sarqyt.server

import com.sarqyt.api.Api
import com.sarqyt.api.ApplicationStatus
import com.sarqyt.model.Category
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.PartnerApplications
import com.sarqyt.server.db.Sessions
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.AuthService
import com.sarqyt.server.service.EmailGateway
import com.sarqyt.server.service.MerchantService
import com.sarqyt.server.service.PartnerService
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.contentType
import io.ktor.http.ContentType
import kotlinx.serialization.json.Json
import com.sarqyt.api.MerchantAuthResponse
import com.sarqyt.server.security.hmacSha256
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import java.nio.file.Files
import java.time.Duration
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Удаление кабинета заведения владельцем — App Store 5.1.1(v).
 */
class PartnerAccountDeletionTest {

    private val ownerEmail = "owner@example.com"
    private val shopId = "mch-1"

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:partner-delete-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "JWT_SECRET" -> "x".repeat(40)
            "MEDIA_DIR" -> Files.createTempDirectory("sarqyt-media").toString()
            "SEED_ON_START" -> "false"
            "ALLOW_DEMO_MODE" -> "true"
            else -> null
        }
    }

    private lateinit var gateway: FakeGateway
    private lateinit var auth: AuthService
    private lateinit var merchants: MerchantService
    private lateinit var partners: PartnerService

    private class FakeGateway : EmailGateway("test-key", "Sarqyt <no@reply>") {
        var lastCode: String? = null

        override fun send(email: String, code: String, ttl: Duration): Outcome {
            lastCode = code
            return Outcome.Sent
        }
    }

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
                it[imageUrl] = ""
                it[ownerEmail] = this@PartnerAccountDeletionTest.ownerEmail
                it[ownerPhone] = "+77010000000"
                it[pickupQrToken] = "qr-token"
                it[payoutIban] = "KZ000000000000000001"
                it[createdAt] = Instant.now()
            }
        }
        gateway = FakeGateway()
        auth = AuthService(config, gateway)
        merchants = MerchantService(config)
        partners = PartnerService(auth, merchants)
    }

    @AfterTest
    fun tearDown() {
        transaction { SchemaUtils.drop(*ALL_TABLES) }
    }

    private fun signIn() {
        partners.requestCode(ownerEmail)
        partners.verify(ownerEmail, gateway.lastCode!!)
        gateway.lastCode = null
    }

    private fun merchantRow() = transaction {
        Merchants.selectAll().where { Merchants.id eq shopId }.first()
    }

    /** Бокс с окном выдачи, которое ещё не закрылось. */
    private fun openListing(): Long = transaction {
        val now = Instant.now()
        Listings.insertAndGetId {
            it[merchantId] = shopId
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

    private fun paidOrder(listing: Long): String = transaction {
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
        "ORD-1"
    }

    @Test
    fun `удаление закрывает вход и гасит сессии`() {
        signIn()

        merchants.closeAccount(shopId)

        assertFalse(auth.isSessionAlive("merchant", shopId, Instant.now()))
        assertNull(partners.requestCode(ownerEmail))
        assertNull(gateway.lastCode, "на удалённый кабинет код больше не отправляется")
        val sessions = transaction {
            Sessions.selectAll().where { Sessions.subjectId eq shopId }.count()
        }
        assertEquals(0, sessions)
    }

    @Test
    fun `стираются контакты владельца, реквизиты для выплат остаются`() {
        merchants.closeAccount(shopId)

        val row = merchantRow()
        assertFalse(row[Merchants.active])
        assertNull(row[Merchants.ownerEmail])
        assertNull(row[Merchants.ownerPhone])
        assertNull(row[Merchants.loginCodeHash])
        assertNull(row[Merchants.pickupQrToken])
        // Деньги по уже закрытым заказам ещё должны дойти до заведения.
        assertEquals("KZ000000000000000001", row[Merchants.payoutIban])
    }

    @Test
    fun `боксы снимаются с витрины`() {
        val listing = openListing()

        merchants.closeAccount(shopId)

        val active = transaction {
            Listings.selectAll().where { Listings.id eq listing }.first()[Listings.active]
        }
        assertFalse(active)
    }

    @Test
    fun `анкета подключения обезличивается`() {
        transaction {
            PartnerApplications.insert {
                it[id] = "AP-1"
                it[name] = "Пекарня"
                it[categories] = "BAKERY"
                it[city] = "almaty"
                it[address] = "Абая, 1"
                it[contactName] = "Асан"
                it[email] = ownerEmail
                it[phone] = "+77010000000"
                it[comment] = ""
                it[status] = ApplicationStatus.APPROVED
                it[createdAt] = Instant.now()
            }
        }

        merchants.closeAccount(shopId)

        val row = transaction { PartnerApplications.selectAll().where { PartnerApplications.id eq "AP-1" }.first() }
        assertEquals("", row[PartnerApplications.contactName])
        assertEquals("", row[PartnerApplications.email])
        assertEquals("", row[PartnerApplications.phone])
    }

    @Test
    fun `оплаченный заказ не даёт удалить кабинет, пока его не закрыли`() {
        val order = paidOrder(openListing())

        val e = assertFailsWith<ApiException> { merchants.closeAccount(shopId) }
        assertEquals(409, e.status)
        assertTrue(merchantRow()[Merchants.active], "кабинет остаётся, пока покупатель ждёт выдачи")

        merchants.confirmPickup(shopId, "1234")
        merchants.closeAccount(shopId)
        assertFalse(merchantRow()[Merchants.active])
        assertEquals(OrderStatus.PICKED_UP, transaction {
            Orders.selectAll().where { Orders.id eq order }.first()[Orders.status]
        })
    }

    @Test
    fun `заказ с закрывшимся окном выдачи не мешает удалению`() {
        val listing = openListing()
        paidOrder(listing)
        transaction {
            Listings.update({ Listings.id eq listing }) {
                it[pickupTo] = Instant.now().minus(Duration.ofHours(1))
            }
        }

        merchants.closeAccount(shopId)

        assertFalse(merchantRow()[Merchants.active])
    }

    @Test
    fun `повторное удаление отвечает, что кабинета уже нет`() {
        merchants.closeAccount(shopId)

        val e = assertFailsWith<ApiException> { merchants.closeAccount(shopId) }
        assertEquals(401, e.status)
    }

    @Test
    fun `venue code signs in and deletion revokes both code and session`() = testApplication {
        application { module(config) }
        transaction {
            Merchants.update({ Merchants.id eq shopId }) {
                it[loginCodeHash] = hmacSha256(config.codeHmacKey, "CAFE-TEST-123")
            }
        }
        val signedIn = client.post(Api.Merchant.LOGIN) {
            contentType(ContentType.Application.Json)
            setBody("""{"code":" cafe-test-123 "}""")
        }
        assertEquals(HttpStatusCode.OK, signedIn.status, signedIn.bodyAsText())
        val result = Json { ignoreUnknownKeys = true }.decodeFromString<MerchantAuthResponse>(signedIn.bodyAsText())
        assertEquals(shopId, result.merchant.id)
        val dashboard = client.get(Api.Merchant.ME) { header(HttpHeaders.Authorization, "Bearer ${result.token}") }
        assertEquals(HttpStatusCode.OK, dashboard.status, dashboard.bodyAsText())
        val denied = client.delete(Api.Merchant.ME) { header(HttpHeaders.Authorization, "Bearer ${result.token}") }
        assertEquals(HttpStatusCode.Forbidden, denied.status, denied.bodyAsText())
        partners.requestCode(ownerEmail)
        val ownerToken = partners.verify(ownerEmail, gateway.lastCode!!).token
        val deleted = client.delete(Api.Merchant.ME) { header(HttpHeaders.Authorization, "Bearer $ownerToken") }
        assertEquals(HttpStatusCode.OK, deleted.status, deleted.bodyAsText())
        val retry = client.post(Api.Merchant.LOGIN) {
            contentType(ContentType.Application.Json)
            setBody("""{"code":"CAFE-TEST-123"}""")
        }
        assertEquals(HttpStatusCode.Unauthorized, retry.status)
        val stale = client.get(Api.Merchant.ME) { header(HttpHeaders.Authorization, "Bearer ${result.token}") }
        assertEquals(HttpStatusCode.Unauthorized, stale.status)
    }

    @Test
    fun `DELETE merchant me удаляет кабинет, и токен перестаёт работать`() = testApplication {
        application { module(config) }
        partners.requestCode(ownerEmail)
        val token = partners.verify(ownerEmail, gateway.lastCode!!).token

        val deleted = client.delete(Api.Merchant.ME) { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.OK, deleted.status, deleted.bodyAsText())

        val after = client.get(Api.Merchant.ME) { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.Unauthorized, after.status)
    }
}
