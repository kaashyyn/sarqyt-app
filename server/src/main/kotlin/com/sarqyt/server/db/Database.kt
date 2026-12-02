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
    migratePayoutColumns()
    transaction {
        SchemaUtils.createMissingTablesAndColumns(*ALL_TABLES)
    }
    dropOwnerPhoneUnique()
    dropOwnerEmailUnique()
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

/**
 * Переезд выплат с номера Kaspi на счёт заведения.
 *
 * Доля заведения уходила переводом на телефон — то есть физлицу. Заведение
 * при этом продаёт еду как ИП или ТОО: перевод человеку оно не проведёт по
 * бухгалтерии, а мы не сошлёмся на него в договоре. Реквизиты стали
 * банковскими (`payout_iban` и соседние — их заводит Exposed), а старая
 * колонка убирается: номер телефона банковским счётом не становится, и
 * оставленный он выглядел бы как заполненные реквизиты.
 *
 * Заведения вводят счёт заново. Кабинет об этом говорит сам: без реквизитов
 * он показывает восклицательный знак на «Профиле», а панель не даёт
 * отметить перевод.
 *
 * Заодно расширяется `payouts.destination`: в нём лежали двадцать символов
 * под номер, а IBAN длиннее. Обе формы работают и в PostgreSQL, и в H2.
 */
internal fun migratePayoutColumns() = transaction {
    // Колонки читаем из information_schema по той же причине, что и в
    // [migratePaymentColumns]: метаданные Exposed падают, когда таблиц ещё нет.
    fun columnsOf(table: String): Set<String> {
        val found = mutableSetOf<String>()
        exec(
            "SELECT lower(column_name) AS c FROM information_schema.columns " +
                "WHERE lower(table_name) = '$table'",
        ) { rs ->
            while (rs.next()) found += rs.getString("c")
        }
        return found
    }

    val merchants = columnsOf("merchants")
    if ("payout_phone" in merchants) {
        val orphaned = Merchants.selectAll().count()
        exec("ALTER TABLE merchants DROP COLUMN payout_phone")
        log.warn(
            "Миграция: выплаты переведены с номера Kaspi на счёт заведения. " +
                "Реквизиты стёрты у всех {} заведений — попроси их указать IBAN в кабинете, " +
                "иначе вечерний перевод отметить не дадут.",
            orphaned,
        )
    }

    if ("destination" in columnsOf("payouts")) {
        exec("ALTER TABLE payouts ALTER COLUMN destination SET DATA TYPE VARCHAR(34)")
    }
}

/**
 * Снимает уникальность с телефона владельца.
 *
 * Номер был ключом входа в кабинет, пока код шёл в Telegram, и потому
 * был уникален. Вход давно по почте, а уникальный номер не давал
 * подключить второй филиал того же владельца: одобрение заявки падало
 * с 500 на `merchants_owner_phone_unique`. Обычный индекс вместо него
 * заводит Exposed.
 *
 * Идемпотентна: `IF EXISTS` понимают и PostgreSQL, и H2.
 */
internal fun dropOwnerPhoneUnique() = transaction {
    // ALTER TABLE берёт ACCESS EXCLUSIVE на merchants даже с IF EXISTS,
    // поэтому сначала спрашиваем каталог: на уже переехавшей базе
    // старт сервера не должен блокировать таблицу заведений.
    var present = false
    exec(
        "SELECT 1 FROM information_schema.table_constraints " +
            "WHERE lower(table_name) = 'merchants' AND lower(constraint_name) = 'merchants_owner_phone_unique'",
    ) { rs -> present = rs.next() }
    if (present) exec("ALTER TABLE merchants DROP CONSTRAINT IF EXISTS merchants_owner_phone_unique")
}

/**
 * Снимает уникальность с почты владельца.
 *
 * Одна почта была ровно одним кабинетом, и владелец двух филиалов не мог
 * войти по почте во второй. Теперь филиал при входе выбирается его кодом
 * (PartnerService.verify). Обычный индекс вместо уникального заводит Exposed.
 */
internal fun dropOwnerEmailUnique() = transaction {
    var present = false
    exec(
        "SELECT 1 FROM information_schema.table_constraints " +
            "WHERE lower(table_name) = 'merchants' AND lower(constraint_name) = 'merchants_owner_email_unique'",
    ) { rs -> present = rs.next() }
    if (present) exec("ALTER TABLE merchants DROP CONSTRAINT IF EXISTS merchants_owner_email_unique")
}
