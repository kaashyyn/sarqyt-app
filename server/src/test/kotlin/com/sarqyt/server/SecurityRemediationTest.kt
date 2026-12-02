package com.sarqyt.server

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.sarqyt.api.AdminPaths
import com.sarqyt.api.Api
import com.sarqyt.model.Category
import com.sarqyt.server.db.*
import com.sarqyt.server.service.*
import com.sarqyt.server.monitor.normalizePath
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.time.Duration
import java.util.Date
import kotlin.test.*
import io.ktor.server.testing.testApplication
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import kotlinx.serialization.json.*

/** Regression coverage for the October 17 security audit. No real email/payment calls. */
class SecurityRemediationTest {
    private lateinit var config: Config
    private var listingId = 0L
    private val owner = "owner@example.invalid"
    private val gateway = CapturingGateway()
    private class CapturingGateway : EmailGateway("fake-test-key", "test@example.invalid") {
        var code: String? = null
        override fun send(email: String, code: String, ttl: Duration): Outcome {
            this.code = code
            return Outcome.Sent
        }
    }
    @BeforeTest fun setup() {
        config = Config.fromEnv { key -> when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:remediation-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "JWT_SECRET" -> "test-security-key-".repeat(4)
            "SMS_CODE_IN_RESPONSE" -> "true"
            "ALLOW_DEMO_MODE" -> "true"
            else -> null
        } }
        Database.connect(config.databaseUrl, driver="org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Users.insert { it[id]="audit-user"; it[phone]="+77001234567"; it[createdAt]=Instant.now() }
            Merchants.insert {
                it[id]="audit-merchant"; it[name]="Audit"; it[category]=Category.BAKERY
                it[city]="almaty"; it[lat]=43.25; it[lng]=76.94; it[address]="Audit"
                it[imageUrl]="https://example.invalid/a.jpg"
                it[loginCodeHash]=com.sarqyt.server.security.hmacSha256(config.codeHmacKey,"AUDIT123")
                it[ownerEmail]=owner; it[createdAt]=Instant.now()
            }
            listingId=Listings.insertAndGetId {
                it[merchantId]="audit-merchant"; it[description]="Audit"; it[price]=1000; it[oldPrice]=3000
                it[bagsTotal]=2; it[bagsLeft]=2; it[pickupFrom]=Instant.now()
                it[pickupTo]=Instant.now().plusSeconds(7200); it[createdAt]=Instant.now()
            }.value
        }
    }
    @AfterTest fun cleanup() { transaction { SchemaUtils.drop(*ALL_TABLES) } }

    @Test fun `withdrawn listing cannot reserve stock or create a payment`() {
        transaction { Listings.update({ Listings.id eq listingId }) { it[active]=false } }
        assertEquals(404, assertFailsWith<ApiException> { OrderService(config).initPayment("audit-user",listingId) }.status)
        transaction { assertEquals(2,Listings.selectAll().single()[Listings.bagsLeft]); assertEquals(0,Payments.selectAll().count()) }
    }
    @Test fun `disabled merchant cannot receive reservations`() {
        transaction { Merchants.update({ Merchants.id eq "audit-merchant" }) { it[active]=false } }
        assertEquals(404, assertFailsWith<ApiException> { OrderService(config).initPayment("audit-user",listingId) }.status)
        transaction { assertEquals(2,Listings.selectAll().single()[Listings.bagsLeft]); assertEquals(0,Payments.selectAll().count()) }
    }
    @Test fun `attempts before a code exists cannot lock the mailbox`() {
        val auth=AuthService(config,gateway)
        repeat(30) { assertEquals(400,assertFailsWith<ApiException> { auth.consumeCode(owner,"000000") }.status) }
        auth.requestCode(owner)
        assertEquals(owner,auth.verify(owner,gateway.code!!).first.email)
    }
    @Test fun `attacker network cannot exhaust the owners daily budget`() {
        val auth=AuthService(config,gateway)
        repeat(4) {
            transaction { LoginCodes.deleteAll() }
            auth.requestCode(owner)
            val wrong = if (gateway.code == "000000") "111111" else "000000"
            repeat(5) { assertFailsWith<ApiException> { auth.consumeCode(owner,wrong,source="198.51.100.1") } }
        }
        transaction { LoginCodes.deleteAll() }
        auth.requestCode(owner)
        assertEquals(429,assertFailsWith<ApiException> { auth.consumeCode(owner,gateway.code!!,source="198.51.100.1") }.status)
        assertEquals(owner,auth.verify(owner,gateway.code!!,source="203.0.113.1").first.email)
    }
    @Test fun `invalid partner codes do not disclose mailbox ownership`() {
        val partners=PartnerService(AuthService(config,gateway),MerchantService(config))
        val a=assertFailsWith<ApiException> { partners.verify(owner,"000000") }
        val b=assertFailsWith<ApiException> { partners.verify("stranger@example.invalid","000000") }
        assertEquals(400,a.status); assertEquals(a.status,b.status); assertEquals(a.message,b.message)
    }
    @Test fun `customer and review codes do not authorize a merchant or administrator`() {
        val reviewConfig=config.copy(appReviewEmail=owner,appReviewCode=com.sarqyt.server.security.numericCode(6))
        val auth=AuthService(reviewConfig,gateway)
        val partners=PartnerService(auth,MerchantService(reviewConfig))
        auth.requestCode(owner)
        assertFailsWith<ApiException> { partners.verify(owner,reviewConfig.appReviewCode) }
        assertFailsWith<ApiException> { auth.consumeCode(owner,reviewConfig.appReviewCode,AuthService.CodePurpose.ADMIN) }
        assertEquals(owner,auth.verify(owner,reviewConfig.appReviewCode).first.email)
    }
    @Test fun `partner code cannot sign in as a customer`() {
        val auth=AuthService(config,gateway)
        val partners=PartnerService(auth,MerchantService(config))
        partners.requestCode(owner)
        assertFailsWith<ApiException> { auth.verify(owner,gateway.code!!) }
        val token=partners.verify(owner,gateway.code!!).token
        assertEquals(owner,JWT.decode(token).getClaim("owner_email").asString())
    }
    private val profileBody = """{"name":"Audit","address":"Audit","imageUrl":"","payoutAccount":{"iban":"KZ86125KZT5004100100","bic":"CASPKZKA","bin":"123456789012","name":"Audit replacement"}}"""
    @Test fun `shared venue code retains dashboard access but cannot perform owner actions`() = testApplication {
        application { module(config,gateway) }
        val login=client.post(Api.Merchant.LOGIN) { contentType(ContentType.Application.Json); setBody("""{"code":"AUDIT123"}""") }
        assertEquals(HttpStatusCode.OK,login.status,login.bodyAsText())
        val token=Json.parseToJsonElement(login.bodyAsText()).jsonObject.getValue("token").jsonPrimitive.content
        assertEquals(HttpStatusCode.OK,client.get(Api.Merchant.ME) { bearerAuth(token) }.status)
        val response=client.patch(Api.Merchant.PROFILE) { bearerAuth(token); contentType(ContentType.Application.Json); setBody(profileBody) }
        assertEquals(HttpStatusCode.Forbidden,response.status,response.bodyAsText())
        assertEquals(HttpStatusCode.Forbidden,client.delete(Api.Merchant.ME) { bearerAuth(token) }.status)
        for (path in listOf(Api.Merchant.PAYOUTS,Api.Merchant.CONTRACT,Api.Merchant.CONTRACT_DOCUMENT,Api.Merchant.CONTRACT_SIGNATURE)) {
            assertEquals(HttpStatusCode.Forbidden,client.get(path) { bearerAuth(token) }.status,path)
        }
        for (path in listOf(Api.Merchant.PICKUP_QR_ROTATE,Api.Merchant.CONTRACT_MOBILE_SIGN)) {
            assertEquals(HttpStatusCode.Forbidden,client.post(path) { bearerAuth(token) }.status,path)
        }
        assertTrue(transaction { Merchants.selectAll().single()[Merchants.payoutIban].isNullOrBlank() })
    }
    @Test fun `recent owner email session can update payout details but obsolete owner cannot`() = testApplication {
        application { module(config,gateway) }
        val partners=PartnerService(AuthService(config,gateway),MerchantService(config))
        partners.requestCode(owner)
        val token=partners.verify(owner,gateway.code!!).token
        val response=client.patch(Api.Merchant.PROFILE) { bearerAuth(token); contentType(ContentType.Application.Json); setBody(profileBody) }
        assertEquals(HttpStatusCode.OK,response.status,response.bodyAsText())
        transaction { assertEquals("KZ86125KZT5004100100",Merchants.selectAll().single()[Merchants.payoutIban]) }
        transaction { Merchants.update({ Merchants.id eq "audit-merchant" }) { it[ownerEmail]="new-owner@example.invalid" } }
        assertEquals(HttpStatusCode.Forbidden,client.patch(Api.Merchant.PROFILE) { bearerAuth(token); contentType(ContentType.Application.Json); setBody(profileBody) }.status)
    }
    @Test fun `legacy and stale owner tokens cannot change payout details`() = testApplication {
        application { module(config,gateway) }
        val legacy=AuthService(config,gateway).issueToken("audit-merchant","merchant")
        val stale=JWT.create().withIssuer(config.jwtIssuer).withSubject("audit-merchant").withClaim("typ","merchant")
            .withClaim("owner_email",owner).withIssuedAt(Date.from(Instant.now().minusSeconds(901)))
            .withExpiresAt(Date.from(Instant.now().plusSeconds(3600))).sign(Algorithm.HMAC256(config.jwtSecret))
        // Без почты владельца в токене реквизиты не трогаются вовсе.
        assertEquals(HttpStatusCode.Forbidden,client.patch(Api.Merchant.PROFILE) { bearerAuth(legacy); contentType(ContentType.Application.Json); setBody(profileBody) }.status)
        // Владелец, вошедший давно, заполняет пустые реквизиты (один раз)...
        assertEquals(HttpStatusCode.OK,client.patch(Api.Merchant.PROFILE) { bearerAuth(stale); contentType(ContentType.Application.Json); setBody(profileBody) }.status)
        // ...но заменить уже сохранённый счёт из кабинета нельзя — только через поддержку.
        val other=profileBody.replace("Audit replacement","Someone else")
        assertEquals(HttpStatusCode.Forbidden,client.patch(Api.Merchant.PROFILE) { bearerAuth(stale); contentType(ContentType.Application.Json); setBody(other) }.status)
        val saved=transaction { Merchants.selectAll().where { Merchants.id eq "audit-merchant" }.first()[Merchants.payoutName] }
        assertEquals("Audit replacement",saved)
    }
    @Test fun `signing document preflight rejects stale owner before asking for a signature`() = testApplication {
        application { module(config,gateway) }
        transaction { Merchants.update({ Merchants.id eq "audit-merchant" }) {
            it[payoutIban]="KZ86125KZT5004100100"; it[payoutBic]="CASPKZKA"
            it[payoutBin]="123456789012"; it[payoutName]="Audit"
        } }
        fun ownerToken(age: Long) = JWT.create().withIssuer(config.jwtIssuer).withSubject("audit-merchant")
            .withClaim("typ","merchant").withClaim("owner_email",owner)
            .withIssuedAt(Date.from(Instant.now().minusSeconds(age)))
            .withExpiresAt(Date.from(Instant.now().plusSeconds(3600))).sign(Algorithm.HMAC256(config.jwtSecret))
        val fresh=ownerToken(0); val stale=ownerToken(901)
        assertEquals(HttpStatusCode.OK,client.get(Api.Merchant.CONTRACT) { bearerAuth(fresh) }.status)
        assertEquals(HttpStatusCode.OK,client.get(Api.Merchant.CONTRACT_DOCUMENT) { bearerAuth(stale) }.status)
        val denied=client.get(Api.Merchant.CONTRACT_DOCUMENT+"?forSigning=true") { bearerAuth(stale) }
        assertEquals(HttpStatusCode.Forbidden,denied.status)
        assertTrue("снова войдите по почте владельца" in denied.bodyAsText())
        assertEquals(HttpStatusCode.OK,client.get(Api.Merchant.CONTRACT_DOCUMENT+"?forSigning=true") { bearerAuth(fresh) }.status)
        assertEquals(HttpStatusCode.Forbidden,client.post(Api.Merchant.CONTRACT_SIGN) {
            bearerAuth(stale); contentType(ContentType.Application.Json); setBody("""{"cms":"invalid"}""")
        }.status)
    }

    private fun adminConfig() = config.copy(
        adminPassword="long-test-admin-password",adminPath="testadmin123456",adminMfaEmail="private-admin@example.invalid",
        emailApiKey="fake-test-key",emailFrom="noreply@example.invalid",smsCodeInResponse=false,
        paymentsSimulated=false,paymentsManual=true,corsHosts=listOf("example.invalid"),
    )
    @Test fun `administrator must complete a separate mailbox challenge and cannot reuse the code`() = testApplication {
        val cfg=adminConfig()
        cfg.validate()
        application { module(cfg,gateway) }
        val paths=AdminPaths(cfg.adminPath)
        suspend fun login(code: String = "") = client.post(paths.login) {
            contentType(ContentType.Application.Json)
            setBody("""{"password":"${cfg.adminPassword}","code":"$code"}""")
        }
        val first=login()
        assertEquals(HttpStatusCode.OK,first.status,first.bodyAsText())
        val challenge=Json.parseToJsonElement(first.bodyAsText()).jsonObject
        assertTrue(challenge.getValue("mfaRequired").jsonPrimitive.boolean)
        assertTrue(challenge["token"]?.jsonPrimitive?.content.isNullOrBlank())
        val code=gateway.code!!
        val second=login(code)
        assertEquals(HttpStatusCode.OK,second.status,second.bodyAsText())
        val token=Json.parseToJsonElement(second.bodyAsText()).jsonObject.getValue("token").jsonPrimitive.content
        assertTrue(JWT.decode(token).getClaim("admin_mfa").asBoolean())
        assertEquals(cfg.adminMfaEmail,JWT.decode(token).getClaim("admin_email").asString())
        assertEquals(HttpStatusCode.OK,client.get(paths.overview) { bearerAuth(token) }.status)
        val old=AuthService(cfg,gateway).issueToken("admin","admin")
        assertEquals(HttpStatusCode.Unauthorized,client.get(paths.overview) { bearerAuth(old) }.status)
        assertEquals(HttpStatusCode.BadRequest,login(code).status)
    }
    @Test fun `a customer code for the admin mailbox cannot complete admin login`() = testApplication {
        val cfg=adminConfig()
        application { module(cfg,gateway) }
        AuthService(cfg,gateway).requestCode(cfg.adminMfaEmail)
        val response=client.post(AdminPaths(cfg.adminPath).login) {
            contentType(ContentType.Application.Json)
            setBody("""{"password":"${cfg.adminPassword}","code":"${gateway.code}"}""")
        }
        assertEquals(HttpStatusCode.BadRequest,response.status,response.bodyAsText())
    }
    @Test fun `production administrator requires configured MFA delivery`() {
        val cfg=adminConfig()
        assertTrue(assertFailsWith<IllegalArgumentException> { cfg.copy(adminMfaEmail="").validate() }.message!!.contains("ADMIN_MFA_EMAIL"))
        assertTrue(assertFailsWith<IllegalArgumentException> { cfg.copy(emailApiKey="").validate() }.message!!.contains("ADMIN_MFA_EMAIL"))
    }
    @Test fun `corrupt administrator revocation state fails closed`() {
        transaction { ServerState.insert { it[key]=ServerState.ADMIN_REVOKED_AT; it[value]="corrupt" } }
        assertFails { AuthService(adminConfig(),gateway) }
    }
    @Test fun `signing credentials and administrator location are redacted from logs`() {
        val secret="adminsecret1234567890abcd"
        assertEquals("/api/v1/{админка}/overview",normalizePath("/api/v1/$secret/overview",secret))
        assertEquals("/api/v1/merchant/contract/mobile-sign/{id}",normalizePath("/api/v1/merchant/contract/mobile-sign/"+"a".repeat(48)))
    }
}
