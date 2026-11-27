package com.sarqyt.server

import com.sarqyt.api.*
import com.sarqyt.model.Category
import com.sarqyt.server.db.*
import com.sarqyt.server.service.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.*

class PushCampaignTest {
    private val sent = CopyOnWriteArrayList<String>()
    private val services = mutableListOf<PushCampaignService>()
    private val now = Instant.parse("2026-09-25T10:00:00Z")
    private fun service(sender: PushSender? = PushSender { token, _, _, _ -> sent += token; SendResult.OK }, clock: () -> Instant = { now }) =
        PushCampaignService(sender, clock).also { services += it }
    private val request = PushCampaignRequest("Новости Sarqyt", "Новые предложения", PushAudience.ALL)
    @BeforeTest fun setup() {
        Database.connect("jdbc:h2:mem:campaign-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1", driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            listOf("u1", "u2").forEach { id -> Users.insert { it[Users.id] = id; it[email] = "$id@example.com"; it[createdAt] = now; it[marketingPushAt] = now } }
            PushTokens.insert { it[userId] = "u1"; it[token] = "customer"; it[createdAt] = now }
            listOf("m1", "m2").forEach { id -> Merchants.insert {
                it[Merchants.id] = id; it[name] = id; it[category] = Category.BAKERY; it[city] = "almaty"
                it[lat] = 0.0; it[lng] = 0.0; it[address] = "address"; it[imageUrl] = ""; it[createdAt] = now
            } }
            MerchantPushTokens.insert { it[merchantId] = "m1"; it[token] = "partner"; it[platform] = "android"; it[createdAt] = now }
        }
    }
    @AfterTest fun close() { services.forEach { it.close() } }
    private fun awaitCompleted(s: PushCampaignService, id: String): PushCampaignDto {
        repeat(200) {
            val dto = s.list().campaigns.single { it.id == id }
            if (dto.status in setOf(PushCampaignStatus.COMPLETED, PushCampaignStatus.INTERRUPTED)) return dto
            Thread.sleep(10)
        }
        fail("Campaign did not finish")
    }
    @Test fun `preview is side effect free and audiences are separate`() {
        val s = service()
        assertEquals(2, s.preview(request).devices)
        assertEquals(1, s.preview(request.copy(audience = PushAudience.CUSTOMERS)).devices)
        assertEquals(1, s.preview(request.copy(audience = PushAudience.PARTNERS)).devices)
        assertTrue(sent.isEmpty())
    }
    @Test fun `repeated confirmation sends each device only once and saves history`() {
        val s = service(); val draft = s.preview(request)
        repeat(8) { s.enqueue(draft.id) }
        val result = awaitCompleted(s, draft.id)
        assertEquals(2, result.accepted)
        assertEquals(setOf("customer", "partner"), sent.toSet()); assertEquals(2, sent.size)
        assertEquals(request.body, service().list().campaigns.single().body)
    }
    @Test fun `unsubscribe and account transfer after preview exclude the device`() {
        val s = service(); val draft = s.preview(request)
        transaction {
            PushTokens.deleteWhere { token eq "customer" }
            MerchantPushTokens.update({ MerchantPushTokens.token eq "partner" }) { it[merchantId] = "m2" }
        }
        s.enqueue(draft.id); val result = awaitCompleted(s, draft.id)
        assertEquals(2, result.skipped); assertTrue(sent.isEmpty())
    }
    @Test fun `invalid token is removed and sender failure does not abort others`() {
        val s = service(PushSender { token, _, _, _ -> if (token == "partner") throw IllegalStateException("offline") else SendResult.INVALID_TOKEN })
        val draft = s.preview(request); s.enqueue(draft.id)
        assertEquals(2, awaitCompleted(s, draft.id).failed)
        transaction { assertEquals(0, PushTokens.selectAll().count()); assertEquals(1, MerchantPushTokens.selectAll().count()) }
    }
    @Test fun `deleted customers and inactive venues are excluded`() {
        transaction {
            Users.update({ Users.id eq "u1" }) { it[deletedAt] = now }
            Merchants.update({ Merchants.id eq "m1" }) { it[active] = false }
        }
        assertEquals(0, service().preview(request).devices)
    }
    @Test fun `disabled sender invalid text and expired preview cannot send`() {
        val disabled = service(null); val draft = disabled.preview(request)
        assertFailsWith<ApiException> { disabled.enqueue(draft.id) }
        val s = service()
        assertFailsWith<ApiException> { s.preview(request.copy(title = " ")) }
        assertFailsWith<ApiException> { s.preview(request.copy(body = "x".repeat(1001))) }
        assertFailsWith<ApiException> { service(clock = { now.plusSeconds(86401) }).enqueue(draft.id) }
        assertTrue(sent.isEmpty())
    }
    @Test fun `restart does not replay an uncertain send`() {
        val s = service(); val draft = s.preview(request)
        transaction { PushCampaigns.update({ PushCampaigns.id eq draft.id }) { it[status] = PushCampaignStatus.RUNNING } }
        s.start()
        assertEquals(PushCampaignStatus.INTERRUPTED, s.list().campaigns.single().status)
        s.enqueue(draft.id)
        assertTrue(sent.isEmpty())
    }
    @Test fun `partner token ownership validation and logout isolation`() {
        val auth = AuthService(Config.fromEnv { null })
        auth.registerMerchantPushToken("m2", " partner ", "IOS")
        auth.unregisterMerchantPushToken("m1", "partner")
        transaction { assertEquals("m2", MerchantPushTokens.selectAll().single()[MerchantPushTokens.merchantId]) }
        assertFailsWith<ApiException> { auth.registerMerchantPushToken("m2", "t", "web") }
        auth.clearMerchantPushTokens("m2")
        transaction { assertEquals(0, MerchantPushTokens.selectAll().count()) }
    }
}
