package com.sarqyt.server

import com.sarqyt.api.AdminPaths
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.KZ_ZONE
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val PASSWORD = "very-strong-admin-pass"
private const val SLUG = "c3d4e5f6a7b8"
private val PATHS = AdminPaths(SLUG)

/**
 * Трекшн по HTTP: то, что делает панель, когда человек жмёт «Записать
 * замер».
 *
 * Сервисные тесты в [TractionTest] проверяют счёт, здесь — дорогу до
 * него: адрес, тело запроса и то, что записанное возвращается назад.
 */
class TractionRouteTest {

    private val cfg = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> DB_URL
            "JWT_SECRET" -> "x".repeat(40)
            "ADMIN_PASSWORD" -> PASSWORD
            "ADMIN_PATH" -> SLUG
            "CORS_HOSTS" -> "sarqytapp.com"
            "PAYMENTS_MANUAL" -> "true"
            "SEED_ON_START" -> "false"
            else -> null
        }
    }

    @BeforeTest
    fun setUp() {
        Database.connect(cfg.databaseUrl, driver = "org.h2.Driver")
        transaction { SchemaUtils.create(*ALL_TABLES) }
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    @Test
    fun `замер записывается и возвращается в трекшне`() = testApplication {
        application { module(cfg) }
        val token = login()
        val today = LocalDate.now(KZ_ZONE).toString()

        val saved = client.post(PATHS.social) {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(
                """{"network":"INSTAGRAM","date":"$today","followers":2751,""" +
                    """"reach":220000,"views":300000,"posts":15,"note":"пост 18 числа"}""",
            )
        }
        assertEquals(HttpStatusCode.OK, saved.status)
        assertTrue(saved.bodyAsText().contains("2751"), saved.bodyAsText())

        val traction = client.get(PATHS.traction) { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.OK, traction.status)
        assertTrue(traction.bodyAsText().contains("2751"), traction.bodyAsText())
    }

    @Test
    fun `замер удаляется по сети и дате`() = testApplication {
        application { module(cfg) }
        val token = login()
        val today = LocalDate.now(KZ_ZONE).toString()

        client.post(PATHS.social) {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"network":"TIKTOK","date":"$today","followers":100}""")
        }
        val removed = client.delete(PATHS.socialSnapshot("TIKTOK", today)) {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.OK, removed.status)

        val traction = client.get(PATHS.traction) { header(HttpHeaders.Authorization, "Bearer $token") }
        assertTrue(!traction.bodyAsText().contains("\"followers\":100"))
    }

    @Test
    fun `без токена трекшн не отдаётся`() = testApplication {
        application { module(cfg) }
        assertEquals(HttpStatusCode.Unauthorized, client.get(PATHS.traction).status)
        assertEquals(HttpStatusCode.Unauthorized, client.post(PATHS.social).status)
    }

    private suspend fun ApplicationTestBuilder.login(): String {
        val body = client.post(PATHS.login) {
            contentType(ContentType.Application.Json)
            setBody("""{"password":"$PASSWORD"}""")
        }.bodyAsText()
        return Regex("\"token\":\"([^\"]+)\"").find(body)!!.groupValues[1]
    }

    private companion object {
        val DB_URL = "jdbc:h2:mem:traction-route-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
    }
}
