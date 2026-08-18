package com.sarqyt.server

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
 * До этого название, адрес, фото и номер Kaspi заводились один раз при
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
    fun `заведение правит название, адрес, фото и номер для выплат`() {
        val updated = merchants.updateProfile(
            merchantId = shopId,
            name = "Пекарня «Тандыр»",
            address = "Достык, 44",
            imageUrl = "https://example.invalid/new.jpg",
            // Номер набирают как придётся: восьмёркой, с пробелами, скобками.
            // В панели его копируют для перевода — приводим к одному виду.
            payoutPhone = "8 (701) 000 00 01",
            lat = 43.24,
            lng = 76.95,
        )

        assertEquals("Пекарня «Тандыр»", updated.name)
        assertEquals("Достык, 44", updated.address)
        assertEquals("https://example.invalid/new.jpg", updated.imageUrl)
        assertEquals("+77010000001", updated.payoutPhone)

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
            payoutPhone = "+77010000001",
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
                merchants.updateProfile(shopId, name = " ", address = "Абая, 1", imageUrl = "", payoutPhone = "")
            }.status,
        )
        assertEquals(
            400,
            assertFailsWith<ApiException> {
                merchants.updateProfile(shopId, name = "Пекарня", address = "—", imageUrl = "", payoutPhone = "")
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
                payoutPhone = "",
            )
        }
        assertEquals(400, e.status)
    }

    @Test
    fun `кривой номер Kaspi не сохраняется молча`() {
        val e = assertFailsWith<ApiException> {
            merchants.updateProfile(
                merchantId = shopId,
                name = "Пекарня",
                address = "Абая, 1",
                imageUrl = "",
                payoutPhone = "0000",
            )
        }
        assertEquals(400, e.status, "перевод по такому номеру ушёл бы не туда")
    }
}
