package com.sarqyt.server

import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.AdminService
import com.sarqyt.server.service.AuthService
import com.sarqyt.server.service.MerchantService
import com.sarqyt.server.service.OrderService
import com.sarqyt.server.service.PartnerService
import com.sarqyt.server.service.EmailGateway
import com.sarqyt.server.monitor.Monitoring
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import com.sarqyt.server.security.hmacSha256
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Duration
import java.time.Instant
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Вход владельца заведения в кабинет по своей почте — тем же кодом
 * из письма, что и у покупателей.
 */
class PartnerLoginTest {

    private val ownerEmail = "owner@example.com"

    private lateinit var config: Config
    private lateinit var auth: AuthService
    private lateinit var partners: PartnerService
    private lateinit var admin: AdminService
    private lateinit var gateway: FakeGateway

    /** Отдаёт код прямо в тест: настоящий провайдер здесь не нужен. */
    private class FakeGateway : EmailGateway("test-key", "Sarqyt <no@reply>") {
        var lastCode: String? = null

        override fun send(email: String, code: String, ttl: Duration): Outcome {
            lastCode = code
            return Outcome.Sent
        }
    }

    @BeforeTest
    fun setUp() {
        config = Config.fromEnv { key ->
            when (key) {
                "DATABASE_URL" -> "jdbc:h2:mem:partner-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
                else -> null
            }
        }
        Database.connect(config.databaseUrl, user = "sa", password = "")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Merchants.insert {
                it[id] = "mch-1"
                it[name] = "Пекарня"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = "https://example.invalid/x.jpg"
                it[ownerEmail] = this@PartnerLoginTest.ownerEmail
                it[createdAt] = Instant.now()
            }
        }
        gateway = FakeGateway()
        auth = AuthService(config, gateway)
        val merchants = MerchantService(config)
        partners = PartnerService(auth, merchants)
        admin = AdminService(config, Monitoring(secretSegment = ""), OrderService(config))
    }

    private fun signIn(email: String = ownerEmail): String {
        partners.requestCode(email)
        return gateway.lastCode!!
    }

    @Test
    fun `владелец входит в кабинет по коду из письма`() {
        val response = partners.verify(ownerEmail, signIn())

        assertEquals("mch-1", response.merchant.id)
        assertEquals(ownerEmail, response.user.email)
        assertTrue(auth.isSessionAlive("merchant", "mch-1", Instant.now()))
    }

    @Test
    fun `чужому адресу код не отправляется вовсе`() {
        // Отказ молчаливый: ответ для привязанного и непривязанного адреса
        // одинаков. Раньше здесь летел 401 «не привязан», и эндпоинт работал
        // проверялкой «эта почта — владелец кафе?»: список заведений из 2ГИС
        // превращался в список целей для фишинга.
        assertNull(partners.requestCode("stranger@example.com"))
        assertNull(gateway.lastCode, "письма в пустоту чужим адресам мы не шлём")
    }

    @Test
    fun `код по непривязанному адресу не подходит`() {
        // Молчаливый отказ не должен превратиться в открытую дверь:
        // кода на этот адрес не выдавалось, значит и войти нельзя.
        partners.requestCode("stranger@example.com")
        val e = assertFailsWith<ApiException> { partners.verify("stranger@example.com", "123456") }
        assertEquals(400, e.status)
    }

    @Test
    fun `вход в кабинет не заводит покупателю аккаунт`() {
        partners.verify(ownerEmail, signIn())

        val users = transaction { Users.selectAll().where { Users.email eq ownerEmail }.count() }
        assertEquals(0, users, "партнёрский вход — это кабинет, а не аккаунт покупателя")
    }

    @Test
    fun `выключённое заведение не пускает владельца`() {
        admin.setMerchantActive("mch-1", false)

        // Тот же молчаливый отказ: выключенное заведение не отличается
        // снаружи от несуществующего.
        assertNull(partners.requestCode(ownerEmail))
        assertNull(gateway.lastCode)
    }

    @Test
    fun `адрес приводится к единому виду при привязке и при входе`() {
        admin.setMerchantOwnerEmail("mch-1", "  Owner2@Example.COM ")

        val stored = transaction {
            Merchants.selectAll().where { Merchants.id eq "mch-1" }.first()[Merchants.ownerEmail]
        }
        assertEquals("owner2@example.com", stored)

        // Тот же человек, записанный иначе, — тот же кабинет.
        val response = partners.verify("OWNER2@example.com", signIn("owner2@Example.com"))
        assertEquals("mch-1", response.merchant.id)
    }

    /** Второй филиал того же владельца; у первого код ALM-FIRST1. */
    private fun addSecondBranch(email: String? = ownerEmail) = transaction {
        Merchants.update({ Merchants.id eq "mch-1" }) {
            it[loginCodeHash] = hmacSha256(config.codeHmacKey, "ALM-FIRST1")
        }
        Merchants.insert {
            it[id] = "mch-2"
            it[name] = "Кофейня"
            it[category] = Category.CAFE
            it[city] = "almaty"
            it[lat] = 43.24
            it[lng] = 76.91
            it[address] = "Абая, 2"
            it[imageUrl] = "https://example.invalid/y.jpg"
            it[ownerEmail] = email
            it[loginCodeHash] = hmacSha256(config.codeHmacKey, "ALM-SECND2")
            it[createdAt] = Instant.now()
        }
    }

    @Test
    fun `одну почту можно привязать к двум филиалам`() {
        addSecondBranch(email = null)

        admin.setMerchantOwnerEmail("mch-2", ownerEmail)

        val owners = transaction { Merchants.selectAll().where { Merchants.ownerEmail eq ownerEmail }.count() }
        assertEquals(2, owners)
    }

    @Test
    fun `владелец двух филиалов выбирает филиал его кодом`() {
        addSecondBranch()

        val second = partners.verify(ownerEmail, signIn(), merchantCode = " alm-secnd2 ")
        assertEquals("mch-2", second.merchant.id)

        val first = partners.verify(ownerEmail, signIn(), merchantCode = "ALM-FIRST1")
        assertEquals("mch-1", first.merchant.id)
    }

    @Test
    fun `без кода филиала письмо остаётся в силе`() {
        addSecondBranch()
        val code = signIn()

        val e = assertFailsWith<ApiException> { partners.verify(ownerEmail, code) }
        assertEquals(400, e.status)
        assertTrue("код филиала" in e.message.orEmpty())

        // Тот же код из письма подходит со второй попытки, уже с филиалом.
        assertEquals("mch-2", partners.verify(ownerEmail, code, merchantCode = "ALM-SECND2").merchant.id)
    }

    @Test
    fun `код чужого филиала не пускает`() {
        addSecondBranch()
        transaction {
            Merchants.insert {
                it[id] = "mch-3"
                it[name] = "Чужое кафе"
                it[category] = Category.CAFE
                it[city] = "almaty"
                it[lat] = 43.23
                it[lng] = 76.90
                it[address] = "Абая, 3"
                it[imageUrl] = "https://example.invalid/z.jpg"
                it[ownerEmail] = "other@example.com"
                it[loginCodeHash] = hmacSha256(config.codeHmacKey, "ALM-OTHER3")
                it[createdAt] = Instant.now()
            }
        }

        val e = assertFailsWith<ApiException> {
            partners.verify(ownerEmail, signIn(), merchantCode = "ALM-OTHER3")
        }
        assertEquals(400, e.status)
    }

    @Test
    fun `без кода из письма сервер не выдаёт, что у почты несколько филиалов`() {
        addSecondBranch()
        signIn()
        // Неверный код из письма: ответ тот же, что у почты с одним филиалом,
        // — ни «несколько филиалов», ни «код филиала не подходит».
        val noBranch = assertFailsWith<ApiException> { partners.verify(ownerEmail, "000000") }
        assertEquals("Неверный код", noBranch.message)
        val foreignBranch = assertFailsWith<ApiException> { partners.verify(ownerEmail, "000000", merchantCode = "ALM-NOPE00") }
        assertEquals("Неверный код", foreignBranch.message)
    }

    @Test
    fun `владельцу одного филиала код филиала не нужен`() {
        val response = partners.verify(ownerEmail, signIn(), merchantCode = "ALM-WHATEVER")
        assertEquals("mch-1", response.merchant.id)
    }
}
