package com.sarqyt.server

import com.sarqyt.api.PayoutAccountDto
import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.service.MerchantService
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Заведение правит свою карточку само.
 *
 * До этого название, адрес, фото и реквизиты заводились один раз при
 * одобрении заявки: переехавшее кафе оставалось на витрине по старому
 * адресу, пока не напишет нам. Здесь проверяется, что правка доходит
 * до базы и что через неё нельзя протащить того, чего в карточке быть
 * не должно.
 */
class MerchantProfileTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:profile-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "SEED_ON_START" -> "false"
            else -> null
        }
    }

    private lateinit var merchants: MerchantService
    private val shopId = "merchant-1"

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Merchants.insert {
                it[id] = shopId
                it[name] = "Пекарня"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = "https://example.invalid/old.jpg"
                it[serviceFee] = 350
                it[createdAt] = Instant.now()
            }
        }
        merchants = MerchantService(config)
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    @Test
    fun `заведение правит название, адрес, фото и реквизиты для выплат`() {
        val updated = merchants.updateProfile(
            merchantId = shopId,
            name = "Пекарня «Тандыр»",
            address = "Достык, 44",
            imageUrl = "https://example.invalid/new.jpg",
            // Реквизиты списывают с бумаги: счёт с пробелами, БИК строчными,
            // БИН через дефисы. В панели их копируют в платёжку — приводим
            // к тому виду, в котором их ждёт банк.
            payoutAccount = PayoutAccountDto(
                iban = "KZ86 125K ZT50 0410 0100",
                bic = "caspkzka",
                bin = "123-456-789-012",
                name = "  ИП Асанов  ",
            ),
            lat = 43.24,
            lng = 76.95,
        )

        assertEquals("Пекарня «Тандыр»", updated.name)
        assertEquals("Достык, 44", updated.address)
        assertEquals("https://example.invalid/new.jpg", updated.imageUrl)
        assertEquals("KZ86125KZT5004100100", updated.payoutAccount.iban)
        assertEquals("CASPKZKA", updated.payoutAccount.bic)
        assertEquals("123456789012", updated.payoutAccount.bin)
        assertEquals("ИП Асанов", updated.payoutAccount.name)

        val row = transaction { Merchants.selectAll().where { Merchants.id eq shopId }.first() }
        assertEquals(43.24, row[Merchants.lat], "точка на карте переезжает вместе с адресом")
        assertEquals(76.95, row[Merchants.lng])
    }

    @Test
    fun `точка на карте остаётся прежней, если адрес не искали`() {
        merchants.updateProfile(
            merchantId = shopId,
            name = "Пекарня",
            address = "Абая, 1",
            imageUrl = "",
            payoutAccount = account(),
        )

        val row = transaction { Merchants.selectAll().where { Merchants.id eq shopId }.first() }
        // Геокодер промахнулся или его не звали вовсе — заведение без точки
        // не находят вообще, и это хуже прежней точки.
        assertEquals(43.25, row[Merchants.lat])
        assertEquals(76.94, row[Merchants.lng])
    }

    @Test
    fun `карточка без названия и без адреса не сохраняется`() {
        assertEquals(
            400,
            assertFailsWith<ApiException> {
                merchants.updateProfile(shopId, name = " ", address = "Абая, 1", imageUrl = "", payoutAccount = PayoutAccountDto())
            }.status,
        )
        assertEquals(
            400,
            assertFailsWith<ApiException> {
                merchants.updateProfile(shopId, name = "Пекарня", address = "—", imageUrl = "", payoutAccount = PayoutAccountDto())
            }.status,
        )
    }

    @Test
    fun `ссылка на фото со скриптом не проходит`() {
        // Строка попадает в карточку на витрине как есть, и javascript:
        // оттуда отработает ровно так, как выглядит.
        val e = assertFailsWith<ApiException> {
            merchants.updateProfile(
                merchantId = shopId,
                name = "Пекарня",
                address = "Абая, 1",
                imageUrl = "javascript:alert(1)",
                payoutAccount = PayoutAccountDto(),
            )
        }
        assertEquals(400, e.status)
    }

    @Test
    fun `счёт с опечаткой не сохраняется молча`() {
        // Две цифры переставлены местами: длина та же, контрольная сумма —
        // нет. Банк такой платёж примет и вернёт через два дня, а заведение
        // всё это время будет считать, что деньги в пути.
        val e = assertFailsWith<ApiException> {
            merchants.updateProfile(
                merchantId = shopId,
                name = "Пекарня",
                address = "Абая, 1",
                imageUrl = "",
                payoutAccount = account(iban = "KZ86125KZT5004100010"),
            )
        }
        assertEquals(400, e.status, "перевод по такому счёту ушёл бы не туда")
    }

    @Test
    fun `половина реквизитов — это не реквизиты`() {
        // Один IBAN без БИН и получателя платёжку не заполняет: банк
        // проводит платёж по паре «счёт + БИН», и вечером выяснится,
        // что переводить всё ещё некуда.
        val e = assertFailsWith<ApiException> {
            merchants.updateProfile(
                merchantId = shopId,
                name = "Пекарня",
                address = "Абая, 1",
                imageUrl = "",
                payoutAccount = PayoutAccountDto(iban = "KZ86125KZT5004100100"),
            )
        }
        assertEquals(400, e.status)
    }

    @Test
    fun `пустые реквизиты — законное состояние`() {
        // Заведение только подключилось и счёт ещё не ввело: сохранить
        // название с адресом это мешать не должно. Про пустой счёт кабинет
        // напоминает сам — восклицательным знаком на «Профиле».
        val updated = merchants.updateProfile(
            merchantId = shopId,
            name = "Пекарня",
            address = "Абая, 1",
            imageUrl = "",
            payoutAccount = PayoutAccountDto(),
        )
        assertEquals(false, updated.payoutAccount.filled)
    }

    @Test
    fun `реквизиты заполняются один раз, дальше их меняет только поддержка`() {
        merchants.updateProfile(shopId, name = "Пекарня", address = "Абая, 1", imageUrl = "", payoutAccount = account())

        // Название и фото правятся дальше — с теми же реквизитами.
        val renamed = merchants.updateProfile(shopId, name = "Пекарня №1", address = "Абая, 1", imageUrl = "", payoutAccount = account())
        assertEquals("Пекарня №1", renamed.name)

        // А счёт из кабинета уже не меняется: ни на другой, ни на пустой.
        assertFailsWith<ApiException> {
            merchants.updateProfile(shopId, name = "Пекарня", address = "Абая, 1", imageUrl = "",
                payoutAccount = account().copy(name = "ИП Чужой"))
        }
        assertFailsWith<ApiException> {
            merchants.updateProfile(shopId, name = "Пекарня", address = "Абая, 1", imageUrl = "", payoutAccount = PayoutAccountDto())
        }
        val iban = transaction { Merchants.selectAll().where { Merchants.id eq shopId }.first()[Merchants.payoutIban] }
        assertEquals("KZ86125KZT5004100100", iban)
    }

    /** Годные реквизиты: их проверяет банк, а не мы, — поэтому они настоящие по форме. */
    private fun account(iban: String = "KZ86125KZT5004100100") = PayoutAccountDto(
        iban = iban,
        bic = "CASPKZKA",
        bin = "123456789012",
        name = "ИП Асанов",
    )
}
