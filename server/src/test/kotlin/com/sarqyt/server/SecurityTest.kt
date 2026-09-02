package com.sarqyt.server

import com.sarqyt.api.ErrorCode
import com.sarqyt.model.Category
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Users
import com.sarqyt.server.security.constantTimeEquals
import com.sarqyt.server.security.clientIpFrom
import com.sarqyt.server.security.isTrustedProxy
import com.sarqyt.server.security.hmacSha256
import com.sarqyt.server.security.numericCode
import com.sarqyt.server.service.AuthService
import com.sarqyt.server.service.MerchantService
import com.sarqyt.server.service.OrderService
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Регрессы на дыры, найденные аудитом. Каждый тест соответствует
 * конкретной находке: если поведение вернётся, тест упадёт.
 */
class SecurityTest {

    private fun config(vararg env: Pair<String, String>): Config {
        val map = env.toMap()
        return Config.fromEnv { key ->
            map[key] ?: when (key) {
                "DATABASE_URL" -> "jdbc:h2:mem:sec-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
                else -> null
            }
        }
    }

    // ── Конфигурация ─────────────────────────────────────────

    @Test
    fun `боевые SMS при симулированной оплате всё равно требуют настоящий секрет`() {
        // Раньше isProduction был `!sms && !payments`, и этот режим —
        // ровно тот, через который идёт запуск, — стартовал с ключом из репозитория.
        val c = config("SMS_SIMULATED" to "false", "KASPI_WEBHOOK_SECRET" to "x", "CORS_HOSTS" to "sarqytapp.com")
        val e = assertFailsWith<IllegalArgumentException> { c.validate() }
        assertTrue(e.message!!.contains("JWT_SECRET"))
    }

    @Test
    fun `боевая оплата без секрета вебхука не стартует`() {
        val c = config(
            "PAYMENTS_SIMULATED" to "false",
            "JWT_SECRET" to "x".repeat(40),
            "CORS_HOSTS" to "sarqytapp.com",
        )
        val e = assertFailsWith<IllegalArgumentException> { c.validate() }
        assertTrue(e.message!!.contains("KASPI_WEBHOOK_SECRET"))
    }

    @Test
    fun `короткий секрет подписи не принимается`() {
        val c = config(
            "SMS_SIMULATED" to "false",
            "JWT_SECRET" to "short",
            "KASPI_WEBHOOK_SECRET" to "x",
            "CORS_HOSTS" to "sarqytapp.com",
        )
        assertFailsWith<IllegalArgumentException> { c.validate() }
    }

    @Test
    fun `в боевом режиме нельзя отдавать код входа в ответе API`() {
        val c = config(
            "SMS_SIMULATED" to "false",
            "SMS_CODE_IN_RESPONSE" to "true",
            "JWT_SECRET" to "x".repeat(40),
            "KASPI_WEBHOOK_SECRET" to "x",
            "CORS_HOSTS" to "sarqytapp.com",
        )
        assertFailsWith<IllegalArgumentException> { c.validate() }
    }

    @Test
    fun `в боевом режиме нужен явный список доменов для CORS`() {
        val c = config(
            "SMS_SIMULATED" to "false",
            "JWT_SECRET" to "x".repeat(40),
            "KASPI_WEBHOOK_SECRET" to "x",
        )
        val e = assertFailsWith<IllegalArgumentException> { c.validate() }
        assertTrue(e.message!!.contains("CORS_HOSTS"))
    }

    @Test
    fun `полностью симулированный сервер стартует без секретов`() {
        config().validate()
    }

    @Test
    fun `сид выключен по умолчанию`() {
        assertFalse(config().seedOnStart)
    }

    // ── Коды ─────────────────────────────────────────────────

    @Test
    fun `код входа шестизначный и с ведущими нулями`() {
        repeat(200) { assertEquals(6, numericCode(6).length) }
        assertTrue((1..2000).any { numericCode(6).startsWith("0") }, "ведущий ноль не должен теряться")
    }

    @Test
    fun `сравнение за постоянное время не путает значения`() {
        assertTrue(constantTimeEquals("abc", "abc"))
        assertFalse(constantTimeEquals("abc", "abd"))
        assertFalse(constantTimeEquals(null, "abc"))
    }

    // ── База ─────────────────────────────────────────────────

    private lateinit var cfg: Config
    private lateinit var auth: AuthService
    private lateinit var orders: OrderService
    private lateinit var merchants: MerchantService
    private var listingId = 0L

    @BeforeTest
    fun setUp() {
        cfg = config()
        Database.connect(cfg.databaseUrl, driver = "org.h2.Driver")
        auth = AuthService(cfg)
        orders = OrderService(cfg)
        merchants = MerchantService(cfg)
        transaction {
            SchemaUtils.create(*com.sarqyt.server.db.ALL_TABLES)
            listOf("user-a" to "+77001112233", "user-b" to "+77004445566").forEach { (id, phone) ->
                Users.insert {
                    it[Users.id] = id
                    it[Users.phone] = phone
                    it[createdAt] = Instant.now()
                }
            }
            Merchants.insert {
                it[id] = "mch-1"
                it[name] = "Пекарня"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = "https://example.invalid/x.jpg"
                it[loginCodeHash] = hmacSha256(cfg.jwtSecret, "ALM-1001-SECRET")
                it[createdAt] = Instant.now()
            }
            listingId = Listings.insertAndGetId {
                it[merchantId] = "mch-1"
                it[description] = "Бокс"
                it[price] = 1000
                it[oldPrice] = 3000
                it[bagsTotal] = 5
                it[bagsLeft] = 5
                it[pickupFrom] = Instant.now()
                it[pickupTo] = Instant.now().plus(2, ChronoUnit.HOURS)
                it[createdAt] = Instant.now()
            }.value
        }
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*com.sarqyt.server.db.ALL_TABLES) }

    @Test
    fun `чужой платёж не отдаётся вместе с кодом выдачи`() {
        val intent = orders.initPayment("user-a", listingId)
        orders.confirmPayment(intent.paymentId)

        // До правки любой авторизованный пользователь читал чужой заказ
        // по идентификатору платежа — вместе с кодом выдачи.
        val e = assertFailsWith<ApiException> { orders.paymentStatus("user-b", intent.paymentId) }
        assertEquals(404, e.status)
    }

    @Test
    fun `сумма из вебхука сверяется с суммой заказа`() {
        val intent = orders.initPayment("user-a", listingId)
        val e = assertFailsWith<ApiException> {
            orders.confirmPayment(intent.paymentId, "kaspi-1", paidAmount = 1)
        }
        assertEquals(ErrorCode.PAYMENT_FAILED, e.code)
    }

    @Test
    fun `коды выдачи шестизначные и не повторяются среди активных заказов`() {
        val codes = (1..5).map {
            val intent = orders.initPayment("user-a", listingId)
            orders.confirmPayment(intent.paymentId).pickupCode
        }
        codes.forEach { assertEquals(6, it.length) }
        assertEquals(codes.size, codes.toSet().size, "код выдачи не должен совпадать с чужим активным")
    }

    @Test
    fun `номера заказов не повторяются`() {
        val ids = (1..5).map {
            val intent = orders.initPayment("user-a", listingId)
            orders.confirmPayment(intent.paymentId).id
        }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `вход в кабинет по коду работает, а по чужому — нет`() {
        assertEquals("mch-1", merchants.loginByCode("alm-1001-secret").id)
        val e = assertFailsWith<ApiException> { merchants.loginByCode("ALM-1001") }
        assertEquals(401, e.status)
    }

    @Test
    fun `код входа не возвращается в ответе по умолчанию`() {
        assertNull(auth.requestCode("guest@example.com"), "код входа не должен уходить вызывающему")
    }

    @Test
    fun `код входа возвращается только при явном разрешении`() {
        val dev = AuthService(config("SMS_CODE_IN_RESPONSE" to "true"))
        val code = dev.requestCode("dev@example.com")
        assertEquals(6, code?.length)
    }

    @Test
    fun `выход отзывает ранее выданные токены`() {
        assertTrue(auth.isSessionAlive("user", "user-a", Instant.now()))
        auth.revokeSessions("user", "user-a")
        assertFalse(
            auth.isSessionAlive("user", "user-a", Instant.now().minusSeconds(60)),
            "токен, выданный до выхода, должен перестать работать",
        )
        assertTrue(auth.isSessionAlive("user", "user-a", Instant.now().plusSeconds(2)))
    }

    @Test
    fun `удаление аккаунта стирает персональные данные и гасит сессии`() {
        auth.deleteAccount("user-a")
        assertNull(auth.user("user-a"))
        assertFalse(auth.isSessionAlive("user", "user-a", Instant.now()))
        val (email, phone) = transaction {
            val row = Users.selectAll().where { Users.id eq "user-a" }.first()
            row[Users.email] to row[Users.phone]
        }
        assertNotEquals("+77001112233", phone)
        assertTrue(phone!!.startsWith("deleted:"))
        // Адрес затираем тоже: иначе удалённый аккаунт открывается обратно
        // запросом кода на ту же почту.
        assertTrue(email!!.startsWith("deleted:"))
    }

    // ── Доверие к X-Forwarded-For ────────────────────────────

    @Test
    fun `заголовку от постороннего адреса не верим`() {
        // Лимиты и блок-лист считаются по IP из X-Forwarded-For. Раньше
        // заголовку верили всегда: одна правка nginx на
        // $proxy_add_x_forwarded_for — и любой обходил и лимиты, и баны
        // одним заголовком.
        assertTrue(isTrustedProxy("127.0.0.1"), "хостовый nginx")
        assertTrue(isTrustedProxy("::1"))
        assertTrue(isTrustedProxy("172.18.0.5"), "сеть докера: контейнер витрины")
        assertTrue(isTrustedProxy("10.0.0.7"))
        assertTrue(isTrustedProxy("192.168.1.10"))

        assertFalse(isTrustedProxy("203.0.113.7"), "публичный адрес — не наш прокси")
        assertFalse(isTrustedProxy("172.32.0.1"), "172.32 вне диапазона 172.16/12")
        assertFalse(isTrustedProxy("8.8.8.8"))
    }

    @Test
    fun `в цепочке X-Forwarded-For берём крайний справа чужой адрес`() {
        // Прокси дописывают справа, а всё, что слева, мог прислать сам
        // клиент. Пока брали первый элемент, `proxy_add_x_forwarded_for`
        // где-нибудь по пути (а в webApp/nginx.conf он стоит) означал,
        // что присланное клиентом значение и есть ответ функции.
        assertEquals(
            "203.0.113.7",
            clientIpFrom("127.0.0.1", "203.0.113.7"),
            "хостовый nginx перезаписывает заголовок — адрес один",
        )
        assertEquals(
            "203.0.113.7",
            clientIpFrom("172.18.0.4", "203.0.113.7, 172.18.0.1"),
            "витрина дописала свой хоп справа",
        )
        assertEquals(
            "203.0.113.7",
            clientIpFrom("172.18.0.4", "1.2.3.4, 203.0.113.7"),
            "присланное клиентом значение слева не должно побеждать",
        )
        assertEquals(
            "203.0.113.7",
            clientIpFrom("172.18.0.4", "1.2.3.4, 10.0.0.1, 203.0.113.7, 172.18.0.1"),
            "чужой приватный адрес в подделке тоже не считается хопом",
        )

        assertEquals(
            "203.0.113.7",
            clientIpFrom("203.0.113.7", "1.2.3.4"),
            "от постороннего адреса заголовок игнорируется целиком",
        )
        assertEquals(
            "172.18.0.4",
            clientIpFrom("172.18.0.4", null),
            "заголовка нет — остаётся прямой адрес",
        )
        assertEquals(
            "172.18.0.4",
            clientIpFrom("172.18.0.4", "10.0.0.1, 172.18.0.1"),
            "вся цепочка своя — честнее прямой адрес",
        )
    }

    // ── Подпись вебхука ──────────────────────────────────────

    @Test
    fun `метка времени входит в подписываемое значение`() {
        // Без метки пара «тело + подпись» валидна вечно, и перехваченный
        // однажды вебхук повторяется в любой момент.
        val secret = "kaspi-secret"
        val body = """{"paymentId":"p-1","status":"SUCCESS"}"""
        val at = 1_700_000_000L

        val signed = hmacSha256(secret, "$at.$body")
        assertNotEquals(hmacSha256(secret, body), signed, "подпись без метки не должна совпадать")
        assertNotEquals(
            hmacSha256(secret, "${at + 1}.$body"),
            signed,
            "смена метки обязана менять подпись — иначе её подменят, не трогая подписи",
        )
        assertTrue(constantTimeEquals(hmacSha256(secret, "$at.$body"), signed))
    }
}
