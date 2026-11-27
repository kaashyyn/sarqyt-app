package com.sarqyt.server

import com.sarqyt.api.*
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.service.AuthService
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import io.ktor.server.testing.testApplication
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import kotlin.test.*

class PushRouteTest {
    @Test fun `only administrator can preview read or confirm campaigns`() = testApplication {
        val cfg = Config.fromEnv { key -> when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:push-route-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "JWT_SECRET" -> "x".repeat(40)
            "ADMIN_PASSWORD" -> "very-strong-admin-pass"
            "ADMIN_PATH" -> "a1b2c3d4e5f6"
            "CORS_HOSTS" -> "sarqytapp.com"
            "ALLOW_DEMO_MODE" -> "true"
            "PAYMENTS_SIMULATED" -> "false"
            "PAYMENTS_MANUAL" -> "true"
            "SEED_ON_START" -> "false"
            else -> null
        } }
        Database.connect(cfg.databaseUrl, driver = "org.h2.Driver")
        transaction { SchemaUtils.create(*ALL_TABLES) }
        application { module(cfg) }
        val paths = cfg.adminPaths
        val auth = AuthService(cfg)
        val admin = auth.issueToken("admin", "admin")
        val customer = auth.issueToken("customer", "user")
        val partner = auth.issueToken("partner", "merchant")
        val request = Json.encodeToString(PushCampaignRequest("Test", "Preview only", PushAudience.ALL))
        for (token in listOf(null, customer, partner)) {
            assertEquals(HttpStatusCode.Unauthorized, client.get(paths.pushes) { token?.let { bearerAuth(it) } }.status)
            assertEquals(HttpStatusCode.Unauthorized, client.post(paths.pushes) { token?.let { bearerAuth(it) }; contentType(ContentType.Application.Json); setBody(request) }.status)
            assertEquals(HttpStatusCode.Unauthorized, client.post("${paths.pushes}/id/send") { token?.let { bearerAuth(it) } }.status)
        }
        val response = client.post(paths.pushes) { bearerAuth(admin); contentType(ContentType.Application.Json); setBody(request) }
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val draft = Json.decodeFromString<PushCampaignDto>(response.bodyAsText())
        assertEquals(PushCampaignStatus.DRAFT, draft.status)
        assertEquals(0, draft.devices)
        val history = client.get(paths.pushes) { bearerAuth(admin) }
        assertEquals(HttpStatusCode.OK, history.status)
        assertTrue(history.bodyAsText().contains(draft.id))
    }
}
