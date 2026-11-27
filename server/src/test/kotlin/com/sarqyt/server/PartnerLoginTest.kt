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

    @Test
    fun `одну почту нельзя привязать к двум заведениям`() {
        transaction {
            Merchants.insert {
                it[id] = "mch-2"
                it[name] = "Кофейня"
                it[category] = Category.CAFE
                it[city] = "almaty"
                it[lat] = 43.24
                it[lng] = 76.91
                it[address] = "Абая, 2"
                it[imageUrl] = "https://example.invalid/y.jpg"
                it[createdAt] = Instant.now()
            }
        }

        val e = assertFailsWith<ApiException> { admin.setMerchantOwnerEmail("mch-2", ownerEmail) }
        assertEquals(400, e.status)
    }
}
