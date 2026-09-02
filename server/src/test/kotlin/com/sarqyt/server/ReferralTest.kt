package com.sarqyt.server

import com.sarqyt.api.CreateReferralRequest
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.ReferralPlatform
import com.sarqyt.api.ReferralSource
import com.sarqyt.model.Category
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.ReferralClicks
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.ReferralService
import com.sarqyt.server.service.isBot
import com.sarqyt.server.service.platformOf
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.testing.testApplication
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
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val ANDROID_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126 Mobile Safari/537.36"
private const val IPHONE_UA =
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1"
private const val DESKTOP_UA =
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126 Safari/537.36"

/**
 * Ссылки блогеров: развилка по платформе, атрибуция и отчёт.
 *
 * Главное, что здесь проверяется, — что код блогера доезжает до Play
 * параметром `referrer`. Это единственный поддерживаемый способ узнать
 * источник установки на Android, и потеря этого параметра не ломает
 * ничего заметного: ссылка продолжает работать, просто вся статистика
 * блогеров тихо обнуляется.
 */
class ReferralTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:referral-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "PLAY_STORE_URL" -> PLAY
            "APP_STORE_URL" -> APPSTORE
            "PUBLIC_SITE_URL" -> "https://sarqytapp.com"
            else -> null
        }
    }

    private companion object {
        const val PLAY = "https://play.google.com/store/apps/details?id=com.sarqytapp"
        const val APPSTORE = "https://apps.apple.com/kz/app/sarqyt/id123456789"
        const val CODE = "aizhan"
        const val BUYER = "user-referred"
    }

    private lateinit var referrals: ReferralService

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction { SchemaUtils.create(*ALL_TABLES) }
        referrals = ReferralService(config)
        referrals.create(CreateReferralRequest(code = CODE, blogger = "Айжан", rewardPerOrder = 500))
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    private fun Application.server() = module(config)

    // ── Развилка по платформе ────────────────────────────────

    @Test
    fun `android uhodit v play s kodom v referrer`() {
        val target = referrals.target(CODE, ANDROID_UA, "10.0.0.1")

        assertEquals(ReferralPlatform.ANDROID, target.platform)
        // Именно `referrer`, а не любой свой параметр: Play сохраняет
        // при установке только его и отдаёт через Install Referrer API.
        assertContains(target.storeUrl, "referrer=$CODE")
        assertTrue(target.storeUrl.startsWith(PLAY))
    }

    @Test
    fun `iphone uhodit v app store bez koda`() {
        val target = referrals.target(CODE, IPHONE_UA, "10.0.0.1")

        assertEquals(ReferralPlatform.IOS, target.platform)
        // Передавать код в App Store некуда: Apple не сохраняет источник
        // установки и приложению его не отдаёт. Код человек введёт сам.
        assertEquals(APPSTORE, target.storeUrl)
    }

    @Test
    fun `kompyuteru stora net - budet stranica`() {
        val target = referrals.target(CODE, DESKTOP_UA, "10.0.0.1")

        assertEquals(ReferralPlatform.OTHER, target.platform)
        assertEquals("", target.storeUrl)
        // Код и имя всё равно известны — страница покажет их и QR.
        assertEquals(CODE, target.code)
        assertEquals("Айжан", target.blogger)
    }

    @Test
    fun `bez peremennyh okruzheniya adresa storov vsyo ravno est`() {
        // Забытая строка в .env не должна тихо превращать переход
        // с телефона в страницу-заглушку: оба адреса — дефолты Config.
        val bare = Config.fromEnv { key ->
            if (key == "DATABASE_URL") config.databaseUrl else null
        }
        val service = ReferralService(bare)

        assertTrue(service.target(CODE, ANDROID_UA, "10.0.0.1").storeUrl.startsWith("https://play.google.com/"))
        assertEquals(
            "https://apps.apple.com/kz/app/sarqyt-app/id6803882511",
            service.target(CODE, IPHONE_UA, "10.0.0.1").storeUrl,
        )
    }

    @Test
    fun `chuzhoy kod ne lomaet ssylku`() {
        val target = referrals.target("net-takogo", ANDROID_UA, "10.0.0.1")

        // Человек всё равно доходит до стора — просто без атрибуции.
        assertEquals(PLAY, target.storeUrl)
        assertEquals("", target.code)
        assertEquals(0, clicks())
    }

    @Test
    fun `vyklyuchennaya ssylka bolshe ne atributiruet`() {
        referrals.setActive(CODE, active = false)

        val target = referrals.target(CODE, ANDROID_UA, "10.0.0.1")

        assertEquals(PLAY, target.storeUrl)
        assertEquals("", target.code)
    }

    // ── Клики ────────────────────────────────────────────────

    @Test
    fun `klik zapisyvaetsya s ploshadkoy i bez syrogo ip`() {
        referrals.target(CODE, ANDROID_UA, "203.0.113.7")

        val row = transaction { ReferralClicks.selectAll().single() }
        assertEquals("android", row[ReferralClicks.platform])
        // Сырого адреса в базе быть не должно: считать по нему нечего,
        // а персональные данные это ровно те же.
        assertFalse(row[ReferralClicks.ipHash].contains("203.0.113.7"))
        assertTrue(row[ReferralClicks.ipHash].isNotBlank())
    }

    @Test
    fun `preview messendzhera ne schitaetsya perehodom`() {
        // Telegram и WhatsApp дёргают ссылку на каждую пересылку: без
        // отсечки блогер видел бы сотни «переходов» с одного репоста.
        referrals.target(CODE, "TelegramBot (like TwitterBot)", "10.0.0.1")
        referrals.target(CODE, "WhatsApp/2.23", "10.0.0.1")

        assertEquals(0, clicks())
    }

    // ── Привязка ─────────────────────────────────────────────

    @Test
    fun `kod privyazyvaetsya k akkauntu odin raz`() {
        insertUser()

        val first = referrals.attach(BUYER, CODE, ReferralSource.INSTALL_REFERRER)
        assertTrue(first.attached)

        referrals.create(CreateReferralRequest(code = "vtoroy", blogger = "Другой"))
        val second = referrals.attach(BUYER, "vtoroy", ReferralSource.MANUAL)

        // Переустановка по чужой ссылке не должна переписывать историю:
        // иначе два блогера получили бы одного человека по очереди.
        assertFalse(second.attached)
        assertEquals(CODE, transaction { Users.selectAll().single()[Users.referredBy] })
    }

    @Test
    fun `nesushestvuyushiy kod ne oshibka`() {
        insertUser()

        val result = referrals.attach(BUYER, "netu", ReferralSource.MANUAL)

        // Покупателю реферальная программа не видна вовсе, и ошибка
        // на экране витрины объяснила бы ему только то, что мы сломались.
        assertFalse(result.attached)
    }

    // ── Отчёт ────────────────────────────────────────────────

    @Test
    fun `otchyot schitaet perehody privyazki zakazy i nachislenie`() {
        insertUser()
        referrals.target(CODE, ANDROID_UA, "10.0.0.1")
        referrals.target(CODE, IPHONE_UA, "10.0.0.2")
        referrals.attach(BUYER, CODE, ReferralSource.INSTALL_REFERRER)
        insertOrder("ord-1", OrderStatus.PICKED_UP, paid = 1550)
        insertOrder("ord-2", OrderStatus.CANCELLED, paid = 1550)

        val report = referrals.list().single()

        assertEquals(2, report.clicks)
        assertEquals(1, report.clicksAndroid)
        assertEquals(1, report.clicksIos)
        assertEquals(1, report.installs)
        assertEquals(1, report.installsMeasured)
        // Отменённый заказ не считается: деньги вернулись покупателю,
        // и платить за него блогеру не за что.
        assertEquals(1, report.orders)
        assertEquals(1550, report.revenue)
        assertEquals(500, report.reward)
        assertEquals("https://sarqytapp.com/go/$CODE", report.url)
    }

    @Test
    fun `kod ne otdayotsya dvum blogeram`() {
        val error = assertFailsWith<ApiException> {
            referrals.create(CreateReferralRequest(code = CODE.uppercase(), blogger = "Кто-то ещё"))
        }

        // Регистр не значим: ссылку диктуют голосом, и «AIZHAN» — тот же
        // код. Молча завести второй было бы худшим из возможных исходов.
        assertEquals(ErrorCode.REFERRAL_CODE_TAKEN, error.code)
        assertContains(error.message, "Айжан")
    }

    @Test
    fun `kirillica v kode ne prinimaetsya`() {
        val error = assertFailsWith<ApiException> {
            referrals.create(CreateReferralRequest(code = "айжан", blogger = "Айжан"))
        }
        assertEquals(ErrorCode.VALIDATION, error.code)
    }

    // ── HTTP ─────────────────────────────────────────────────

    @Test
    fun `go otvechaet vremennym redirektom`() = testApplication {
        application { server() }
        val client = createClient { followRedirects = false }

        val response = client.get("/go/$CODE") { header(HttpHeaders.UserAgent, ANDROID_UA) }

        // 302, а не 301: постоянный редирект браузер запоминает навсегда,
        // и выключенная ссылка продолжала бы вести в стор у всех,
        // кто по ней уже ходил.
        assertEquals(HttpStatusCode.Found, response.status)
        assertContains(response.headers[HttpHeaders.Location].orEmpty(), "referrer=$CODE")
    }

    @Test
    fun `head otvechaet tem zhe redirektom i ne schitaet klik`() = testApplication {
        application { server() }
        val client = createClient { followRedirects = false }

        val response = client.head("/go/$CODE") { header(HttpHeaders.UserAgent, ANDROID_UA) }

        // Раньше здесь был 404: маршрут объявлен как `get`, и аптайм-мониторы
        // с частью превью-краулеров видели ссылку блогера как битую.
        assertEquals(HttpStatusCode.Found, response.status)
        assertContains(response.headers[HttpHeaders.Location].orEmpty(), "referrer=$CODE")
        // HEAD не отправляет ни один браузер по нажатию — за ним всегда
        // машина, и в отчёте блогера ей места нет.
        assertEquals(0, clicks())
    }

    @Test
    fun `s kompyutera go otdayot stranicu s qr i promokodom`() = testApplication {
        application { server() }

        val response = client.get("/go/$CODE") { header(HttpHeaders.UserAgent, DESKTOP_UA) }
        val body = response.bodyAsText()

        assertEquals(HttpStatusCode.OK, response.status)
        assertContains(body, "<svg")
        assertContains(body, CODE.uppercase())
        assertContains(body, "Айжан")

        // В готовой странице доллара быть не может: ни в разметке, ни в CSS,
        // ни в data-URI орнамента его нет. Если он там появился — значит,
        // подстановка в шаблоне не сработала и в HTML уехало имя переменной.
        // Ровно так `translate(${'$'}cx,${'$'}cy)` однажды доехал до прода
        // и оставил страницу без орнамента.
        assertFalse(body.contains('$'))
    }

    @Test
    fun `imya blogera ekraniruetsya v stranice`() = testApplication {
        referrals.create(CreateReferralRequest(code = "xss", blogger = "<script>alert(1)</script>"))
        application { server() }

        val body = client.get("/go/xss") { header(HttpHeaders.UserAgent, DESKTOP_UA) }.bodyAsText()

        assertFalse(body.contains("<script>alert(1)</script>"))
        assertContains(body, "&lt;script&gt;")
    }

    // ── Разбор User-Agent ────────────────────────────────────

    @Test
    fun `android opoznayotsya nesmotrya na linux v stroke`() {
        // В строке Android-браузера есть и "linux", и "mobile" — важно,
        // что порядок проверок не даёт спутать его с чем-то ещё.
        assertEquals(ReferralPlatform.ANDROID, platformOf(ANDROID_UA))
        assertEquals(ReferralPlatform.IOS, platformOf(IPHONE_UA))
        assertEquals(ReferralPlatform.OTHER, platformOf(DESKTOP_UA))
        assertEquals(ReferralPlatform.OTHER, platformOf(""))
    }

    @Test
    fun `pustoy user agent schitaetsya botom`() {
        assertTrue(isBot(""))
        assertTrue(isBot("facebookexternalhit/1.1"))
        assertFalse(isBot(ANDROID_UA))
        assertFalse(isBot(IPHONE_UA))
    }

    // ── Вспомогательное ──────────────────────────────────────

    private fun clicks() = transaction { ReferralClicks.selectAll().count().toInt() }

    private fun insertUser() = transaction {
        Users.insert {
            it[id] = BUYER
            it[email] = "referred@example.com"
            it[createdAt] = Instant.now()
        }
    }

    private fun insertOrder(orderId: String, status: OrderStatus, paid: Int) = transaction {
        val merchant = Merchants.selectAll().firstOrNull()?.get(Merchants.id) ?: run {
            Merchants.insert {
                it[id] = "mch-ref"
                it[name] = "Пекарня"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = "https://example.invalid/x.jpg"
                it[serviceFee] = 350
                it[createdAt] = Instant.now()
            }
            "mch-ref"
        }
        val listing = Listings.insertAndGetId {
            it[merchantId] = merchant
            it[description] = "Бокс"
            it[price] = 1200
            it[oldPrice] = 4000
            it[bagsTotal] = 3
            it[bagsLeft] = 3
            it[pickupFrom] = Instant.now()
            it[pickupTo] = Instant.now().plus(2, ChronoUnit.HOURS)
            it[createdAt] = Instant.now()
        }.value
        Orders.insert {
            it[id] = orderId
            it[userId] = BUYER
            it[listingId] = listing
            it[Orders.status] = status
            it[pickupCode] = "AB12"
            it[pricePaid] = paid
            it[serviceFee] = 350
            it[savedMoney] = 2800
            it[createdAt] = Instant.now()
        }
    }
}
