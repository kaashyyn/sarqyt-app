package com.sarqyt.server

import com.sarqyt.api.ApplicationStatus
import com.sarqyt.api.ApproveApplicationRequest
import com.sarqyt.api.PartnerApplicationRequest
import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.service.AdminService
import com.sarqyt.server.service.AuthService
import com.sarqyt.server.service.MerchantService
import com.sarqyt.server.service.OrderService
import com.sarqyt.server.service.PartnerService
import com.sarqyt.server.service.EmailGateway
import com.sarqyt.server.db.TelegramAlerts
import kotlin.test.assertFalse
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Путь заведения от анкеты до первого бокса.
 *
 * До появления одобрения заявки лежали в базе мёртвым грузом: заведение
 * заводили руками, а телефон владельца привязывали отдельным действием,
 * про которое забывали — и владелец не мог войти в собственный кабинет.
 */
class ApplicationApprovalTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:apply-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "JWT_SECRET" -> "x".repeat(40)
            else -> null
        }
    }

    private lateinit var admin: AdminService
    private lateinit var partner: PartnerService
    private lateinit var merchants: MerchantService

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction { SchemaUtils.create(*ALL_TABLES) }
        merchants = MerchantService(config)
        partner = PartnerService(AuthService(config), merchants)
        admin = AdminService(config, Monitoring(), OrderService(config))
    }

    /** Почта без сети: письма остаются здесь. */
    private class RecordingEmail(var works: Boolean = true) : EmailGateway(apiKey = "test", from = "Sarqyt <noreply@sarqytapp.com>") {
        val letters = mutableListOf<Triple<String, String, String>>()
        override fun letter(to: String, subject: String, text: String): Outcome {
            if (!works) return Outcome.Failed("NETWORK_ERROR")
            letters += Triple(to, subject, text)
            return Outcome.Sent
        }
    }

    @Test
    fun `после одобрения код кабинета уходит владельцу на почту`() {
        val mail = RecordingEmail()
        val approver = AdminService(config, Monitoring(), OrderService(config), email = mail)
        val application = apply()

        val approved = approver.approveApplication(application.id, ApproveApplicationRequest(lat = 43.24, lng = 76.89))

        assertTrue(approved.codeEmailed)
        val (to, subject, text) = mail.letters.single()
        assertEquals("owner@example.com", to)
        assertTrue("Пекарня у дома" in subject)
        assertTrue(approved.loginCode in text, "в письме тот самый постоянный код")
    }

    @Test
    fun `сбой почты не отменяет одобрение`() {
        val approver = AdminService(config, Monitoring(), OrderService(config), email = RecordingEmail(works = false))
        val application = apply()

        val approved = approver.approveApplication(application.id, ApproveApplicationRequest(lat = 43.24, lng = 76.89))

        assertFalse(approved.codeEmailed, "админ должен знать, что код придётся передать самому")
        assertEquals(1, transaction { Merchants.selectAll().count() })
    }

    @Test
    fun `о новой заявке приходит уведомление в Telegram без почты и телефона`() {
        val withBot = Config.fromEnv { key ->
            when (key) {
                "DATABASE_URL" -> config.databaseUrl
                "JWT_SECRET" -> "x".repeat(40)
                "TELEGRAM_BOT_TOKEN" -> "test"
                "TELEGRAM_BOT_ADMINS" -> "100"
                else -> null
            }
        }
        val applications = PartnerService(AuthService(withBot), merchants, withBot)

        val application = applications.apply(
            PartnerApplicationRequest(
                name = "Кофейня", categories = listOf(Category.COFFEE), city = "almaty", address = "Абая, 5",
                email = "coffee@example.com", phone = "+77001112233", contactName = "Ерлан",
            ),
            ip = "127.0.0.1",
        )

        val alert = transaction { TelegramAlerts.selectAll().single()[TelegramAlerts.message] }
        assertTrue("Новая заявка" in alert && "Кофейня" in alert && application.id in alert)
        assertFalse("coffee@example.com" in alert)
        assertFalse("1112233" in alert)
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    private fun apply(
        phone: String = "+77001234567",
        email: String = "owner@example.com",
    ) = partner.apply(
        PartnerApplicationRequest(
            name = "Пекарня у дома",
            categories = listOf(Category.BAKERY, Category.COFFEE),
            city = "almaty",
            address = "Абая, 1",
            contactName = "Айгүл",
            email = email,
            phone = phone,
        ),
        ip = "127.0.0.1",
    )

    @Test
    fun `одобрение создаёт заведение, привязывает владельца и выдаёт код`() {
        val application = apply()

        val approved = admin.approveApplication(
            application.id,
            ApproveApplicationRequest(lat = 43.24, lng = 76.89),
        )

        assertTrue(approved.loginCode.isNotBlank())
        assertEquals(ApplicationStatus.APPROVED, admin.applications().first().status)

        // Код из ответа — рабочий: им входят с планшета на кассе.
        val byCode = merchants.loginByCode(approved.loginCode)
        assertEquals(approved.merchantId, byCode.id)
        assertEquals("Пекарня у дома", byCode.name)
        // Основная категория — первая из заявки: выбирать её за заведение
        // мы не будем, а карточка на витрине показывает одну иконку.
        assertEquals(Category.BAKERY, byCode.category)

        val ownerPhone = transaction {
            Merchants.selectAll().where { Merchants.id eq approved.merchantId }.first()[Merchants.ownerPhone]
        }
        assertEquals("+77001234567", ownerPhone, "телефон из заявки — контакт владельца")
    }

    @Test
    fun `заведение из одобренной заявки сразу может выставить товар`() {
        val approved = admin.approveApplication(
            apply().id,
            ApproveApplicationRequest(lat = 43.24, lng = 76.89),
        )

        val listing = merchants.createListing(
            merchantId = approved.merchantId,
            description = "Выпечка дня",
            price = 900,
            oldPrice = 2700,
            bags = 4,
            date = java.time.LocalDate.now(com.sarqyt.server.db.KZ_ZONE).toString(),
            from = "23:00",
            to = "23:59",
        )

        assertEquals(4, listing.bagsLeft)
        assertEquals("Пекарня у дома", listing.name)
    }

    @Test
    fun `дважды одобрить одну заявку нельзя`() {
        val application = apply()
        admin.approveApplication(application.id, ApproveApplicationRequest(lat = 43.24, lng = 76.89))

        val e = assertFailsWith<ApiException> {
            admin.approveApplication(application.id, ApproveApplicationRequest(lat = 43.24, lng = 76.89))
        }
        assertEquals(409, e.status)
    }

    @Test
    fun `второй филиал с той же почтой подключается`() {
        val first = admin.approveApplication(apply().id, ApproveApplicationRequest(lat = 43.24, lng = 76.89))
        val second = admin.approveApplication(apply().id, ApproveApplicationRequest(lat = 43.20, lng = 76.90))

        // У филиалов одного владельца почта общая: при входе по ней
        // филиал выбирается его кодом (PartnerLoginTest).
        val emails = transaction {
            listOf(first.merchantId, second.merchantId).map { id ->
                Merchants.selectAll().where { Merchants.id eq id }.first()[Merchants.ownerEmail]
            }
        }
        assertEquals(1, emails.distinct().size)
    }

    @Test
    fun `второй филиал с тем же телефоном и другой почтой подключается`() {
        val first = admin.approveApplication(apply().id, ApproveApplicationRequest(lat = 43.24, lng = 76.89))
        val second = admin.approveApplication(
            apply(email = "branch2@example.com").id,
            ApproveApplicationRequest(lat = 43.20, lng = 76.90),
        )

        // Входят по почте, телефон — только контакт: у филиалов одного
        // владельца он общий, и второй не падает на уникальности номера.
        val phones = transaction {
            listOf(first.merchantId, second.merchantId).map { id ->
                Merchants.selectAll().where { Merchants.id eq id }.first()[Merchants.ownerPhone]
            }
        }
        assertEquals(listOf("+77001234567", "+77001234567"), phones)
    }

    @Test
    fun `отклонённая заявка не создаёт заведение`() {
        val application = apply()
        admin.rejectApplication(application.id)

        assertEquals(ApplicationStatus.REJECTED, admin.applications().first().status)
        assertEquals(0, transaction { Merchants.selectAll().count() }.toInt())

        val e = assertFailsWith<ApiException> {
            admin.approveApplication(application.id, ApproveApplicationRequest(lat = 43.24, lng = 76.89))
        }
        assertEquals(409, e.status)
    }

    @Test
    fun `исправленный при одобрении адрес попадает на витрину`() {
        // В заявке адрес пишет заведение, и он бывает любым — вплоть до
        // почты не в том поле. Правка при одобрении — последний момент,
        // когда это можно починить: потом строку читает покупатель.
        val approved = admin.approveApplication(
            apply().id,
            ApproveApplicationRequest(lat = 43.24, lng = 76.89, address = "Абая 150/230, ТРЦ Мега"),
        )

        val address = transaction {
            Merchants.selectAll().where { Merchants.id eq approved.merchantId }.first()[Merchants.address]
        }
        assertEquals("Абая 150/230, ТРЦ Мега", address)
    }

    @Test
    fun `пустой адрес при одобрении оставляет адрес из заявки`() {
        val approved = admin.approveApplication(apply().id, ApproveApplicationRequest(lat = 43.24, lng = 76.89))

        val address = transaction {
            Merchants.selectAll().where { Merchants.id eq approved.merchantId }.first()[Merchants.address]
        }
        assertEquals("Абая, 1", address)
    }
}
