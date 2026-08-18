package com.sarqyt.server

import com.sarqyt.model.Category
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Users
import com.sarqyt.server.db.connectDatabase
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import java.time.Instant
import org.jetbrains.exposed.sql.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Переезд `payments.kaspi_payment_id` → `provider_payment_id`.
 *
 * Проверяется на живой схеме, а не на глаз: миграция запускается при каждом
 * старте сервера, и её падение — это не «колонка не переименовалась»,
 * а «прод не поднялся».
 */
class PaymentMigrationTest {

    private fun config(dbName: String) = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:$dbName;MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            else -> null
        }
    }

    private fun columnsOf(table: String): Set<String> = transaction {
        val found = mutableSetOf<String>()
        exec(
            "SELECT lower(column_name) AS c FROM information_schema.columns " +
                "WHERE lower(table_name) = '${table.lowercase()}'",
        ) { rs ->
            while (rs.next()) found += rs.getString("c")
        }
        found
    }

    @Test
    fun `на чистой базе миграция не мешает старту`() {
        val db = "fresh-${System.nanoTime()}"
        connectDatabase(config(db)).use {
            val columns = columnsOf("payments")
            assertTrue("provider_payment_id" in columns, "новая колонка должна появиться сразу")
            assertTrue("kaspi_payment_id" !in columns, "старой быть не должно")
            assertTrue("currency" in columns)
            assertTrue("idempotency_key" in columns)
            assertTrue("provider" in columns)
        }
    }

    @Test
    fun `старая колонка переименовывается вместе с данными`() {
        val db = "legacy-${System.nanoTime()}"
        val cfg = config(db)

        // Поднимаем базу в том виде, в каком она была до появления
        // второго провайдера: одна колонка с именем Kaspi и строка в ней.
        // Пользователь тот же, что у connectDatabase: H2 заводит владельца
        // при первом подключении, и заход под другим именем — это уже
        // ошибка авторизации, а не миграции.
        org.jetbrains.exposed.sql.Database.connect(
            cfg.databaseUrl,
            driver = "org.h2.Driver",
            user = cfg.databaseUser,
            password = cfg.databasePassword,
        )
        transaction {
            // Соседние таблицы — в актуальном виде: миграция трогает только
            // payments, а внешние ключи на users и listings Exposed навесит
            // при первом же старте, и они должны на что-то указывать.
            SchemaUtils.create(Merchants, Users, Listings)
            Users.insert {
                it[id] = "u-1"
                it[email] = "legacy@example.com"
                it[createdAt] = Instant.now()
            }
            Merchants.insert {
                it[id] = "m-1"
                it[name] = "Пекарня"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = "https://example.invalid/x.jpg"
                it[createdAt] = Instant.now()
            }
            val listing = Listings.insertAndGetId {
                it[merchantId] = "m-1"
                it[description] = "Бокс"
                it[price] = 1200
                it[oldPrice] = 4000
                it[bagsTotal] = 1
                it[bagsLeft] = 1
                it[pickupFrom] = Instant.now()
                it[pickupTo] = Instant.now().plusSeconds(3600)
                it[createdAt] = Instant.now()
            }.value

            // А сама payments — в том виде, в каком она была до появления
            // второго провайдера: одна колонка с именем Kaspi.
            exec(
                """
                CREATE TABLE payments (
                    id VARCHAR(36) PRIMARY KEY,
                    user_id VARCHAR(36) NOT NULL,
                    listing_id BIGINT NOT NULL,
                    amount INT NOT NULL,
                    status VARCHAR(16) NOT NULL,
                    kaspi_payment_id VARCHAR(100),
                    order_id VARCHAR(24),
                    created_at TIMESTAMP NOT NULL,
                    confirmed_at TIMESTAMP
                )
                """.trimIndent(),
            )
            exec(
                "INSERT INTO payments (id, user_id, listing_id, amount, status, kaspi_payment_id, created_at) " +
                    "VALUES ('p-1', 'u-1', $listing, 1550, 'SUCCESS', 'kaspi-777', CURRENT_TIMESTAMP)",
            )
        }

        connectDatabase(cfg).use {
            val columns = columnsOf("payments")
            assertTrue("provider_payment_id" in columns, "колонка должна переехать")
            assertTrue("kaspi_payment_id" !in columns, "старого имени остаться не должно")

            // Главное: платёж не потерял связь с провайдером.
            val kept = transaction {
                var value: String? = null
                exec("SELECT provider_payment_id FROM payments WHERE id = 'p-1'") { rs ->
                    if (rs.next()) value = rs.getString(1)
                }
                value
            }
            assertEquals("kaspi-777", kept, "номер платежа провайдера обязан пережить переименование")
        }
    }
}
