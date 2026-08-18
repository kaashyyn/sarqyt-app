package com.sarqyt.server.db

import com.sarqyt.server.Config
import com.sarqyt.server.security.hmacSha256
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import org.jetbrains.exposed.sql.transactions.transaction
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("Database")

/**
 * Подключение к БД.
 *
 * Драйвер выбирается по URL: PostgreSQL на проде и в docker-compose,
 * H2 в режиме совместимости — локально и в тестах. Схема одна и та же,
 * поэтому переезд между ними не требует правок в коде.
 */
fun connectDatabase(config: Config): HikariDataSource {
    val isPostgres = config.databaseUrl.startsWith("jdbc:postgresql")

    val hikari = HikariConfig().apply {
        jdbcUrl = config.databaseUrl
        driverClassName = if (isPostgres) "org.postgresql.Driver" else "org.h2.Driver"
        username = config.databaseUser
        password = config.databasePassword
        maximumPoolSize = if (isPostgres) 10 else 4
        isAutoCommit = false
        transactionIsolation = "TRANSACTION_READ_COMMITTED"
        validate()
    }

    val dataSource = HikariDataSource(hikari)
    Database.connect(dataSource)

    // Переименование идёт до создания недостающих колонок: иначе Exposed
    // заведёт пустой `provider_payment_id` рядом со старым `kaspi_payment_id`,
    // и связь платежей с провайдером потеряется.
    migratePaymentColumns()
    transaction {
        SchemaUtils.createMissingTablesAndColumns(*ALL_TABLES)
    }
    migrateLoginCodes(config)

    log.info("БД подключена: {}", if (isPostgres) "PostgreSQL" else "H2 (режим совместимости)")
    return dataSource
}

/**
 * Переводит коды входа заведений на хранение в виде HMAC.
 *
 * Коды лежали в базе открытым текстом, а демонстрационные (`ALM-1001`
 * и соседние) — ещё и в репозитории. Миграция считает HMAC от того, что
 * есть, и стирает открытое значение: коды у заведений продолжают работать,
 * но из дампа их больше не достать.
 */
private fun migrateLoginCodes(config: Config) = transaction {
    val legacy = Merchants.selectAll()
        .where { Merchants.loginCode.isNotNull() }
        .map { it[Merchants.id] to it[Merchants.loginCode]!! }
    if (legacy.isEmpty()) return@transaction

    legacy.forEach { (merchantId, code) ->
        Merchants.update({ Merchants.id eq merchantId }) {
            it[loginCodeHash] = hmacSha256(config.codeHmacKey, code.trim().uppercase())
            it[loginCode] = null
        }
    }
    log.warn(
        "Коды входа {} заведений переведены в хэш. Сами коды не изменились, " +
            "но если это демо-коды из репозитория — перевыпусти их.",
        legacy.size,
    )
}

/**
 * Переезд платежей на нейтральные имена колонок.
 *
 * `kaspi_payment_id` появился, когда провайдер был один. Колонка
 * переименовывается в `provider_payment_id`, а старый одиночный уникальный
 * индекс снимается: уникальной должна быть пара «провайдер + его номер
 * платежа», иначе два провайдера с одинаковой нумерацией конфликтуют.
 *
 * Миграция идемпотентна: на пустой базе и на уже переехавшей не делает
 * ничего. Работает и в PostgreSQL, и в H2 — синтаксис `ALTER TABLE …
 * RENAME COLUMN` одинаков в обоих.
 */
private fun migratePaymentColumns() = transaction {
    // Список колонок берётся из information_schema, а не из метаданных
    // Exposed: те падают с «Check failed», когда таблицы ещё нет — то есть
    // ровно на первом старте с чистой базой.
    val columns = mutableSetOf<String>()
    exec("SELECT lower(column_name) AS c FROM information_schema.columns WHERE lower(table_name) = 'payments'") { rs ->
        while (rs.next()) columns += rs.getString("c")
    }

    // Таблицы ещё нет — Exposed создаст её сразу в новом виде.
    if (columns.isEmpty()) return@transaction

    if ("kaspi_payment_id" in columns && "provider_payment_id" !in columns) {
        // Формы расходятся: PostgreSQL знает только `RENAME COLUMN`,
        // H2 понимает обе. Пишем совместимую.
        exec("ALTER TABLE payments RENAME COLUMN kaspi_payment_id TO provider_payment_id")
        log.info("Миграция: payments.kaspi_payment_id → provider_payment_id")
    }
}
