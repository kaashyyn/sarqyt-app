package com.sarqyt.server

import com.sarqyt.api.AdminPaths
import com.sarqyt.api.SecurityKind
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.BannedIps
import com.sarqyt.server.monitor.IpBlocklist
import com.sarqyt.server.monitor.Metrics
import com.sarqyt.server.monitor.SecurityLog
import com.sarqyt.server.monitor.normalizePath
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
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val PASSWORD = "very-strong-admin-pass"

/** Секретный сегмент адреса панели: то, что в бою придёт из ADMIN_PATH. */
private const val SLUG = "a1b2c3d4e5f6"
private val PATHS = AdminPaths(SLUG)

/**
 * Админ-панель: вход, доступ и наблюдение.
 *
 * Панель отдаёт заказы с телефонами покупателей и умеет банить адреса,
 * поэтому её проверки — того же класса, что и в [SecurityTest]: слабый
 * пароль не принимается, без токена нет ничего, перебор упирается в лимит.
 */
class AdminTest {

    private fun config(vararg env: Pair<String, String>): Config {
        val map = env.toMap()
        return Config.fromEnv { key ->
            map[key] ?: when (key) {
                "DATABASE_URL" -> DB_URL
                "JWT_SECRET" -> "x".repeat(40)
                "ADMIN_PASSWORD" -> PASSWORD
                "ADMIN_PATH" -> SLUG
                // Включённая админка означает публичный сервер: с неё
                // требуются непустой CORS_HOSTS и настоящая оплата.
                "CORS_HOSTS" -> "sarqytapp.com"
                "ALLOW_DEMO_MODE" -> "true"
                "PAYMENTS_SIMULATED" -> "false"
                "PAYMENTS_MANUAL" -> "true"
                else -> null
            }
        }
    }

    private lateinit var cfg: Config

    @BeforeTest
    fun setUp() {
        cfg = config()
        Database.connect(cfg.databaseUrl, driver = "org.h2.Driver")
        transaction { SchemaUtils.create(*ALL_TABLES) }
    }

    @AfterTest
    fun tearDown() {
        transaction { SchemaUtils.drop(*ALL_TABLES) }
    }

    // ── Конфигурация ─────────────────────────────────────────

    @Test
    fun `короткий пароль админки не принимается`() {
        val e = assertFailsWith<IllegalArgumentException> { config("ADMIN_PASSWORD" to "12345").validate() }
        assertTrue(e.message!!.contains("ADMIN_PASSWORD"))
    }

    @Test
    fun `админка не включается с отладочным ключом подписи`() {
        val c = Config.fromEnv { key ->
            when (key) {
                "DATABASE_URL" -> DB_URL
                "ADMIN_PASSWORD" -> PASSWORD
                "ADMIN_PATH" -> SLUG
                else -> null
            }
        }
        val e = assertFailsWith<IllegalArgumentException> { c.validate() }
        assertTrue(e.message!!.contains("ADMIN_PASSWORD"))
    }

    @Test
    fun `без ADMIN_PASSWORD панель выключена`() {
        assertFalse(config("ADMIN_PASSWORD" to "").adminEnabled)
    }

    @Test
    fun `пароль без секретного адреса не запускается`() {
        // Половина настройки опаснее её отсутствия: человек считал бы,
        // что панель поднялась, а её нет.
        val e = assertFailsWith<IllegalArgumentException> { config("ADMIN_PATH" to "").validate() }
        assertTrue(e.message!!.contains("ADMIN_PATH"))
    }

    @Test
    fun `короткий секретный адрес не принимается`() {
        // Шесть символов перебираются так же, как короткий пароль.
        val e = assertFailsWith<IllegalArgumentException> { config("ADMIN_PATH" to "panel1").validate() }
        assertTrue(e.message!!.contains("ADMIN_PATH"))
    }

    @Test
    fun `в секретном адресе только строчные буквы и цифры`() {
        assertFailsWith<IllegalArgumentException> { config("ADMIN_PATH" to "my-secret-panel").validate() }
    }

    @Test
    fun `правильно настроенная панель проходит проверку`() {
        config().validate()
    }

    @Test
    fun `панель не поднимается с пустым CORS_HOSTS`() {
        // Включённая админка — признак публичного сервера. Раньше пустой
        // CORS_HOSTS проверялся только в «боевом режиме», которого при
        // обеих симуляциях не было, и API отвечал любому сайту.
        val e = assertFailsWith<IllegalArgumentException> { config("CORS_HOSTS" to "").validate() }
        assertTrue(e.message!!.contains("CORS_HOSTS"))
    }

    @Test
    fun `публичный сервер безусловно запрещает симуляцию оплаты`() {
        val e = assertFailsWith<IllegalArgumentException> {
            config("PAYMENTS_SIMULATED" to "true").validate()
        }
        assertTrue(e.message!!.contains("PAYMENTS_SIMULATED"))
    }

    // ── Секретный адрес ──────────────────────────────────────

    @Test
    fun `на слове admin панели нет`() = testApplication {
        application { module(cfg) }
        // Ровно то, ради чего секретный сегмент и заводился: сканер,
        // который весь день стучится в /admin, не находит ничего.
        assertEquals(
            HttpStatusCode.NotFound,
            client.post("/api/v1/admin/login") { json("""{"password":"$PASSWORD"}""") }.status,
        )
        assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/admin/overview").status)
    }

    @Test
    fun `проверка адреса отвечает только по секретному пути`() = testApplication {
        application { module(cfg) }
        // Сайт спрашивает «панель ли тут», не зная ответа заранее:
        // без этого секретный сегмент пришлось бы класть в бандл.
        assertEquals(HttpStatusCode.OK, client.get(PATHS.ping).status)
        assertEquals(HttpStatusCode.NotFound, client.get(AdminPaths("b9c8d7e6f5a4").ping).status)
    }

    @Test
    fun `секретный сегмент не виден в журнале и метриках`() {
        // Панель показывают с экрана и присылают её скриншоты. Собственный
        // адрес панели на них появляться не должен.
        val masked = normalizePath("${PATHS.orders}/SQ-7K2MQP/cancel", SLUG)
        assertEquals("/api/v1/{админка}/orders/{id}/cancel", masked)
        assertFalse(masked.contains(SLUG))
    }

    // ── Вход ─────────────────────────────────────────────────

    @Test
    fun `выключенная админка отвечает 404, а не 401`() = testApplication {
        application { module(config("ADMIN_PASSWORD" to "")) }
        // Ни намёка на существование панели: сканеру не за что зацепиться.
        val r = client.post(PATHS.login) { json("""{"password":"$PASSWORD"}""") }
        assertEquals(HttpStatusCode.NotFound, r.status)
    }

    @Test
    fun `неверный пароль не пускает`() = testApplication {
        application { module(cfg) }
        val r = client.post(PATHS.login) { json("""{"password":"не тот"}""") }
        assertEquals(HttpStatusCode.Unauthorized, r.status)
    }

    @Test
    fun `перебор пароля упирается в лимит`() = testApplication {
        application { module(cfg) }
        repeat(5) { client.post(PATHS.login) { json("""{"password":"не тот"}""") } }

        val blocked = client.post(PATHS.login) { json("""{"password":"не тот"}""") }
        assertEquals(HttpStatusCode.TooManyRequests, blocked.status)

        // Лимит держит и правильный пароль: иначе он превращается
        // в оракул, отличающий верную попытку от неверной.
        val correct = client.post(PATHS.login) { json("""{"password":"$PASSWORD"}""") }
        assertEquals(HttpStatusCode.TooManyRequests, correct.status)
    }

    @Test
    fun `обзор доступен только с токеном`() = testApplication {
        application { module(cfg) }

        assertEquals(HttpStatusCode.Unauthorized, client.get(PATHS.overview).status)

        val token = login()
        val r = client.get(PATHS.overview) { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.OK, r.status)
        assertTrue(r.bodyAsText().contains("\"uptimeSeconds\""))
    }

    @Test
    fun `токен покупателя не открывает админку`() = testApplication {
        application { module(cfg) }
        // Тип субъекта зашит в claim `typ`: токен приложения не должен
        // проходить проверку админского провайдера, даже подписанный тем
        // же ключом.
        val userToken = com.sarqyt.server.service.AuthService(cfg).issueToken("usr-1", subjectType = "user")
        val r = client.get(PATHS.overview) { header(HttpHeaders.Authorization, "Bearer $userToken") }
        assertEquals(HttpStatusCode.Unauthorized, r.status)
    }

    @Test
    fun `выход гасит ранее выданные токены`() {
        val auth = com.sarqyt.server.service.AuthService(cfg)
        auth.revokeSessions("admin", "admin")

        assertFalse(auth.isSessionAlive("admin", "admin", Instant.now().minusSeconds(60)))
        assertTrue(auth.isSessionAlive("admin", "admin", Instant.now().plusSeconds(60)))
    }

    @Test
    fun `выход отвечает успехом и требует токен`() = testApplication {
        application { module(cfg) }
        assertEquals(HttpStatusCode.Unauthorized, client.post(PATHS.logout).status)

        val token = login()
        val r = client.post(PATHS.logout) { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.OK, r.status)
    }

    @Test
    fun `отзыв админки гасит токен из той же секунды`() {
        val revoked = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).plusNanos(500_000_000)
        transaction {
            com.sarqyt.server.db.ServerState.insert {
                it[key] = com.sarqyt.server.db.ServerState.ADMIN_REVOKED_AT
                it[value] = revoked.toString()
            }
        }
        val reloaded = com.sarqyt.server.service.AuthService(cfg)
        assertFalse(reloaded.isSessionAlive("admin", "admin", revoked.minusNanos(1)))
        assertFalse(reloaded.isSessionAlive("admin", "admin", revoked.truncatedTo(java.time.temporal.ChronoUnit.SECONDS)))
        assertTrue(reloaded.isSessionAlive("admin", "admin", revoked.plusNanos(1)))
    }

    @Test
    fun `после выхода старый токен отвергается а повторный вход работает`() = testApplication {
        application { module(cfg) }
        val old = login()
        assertEquals(HttpStatusCode.OK, client.post(PATHS.logout) {
            header(HttpHeaders.Authorization, "Bearer $old")
        }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get(PATHS.overview) {
            header(HttpHeaders.Authorization, "Bearer $old")
        }.status)
        val fresh = login()
        assertEquals(HttpStatusCode.OK, client.get(PATHS.overview) {
            header(HttpHeaders.Authorization, "Bearer $fresh")
        }.status)
    }

    // ── Блок-лист ────────────────────────────────────────────

    @Test
    fun `бан переживает перезапуск процесса`() {
        IpBlocklist().apply { load() }.ban("203.0.113.7", "перебор", hours = 24)

        // Новый экземпляр — как после рестарта контейнера: состояние
        // берётся из базы, а не из памяти прошлого процесса.
        val restarted = IpBlocklist().apply { load() }
        assertTrue(restarted.isBanned("203.0.113.7"))
        assertFalse(restarted.isBanned("203.0.113.8"))

        restarted.remove("203.0.113.7")
        assertFalse(IpBlocklist().apply { load() }.isBanned("203.0.113.7"))
    }

    @Test
    fun `истёкший бан снимается сам`() {
        // Срок в прошлом пишем прямо в базу: `ban()` умеет только вперёд,
        // а проверять надо именно то, что происходит после окончания срока.
        transaction {
            BannedIps.insert {
                it[ip] = "203.0.113.9"
                it[reason] = "вчерашний"
                it[bannedAt] = Instant.now().minusSeconds(7200)
                it[until] = Instant.now().minusSeconds(60)
            }
        }

        val list = IpBlocklist().apply { load() }
        assertFalse(list.isBanned("203.0.113.9"))
        // И не просто игнорируется, а вычищается — иначе список растёт вечно.
        assertTrue(list.list().none { it.ip == "203.0.113.9" })
    }

    // ── Наблюдение ───────────────────────────────────────────

    @Test
    fun `пути схлопываются до шаблонов`() {
        assertEquals("/api/v1/orders/{id}/cancel", normalizePath("/api/v1/orders/SQ-7K2MQP/cancel"))
        assertEquals("/api/v1/listings/{id}", normalizePath("/api/v1/listings/42"))
        assertEquals("/api/v1/payments/{id}/status", normalizePath("/api/v1/payments/1d5c1e8e-1111-2222-3333-abcdef012345/status"))
        assertEquals("/api/v1/admin/merchants/{id}/active", normalizePath("/api/v1/admin/merchants/mch-ast-2004/active"))
        assertEquals("/api/v1/cities", normalizePath("/api/v1/cities?city=almaty"))
        // Настоящие сегменты маршрутов не должны схлопываться.
        assertEquals("/api/v1/auth/request-code", normalizePath("/api/v1/auth/request-code"))
        assertEquals("/api/v1/security/limits/reset", normalizePath("/api/v1/security/limits/reset"))
    }

    @Test
    fun `счётчики разносят запросы по кодам ответа`() {
        val metrics = Metrics()
        repeat(3) { metrics.record("/api/v1/listings", 200, 12) }
        metrics.record("/api/v1/auth/verify", 429, 3)
        metrics.record("/api/v1/me", 401, 2)
        metrics.record("/api/v1/orders", 500, 40)

        val t = metrics.traffic()
        assertEquals(6, t.requestsHour)
        assertEquals(1, t.errors5xxHour)
        assertEquals(1, t.rejected429Hour)
        assertEquals(1, t.unauthorizedHour)
        // 429 и 401 попадают и в общий счётчик четырёхсотых.
        assertEquals(2, t.errors4xxHour)
        assertEquals(60, metrics.timeline().size)
        assertTrue(t.topEndpoints.any { it.path == "/api/v1/listings" && it.count == 3 })
    }

    @Test
    fun `журнал безопасности группирует нарушителей`() {
        val log = SecurityLog()
        repeat(4) { log.record(SecurityKind.BAD_CODE, "198.51.100.5", "/api/v1/auth/verify", "Неверный код") }
        log.record(SecurityKind.RATE_LIMIT, "198.51.100.5", "/api/v1/auth/verify")
        log.record(SecurityKind.BAD_CODE, "198.51.100.6", "/api/v1/auth/verify")

        val offenders = log.offenders { false }
        assertEquals("198.51.100.5", offenders.first().ip)
        assertEquals(5, offenders.first().events)
        assertTrue(offenders.first().kinds.contains("BAD_CODE×4"))
        assertEquals(5, log.countSince(SecurityKind.BAD_CODE, 3600))
    }

    // ── Помощники ────────────────────────────────────────────

    private suspend fun ApplicationTestBuilder.login(): String {
        val body = client.post(PATHS.login) { json("""{"password":"$PASSWORD"}""") }.bodyAsText()
        return Regex("\"token\":\"([^\"]+)\"").find(body)!!.groupValues[1]
    }

    private companion object {
        /**
         * Одна база на класс: тесты блок-листа специально пересоздают
         * [IpBlocklist], и состояние должно жить в базе, а не в памяти.
         */
        val DB_URL = "jdbc:h2:mem:admin-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
    }
}

private fun io.ktor.client.request.HttpRequestBuilder.json(body: String) {
    contentType(ContentType.Application.Json)
    setBody(body)
}
