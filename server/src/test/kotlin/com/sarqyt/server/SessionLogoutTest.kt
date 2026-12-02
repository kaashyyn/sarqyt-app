package com.sarqyt.server

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.sarqyt.api.Api
import com.sarqyt.model.Category
import com.sarqyt.server.db.*
import com.sarqyt.server.service.AuthService
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.testing.testApplication
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Date
import kotlin.test.*

class SessionLogoutTest {
    private lateinit var config: Config
    private lateinit var auth: AuthService
    @BeforeTest fun setup() {
        config = Config.fromEnv { if (it == "DATABASE_URL") "jdbc:h2:mem:logout-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1" else null }
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            for (name in listOf("first-user", "other-user")) Users.insert {
                it[id] = name; it[email] = "$name@example.invalid"; it[createdAt] = Instant.now()
            }
            Merchants.insert {
                it[id] = "merchant"; it[name] = "Test"; it[category] = Category.CAFE
                it[city] = "almaty"; it[lat] = 43.2; it[lng] = 76.9
                it[address] = "Test"; it[imageUrl] = "https://example.invalid/photo"; it[createdAt] = Instant.now()
            }
        }
        auth = AuthService(config)
    }
    @AfterTest fun cleanup() { transaction { SchemaUtils.drop(*ALL_TABLES) } }
    private fun did(token: String) = JWT.decode(token).getClaim("did").asString()
    private fun alive(token: String): Boolean {
        val jwt = JWT.decode(token)
        return auth.isSessionAlive(jwt.getClaim("typ").asString(), jwt.subject, jwt.sessionIssuedAt(), jwt.getClaim("did").asString())
    }

    @Test fun `delayed consumer logout invalidates old session but preserves newer login and push registration`() = testApplication {
        application { module(config) }
        val old = auth.issueToken("first-user")
        auth.registerPushToken("first-user", "same-phone", "android", did(old))
        val newer = auth.issueToken("first-user")
        auth.registerPushToken("first-user", "same-phone", "android", did(newer))
        assertEquals(HttpStatusCode.OK, client.post(Api.Auth.LOGOUT_SESSION) { bearerAuth(old); contentType(ContentType.Application.Json); setBody("{}") }.status)
        assertFalse(alive(old)); assertTrue(alive(newer))
        assertEquals(HttpStatusCode.Unauthorized, client.get(Api.Auth.ME) { bearerAuth(old); contentType(ContentType.Application.Json); setBody("{}") }.status)
        assertEquals(HttpStatusCode.OK, client.get(Api.Auth.ME) { bearerAuth(newer) }.status)
        // Lost response / app restart: retry is terminal and must not affect newer sessions.
        assertEquals(HttpStatusCode.Unauthorized, client.post(Api.Auth.LOGOUT_SESSION) { bearerAuth(old); contentType(ContentType.Application.Json); setBody("{}") }.status)
        transaction { assertEquals(did(newer), PushTokens.selectAll().single()[PushTokens.sessionId]) }
    }

    @Test fun `merchant logout removes only its own device and pushes`() = testApplication {
        application { module(config) }
        val old = auth.issueToken("merchant", "merchant")
        val newer = auth.issueToken("merchant", "merchant")
        auth.registerMerchantPushToken("merchant", "old-phone", "ios", did(old))
        auth.registerMerchantPushToken("merchant", "new-phone", "ios", did(newer))
        assertEquals(HttpStatusCode.OK, client.post(Api.Merchant.LOGOUT_SESSION) { bearerAuth(old); contentType(ContentType.Application.Json); setBody("{}") }.status)
        assertFalse(alive(old)); assertTrue(alive(newer))
        transaction { assertEquals(listOf("new-phone"), MerchantPushTokens.selectAll().map { it[MerchantPushTokens.token] }) }
    }

    @Test fun `logout requires correct principal type and cannot target another subject in a body`() = testApplication {
        application { module(config) }
        val mine = auth.issueToken("first-user")
        val other = auth.issueToken("other-user")
        assertEquals(HttpStatusCode.Unauthorized, client.post(Api.Auth.LOGOUT_SESSION).status)
        assertEquals(HttpStatusCode.Unauthorized, client.post(Api.Merchant.LOGOUT_SESSION) { bearerAuth(mine) }.status)
        assertEquals(HttpStatusCode.OK, client.post(Api.Auth.LOGOUT_SESSION) {
            bearerAuth(mine); contentType(ContentType.Application.Json)
            setBody("""{"subject":"other-user","deviceId":"${did(other)}"}""")
        }.status)
        assertFalse(alive(mine)); assertTrue(alive(other))
    }

    @Test fun `legacy logout cutoff preserves newer sessions and cannot move backwards`() {
        // База хранит микросекунды, а на Linux Instant.now() — наносекунды:
        // без усечения отметка выхода округлялась вниз, становилась раньше
        // older, и тест падал только в CI. Настоящие токены — в секундах.
        val older = Instant.now().minusSeconds(60).truncatedTo(ChronoUnit.MILLIS)
        val newer = auth.issueToken("first-user")
        auth.logoutSession("user", "first-user", null, older)
        assertFalse(auth.isSessionAlive("user", "first-user", older))
        assertTrue(alive(newer))
        auth.logoutSession("user", "first-user", null, older.minusSeconds(60))
        assertFalse(auth.isSessionAlive("user", "first-user", older))
        assertTrue(alive(newer))
    }

    @Test fun `legacy signed token can exit through the route without revoking a newer login`() = testApplication {
        application { module(config) }
        val issued = Instant.now().minusSeconds(120)
        val old = JWT.create().withIssuer(config.jwtIssuer).withSubject("first-user").withClaim("typ", "user")
            .withIssuedAt(Date.from(issued)).withExpiresAt(Date.from(Instant.now().plusSeconds(300)))
            .sign(Algorithm.HMAC256(config.jwtSecret))
        val newer = auth.issueToken("first-user")
        assertEquals(HttpStatusCode.OK, client.post(Api.Auth.LOGOUT_SESSION) { bearerAuth(old); contentType(ContentType.Application.Json); setBody("{}") }.status)
        assertFalse(alive(old)); assertTrue(alive(newer))
    }

    @Test fun `malformed legacy issue time cannot advance revocation cutoff`() {
        val current = auth.issueToken("first-user")
        assertFailsWith<ApiException> { auth.logoutSession("user", "first-user", null, null) }
        assertFailsWith<ApiException> { auth.logoutSession("user", "first-user", null, Instant.now().plusSeconds(100)) }
        assertTrue(alive(current))
    }

    @Test fun `existing logout all still revokes every device`() = testApplication {
        application { module(config) }
        val first = auth.issueToken("first-user")
        val second = auth.issueToken("first-user")
        assertEquals(HttpStatusCode.OK, client.post(Api.Auth.LOGOUT) { bearerAuth(first) }.status)
        assertFalse(alive(first)); assertFalse(alive(second))
    }

    @Test fun `push registration keeps its owning session from the signed token`() = testApplication {
        application { module(config) }
        val token = auth.issueToken("first-user")
        assertEquals(HttpStatusCode.OK, client.post(Api.Push.TOKEN) {
            bearerAuth(token); contentType(ContentType.Application.Json)
            setBody("""{"token":"device-push","platform":"android"}""")
        }.status)
        transaction { assertEquals(did(token), PushTokens.selectAll().single()[PushTokens.sessionId]) }
        client.post(Api.Auth.LOGOUT_SESSION) { bearerAuth(token); contentType(ContentType.Application.Json); setBody("{}") }
        transaction { assertEquals(0, PushTokens.selectAll().count()) }
    }
    @Test fun `logout removes a specified legacy push but never another users token`() {
        val first = auth.issueToken("first-user")
        auth.registerPushToken("first-user", "legacy-phone", "android")
        auth.registerPushToken("other-user", "others-phone", "android")
        auth.logoutSession("user", "first-user", did(first), JWT.decode(first).sessionIssuedAt(), "legacy-phone")
        transaction { assertEquals(listOf("others-phone"), PushTokens.selectAll().map { it[PushTokens.token] }) }
        val second = auth.issueToken("first-user")
        auth.logoutSession("user", "first-user", did(second), JWT.decode(second).sessionIssuedAt(), "others-phone")
        transaction { assertEquals(1, PushTokens.selectAll().count()) }
    }

    @Test fun `revoked sessions cannot re-register pushes after logout`() {
        val token = auth.issueToken("first-user")
        auth.logoutSession("user", "first-user", did(token), JWT.decode(token).sessionIssuedAt())
        assertFailsWith<ApiException> { auth.registerPushToken("first-user", "late-push", "ios", did(token)) }
        transaction { assertEquals(0, PushTokens.selectAll().count()) }
    }

}
