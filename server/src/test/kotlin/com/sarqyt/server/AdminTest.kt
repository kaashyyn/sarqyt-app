package com.sarqyt.server

import com.sarqyt.api.AdminPaths
import com.sarqyt.api.AdminOverview
import com.sarqyt.server.db.Users
import kotlinx.serialization.json.Json
import com.sarqyt.api.SecurityKind
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.BannedIps
import com.sarqyt.server.monitor.IpBlocklist
import com.sarqyt.server.monitor.Metrics
import com.sarqyt.server.monitor.SecurityLog
import com.sarqyt.server.monitor.normalizePath
import com.sarqyt.server.security.Totp
import com.sarqyt.server.service.AuthService
import io.ktor.client.request.get
import io.ktor.client.call.body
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
import org.jetbrains.exposed.sql.update
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val PASSWORD = "very-strong-admin-pass"
/** Свой на каждый прогон: ни в репозитории, ни повторно между запусками. */
private val TOTP_SECRET = Totp.generateSecret()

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
        config().copy(adminMfaEmail = "admin@example.invalid", emailApiKey = "fake-test-key", emailFrom = "noreply@example.invalid").validate()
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
    fun `age analytics handles empty data boundaries missing ages and deleted accounts`() = testApplication {
        application { module(cfg) }
        val token = login()
        suspend fun overview(): AdminOverview {
            val response = client.get(PATHS.overview) { header(HttpHeaders.Authorization, "Bearer $token") }
            assertEquals(HttpStatusCode.OK, response.status)
            return Json.decodeFromString<AdminOverview>(response.bodyAsText())
        }
        val empty = overview().business.ageStats!!
        assertEquals(0, empty.usersTotal)
        assertEquals(null, empty.averageAge)
        assertTrue(empty.groups.all { it.users == 0 })

        fun addUser(id: String, age: Int?, deleted: Boolean = false) = transaction {
            Users.insert {
                it[Users.id] = id
                it[Users.age] = age
                it[createdAt] = Instant.now()
                if (deleted) it[deletedAt] = Instant.now()
            }
        }
        addUser("missing", null)
        addUser("invalid-zero", 0)
        addUser("invalid-negative", -1)
        addUser("invalid-high", 121)
        addUser("deleted", 80, deleted = true)
        val unknown = overview().business.ageStats!!
        assertEquals(4, unknown.usersTotal)
        assertEquals(0, unknown.usersWithAge)
        assertEquals(null, unknown.averageAge)

        val ages = listOf(1, 17, 18, 24, 25, 34, 35, 44, 45, 120, 25)
        ages.forEachIndexed { index, age -> addUser("age-$index", age) }
        val stats = overview().business.ageStats!!
        assertEquals(15, stats.usersTotal)
        assertEquals(11, stats.usersWithAge)
        assertEquals(ages.average(), stats.averageAge!!, 0.000001)
        assertEquals(listOf(2, 2, 3, 2, 2), stats.groups.map { it.users })
        assertEquals(stats.usersWithAge, stats.groups.sumOf { it.users })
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

    @Test
    fun `admin downloads saved contract files while other roles cannot`() = testApplication {
        application { module(cfg) }
        // Transport fixtures only: route tests must preserve stored bytes,
        // never create or verify a signature as a side effect of downloading.
        val pdf = "%PDF-synthetic-route-fixture".toByteArray()
        val signature = byteArrayOf(48, 8, 0, 1, 2, 3)
        transaction {
            com.sarqyt.server.db.Merchants.insert {
                it[id]="files-merchant"; it[name]="Files fixture"; it[category]=com.sarqyt.model.Category.BAKERY
                it[city]="almaty"; it[lat]=43.2; it[lng]=76.9; it[address]="Test"; it[imageUrl]=""; it[createdAt]=Instant.now()
            }
            com.sarqyt.server.db.Contracts.insert {
                it[id]="files-contract"; it[merchantId]="files-merchant"; it[number]="SRQ-TEST-0001"
                it[templateVersion]="test"; it[status]=com.sarqyt.api.ContractStatus.SIGNED
                it[document]=pdf; it[documentHash]=com.sarqyt.server.service.sha256Hex(pdf)
                it[com.sarqyt.server.db.Contracts.signature]=signature; it[createdAt]=Instant.now()
            }
        }
        val adminToken=login()
        val merchantToken=com.sarqyt.server.service.AuthService(cfg).issueToken("files-merchant","merchant")
        val customerToken=com.sarqyt.server.service.AuthService(cfg).issueToken("files-customer","user")
        for ((suffix,expected,mime) in listOf(Triple("document",pdf,"application/pdf"),Triple("signature",signature,"application/pkcs7-signature"))) {
            val path=PATHS.merchantContract("files-merchant")+"/"+suffix
            assertEquals(HttpStatusCode.Unauthorized,client.get(path).status)
            for (token in listOf(merchantToken,customerToken)) {
                assertEquals(HttpStatusCode.Unauthorized,client.get(path) { header(HttpHeaders.Authorization,"Bearer $token") }.status)
            }
            val response=client.get(path) { header(HttpHeaders.Authorization,"Bearer $adminToken") }
            assertEquals(HttpStatusCode.OK,response.status)
            assertContentEquals(expected,response.body<ByteArray>())
            assertEquals(mime,response.headers[HttpHeaders.ContentType])
            assertTrue(response.headers[HttpHeaders.CacheControl].orEmpty().contains("no-store"))
            val disposition=io.ktor.http.ContentDisposition.parse(response.headers[HttpHeaders.ContentDisposition]!!)
            assertEquals("attachment",disposition.disposition)
            assertEquals("SRQ-TEST-0001."+(if(suffix=="document") "pdf" else "p7s"),disposition.parameter(io.ktor.http.ContentDisposition.Parameters.FileName))
            assertEquals(HttpStatusCode.NotFound,client.get(PATHS.merchantContract("missing")+"/"+suffix) { header(HttpHeaders.Authorization,"Bearer $adminToken") }.status)
        }
        transaction {
            com.sarqyt.server.db.Contracts.update({com.sarqyt.server.db.Contracts.id eq "files-contract"}) {
                it[status]=com.sarqyt.api.ContractStatus.PREPARED; it[com.sarqyt.server.db.Contracts.signature]=null
            }
        }
        assertEquals(HttpStatusCode.NotFound,client.get(PATHS.merchantContract("files-merchant")+"/signature") { header(HttpHeaders.Authorization,"Bearer $adminToken") }.status)
    }

    // ── Google Authenticator ─────────────────────────────────

    @Test
    fun `первый TOTP нельзя принять одновременно дважды`() {
        val auth = AuthService(config("ADMIN_TOTP_SECRET" to TOTP_SECRET))
        val now = Instant.ofEpochSecond(1_800_000_000)
        val code = Totp.codeAt(Totp.decodeBase32(TOTP_SECRET), Totp.step(now.epochSecond))
        val start = java.util.concurrent.CountDownLatch(1)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        try {
            val attempts = (1..2).map {
                pool.submit<Boolean> {
                    start.await()
                    try {
                        auth.verifyAdminTotp(code, "127.0.0.1", now)
                        true
                    } catch (e: ApiException) {
                        assertEquals(com.sarqyt.api.ErrorCode.INVALID_CODE, e.code)
                        false
                    }
                }
            }
            start.countDown()
            assertEquals(1, attempts.count { it.get(10, java.util.concurrent.TimeUnit.SECONDS) })
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `TOTP совпадает с тестовым вектором RFC 6238`() {
        // Секрет "12345678901234567890" из приложения B RFC 6238, SHA-1.
        val key = "12345678901234567890".toByteArray()
        assertEquals("287082", Totp.codeAt(key, Totp.step(59)))
        assertEquals("081804", Totp.codeAt(key, Totp.step(1111111109)))
        assertEquals("005924", Totp.codeAt(key, Totp.step(1234567890)))
        assertContentEquals(key, Totp.decodeBase32("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"))
        // Сгенерированный секрет: 32 символа Base32, ровно 160 бит, каждый раз новый.
        val generated = Totp.generateSecret()
        assertEquals(32, generated.length)
        assertEquals(20, Totp.decodeBase32(generated).size)
        assertFalse(generated == Totp.generateSecret())
    }

    @Test
    fun `короткий или кривой секрет TOTP не принимается`() {
        assertFailsWith<IllegalArgumentException> { config("ADMIN_TOTP_SECRET" to "ABCDEF").validate() }
        assertFailsWith<IllegalArgumentException> { config("ADMIN_TOTP_SECRET" to "1".repeat(32)).validate() }
        config("ADMIN_TOTP_SECRET" to TOTP_SECRET).validate()
    }

    @Test
    fun `с TOTP вход требует код из приложения`() = testApplication {
        val totpCfg = config("ADMIN_TOTP_SECRET" to TOTP_SECRET)
        application { module(totpCfg) }

        val first = client.post(PATHS.login) { json("""{"password":"$PASSWORD"}""") }.bodyAsText()
        assertTrue(first.contains("\"mfaRequired\":true"))
        assertTrue(first.contains("\"TOTP\""))
        assertFalse(Regex("\"token\":\"[^\"]+\"").containsMatchIn(first))

        val wrong = client.post(PATHS.login) { json("""{"password":"$PASSWORD","code":"${otherCode()}"}""") }
        assertEquals(HttpStatusCode.BadRequest, wrong.status)

        val code = currentCode()
        val ok = client.post(PATHS.login) { json("""{"password":"$PASSWORD","code":"$code"}""") }
        assertEquals(HttpStatusCode.OK, ok.status)
        val token = Regex("\"token\":\"([^\"]+)\"").find(ok.bodyAsText())!!.groupValues[1]
        assertEquals(
            HttpStatusCode.OK,
            client.get(PATHS.overview) { header(HttpHeaders.Authorization, "Bearer $token") }.status,
        )

        // Тот же код второй раз не пускает: подсмотренный через плечо бесполезен.
        val replay = client.post(PATHS.login) { json("""{"password":"$PASSWORD","code":"$code"}""") }
        assertEquals(HttpStatusCode.BadRequest, replay.status)
    }

    @Test
    fun `токен без TOTP не пускает в панель с TOTP`() = testApplication {
        // Токен, выданный до включения TOTP (или под старым секретом), гаснет.
        val plainToken = AuthService(cfg).issueToken("admin", subjectType = "admin")
        application { module(config("ADMIN_TOTP_SECRET" to TOTP_SECRET)) }
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.get(PATHS.overview) { header(HttpHeaders.Authorization, "Bearer $plainToken") }.status,
        )
    }

    private fun currentCode(): String =
        Totp.codeAt(Totp.decodeBase32(TOTP_SECRET), Totp.step(Instant.now().epochSecond))

    /** Код, гарантированно не попадающий в окно ±1 шаг. */
    private fun otherCode(): String {
        val key = Totp.decodeBase32(TOTP_SECRET)
        val now = Totp.step(Instant.now().epochSecond)
        val window = (now - 2..now + 2).map { Totp.codeAt(key, it) }.toSet()
        return (0..999_999).asSequence().map { it.toString().padStart(6, '0') }.first { it !in window }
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
