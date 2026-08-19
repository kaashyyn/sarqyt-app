package com.sarqyt.server

import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Payouts
import com.sarqyt.server.db.migratePayoutColumns
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Переезд выплат с номера Kaspi на счёт заведения.
 *
 * Миграция выполняется один раз на старте сервера и больше нигде: ошибка
 * в её SQL — это упавший при передеплое прод, а не красная сборка. Поэтому
 * она проверяется отдельно, на базе со старой формой колонок.
 */
class PayoutMigrationTest {

    private val url = "jdbc:h2:mem:payout-migration-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"

    @BeforeTest
    fun setUp() {
        Database.connect(url, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            // Возвращаем базе форму «до»: колонка с номером Kaspi и счёт
            // получателя длиной в телефон.
            exec("ALTER TABLE merchants ADD COLUMN payout_phone VARCHAR(20)")
            exec("ALTER TABLE payouts ALTER COLUMN destination SET DATA TYPE VARCHAR(20)")
            Merchants.insert {
                it[id] = "merchant-1"
                it[name] = "Пекарня"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = ""
                it[serviceFee] = 350
                it[createdAt] = Instant.now()
            }
        }
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    @Test
    fun `номер Kaspi убирается, счёт получателя вмещает IBAN`() {
        migratePayoutColumns()

        assertFalse("payout_phone" in columnsOf("merchants"), "номер телефона счётом не становится")
        assertEquals(34, lengthOf("payouts", "destination"), "IBAN в двадцать символов не помещался")

        // Сами заведения на месте: миграция снимает реквизиты, а не строки.
        assertEquals(1, transaction { Merchants.selectAll().count() })

        // Повторный запуск — это второй старт сервера. Он не должен падать.
        migratePayoutColumns()

        transaction {
            Payouts.insert {
                it[id] = "payout-1"
                it[merchantId] = "merchant-1"
                it[amount] = 1000
                it[orders] = 1
                it[commission] = 380
                it[destination] = "KZ86125KZT5004100100"
                it[destinationName] = "ИП Асанов"
                it[paidAt] = Instant.now()
            }
        }
        assertTrue(transaction { Payouts.selectAll().first() }[Payouts.destination].startsWith("KZ"))
    }

    private fun columnsOf(table: String): Set<String> = transaction {
        val found = mutableSetOf<String>()
        exec("SELECT lower(column_name) AS c FROM information_schema.columns WHERE lower(table_name) = '$table'") { rs ->
            while (rs.next()) found += rs.getString("c")
        }
        found
    }

    private fun lengthOf(table: String, column: String): Int = transaction {
        var length = 0
        exec(
            "SELECT character_maximum_length AS n FROM information_schema.columns " +
                "WHERE lower(table_name) = '$table' AND lower(column_name) = '$column'",
        ) { rs ->
            if (rs.next()) length = rs.getInt("n")
        }
        length
    }
}
