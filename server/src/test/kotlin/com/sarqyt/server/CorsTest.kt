package com.sarqyt.server

import com.sarqyt.api.Api
import com.sarqyt.server.db.ALL_TABLES
import io.ktor.client.request.header
import io.ktor.client.request.options
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.testing.testApplication
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Кому API отвечает в браузере.
 *
 * Проверяется предзапрос (OPTIONS), потому что именно он решает, дойдёт ли
 * до сервера сам запрос: браузер, получив на него 403, показывает страницу
 * без данных и никакой ошибки в интерфейсе не видно.
 */
class CorsTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:cors-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "CORS_HOSTS" -> "localhost:8080,sarqytapp.com"
            "JWT_SECRET" -> "x".repeat(40)
            // Витрина без оплаты и почты — осознанно, иначе не стартует.
            "ALLOW_DEMO_MODE" -> "true"
            else -> null
        }
    }

    /** Модуль поднимает журнал блокировок и витрину — им нужна живая база. */
    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction { SchemaUtils.create(*ALL_TABLES) }
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    private fun Application.server() = module(config)

    private suspend fun io.ktor.client.HttpClient.preflight(origin: String) =
        options(Api.Catalog.LISTINGS) {
            header("Origin", origin)
            header("Access-Control-Request-Method", "GET")
        }

    @Test
    fun `боевой домен по https пускается`() = testApplication {
        application { server() }
        assertEquals(HttpStatusCode.OK, client.preflight("https://sarqytapp.com").status)
    }

    @Test
    fun `дев-сервер сайта на localhost пускается по http`() = testApplication {
        application { server() }
        // Локальный сайт отдаётся по http, и без этого разрешения на машине
        // нельзя было проверить ни один режим с боевой оплатой: он требует
        // непустой CORS_HOSTS, а любой http-origin получал 403.
        assertEquals(HttpStatusCode.OK, client.preflight("http://localhost:8080").status)
    }

    @Test
    fun `боевой домен по http не пускается`() = testApplication {
        application { server() }
        // http на публичном домене — это origin, подставленный при
        // перехвате трафика; послабление для localhost на него не должно
        // распространяться.
        assertEquals(HttpStatusCode.Forbidden, client.preflight("http://sarqytapp.com").status)
    }

    @Test
    fun `чужой домен не пускается`() = testApplication {
        application { server() }
        // Имя сравнивается целиком: иначе поддомен вида localhost.чужой.kz
        // прошёл бы как локальный.
        assertEquals(HttpStatusCode.Forbidden, client.preflight("https://localhost.evil.kz").status)
    }
}
