package com.sarqyt.server.service

import com.sarqyt.api.AdminAlert
import com.sarqyt.api.AdminMerchantDto
import com.sarqyt.api.AdminOrderDto
import com.sarqyt.api.AdminOrdersResponse
import com.sarqyt.api.AdminOverview
import com.sarqyt.api.BusinessStats
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.MerchantCodeResponse
import com.sarqyt.api.PaymentStatus
import com.sarqyt.api.SecuritySnapshot
import com.sarqyt.api.SecurityKind
import com.sarqyt.api.ServerHealth
import com.sarqyt.api.TrafficStats
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.db.KZ_ZONE
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.Payments
import com.sarqyt.server.db.Users
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.security.hmacSha256
import com.sarqyt.server.security.randomToken
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.andWhere
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import java.lang.management.ManagementFactory
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm").withZone(KZ_ZONE)
private val ISO: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT

/**
 * Админ-панель: сводка по серверу, безопасности и заказам плюс несколько
 * действий, которых нет ни в приложении, ни в кабинете заведения.
 *
 * Агрегаты по заведениям считаются в Kotlin по выгруженным строкам, а не
 * группировкой в SQL. На нынешнем масштабе (сотни заказов, десятки
 * заведений) это дешевле одного запроса с тремя JOIN и читается вдвое
 * лучше; когда заказов станут десятки тысяч, здесь появится GROUP BY.
 */
class AdminService(
    private val config: Config,
    private val monitor: Monitoring,
    private val orders: OrderService,
) {

    // ── Обзор ────────────────────────────────────────────────

    fun overview(): AdminOverview {
        val server = health()
        val traffic = monitor.metrics.traffic()
        val business = business()

        return AdminOverview(
            server = server,
            traffic = traffic,
            business = business,
            minutes = monitor.metrics.timeline(),
            alerts = alerts(server, traffic, business),
        )
    }

    private fun health(): ServerHealth {
        val runtime = Runtime.getRuntime()
        val startedAt = monitor.metrics.startedAt

        // Замер задержки базы — это и проверка живости: если запрос
        // не прошёл, панель покажет красное раньше, чем это заметят люди.
        var dbOk = true
        val dbStart = System.nanoTime()
        runCatching { transaction { exec("SELECT 1") } }.onFailure { dbOk = false }
        val dbLatency = ((System.nanoTime() - dbStart) / 1_000_000).toInt()

        return ServerHealth(
            startedAt = ISO.format(startedAt),
            uptimeSeconds = Instant.now().epochSecond - startedAt.epochSecond,
            heapUsedMb = ((runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024).toInt(),
            heapMaxMb = (runtime.maxMemory() / 1024 / 1024).toInt(),
            cpuLoadPct = processCpuPct(),
            dbOk = dbOk,
            dbLatencyMs = dbLatency,
            paymentsSimulated = config.paymentsSimulated,
            smsSimulated = config.smsSimulated,
            production = config.isProduction,
        )
    }

    private fun business(): BusinessStats = transaction {
        val dayStart = LocalDate.now(KZ_ZONE).atStartOfDay(KZ_ZONE).toInstant()
        val now = Instant.now()

        val todayOrders = Orders.selectAll().where { Orders.createdAt greater dayStart }.toList()
        val liveListings = Listings.selectAll()
            .where { (Listings.active eq true) and (Listings.pickupTo greater now) }
            .toList()

        BusinessStats(
            ordersToday = todayOrders.size,
            revenueToday = todayOrders.sumOf { it[Orders.pricePaid] },
            ordersActive = Orders.selectAll()
                .where { Orders.status eq OrderStatus.ACTIVE }.count().toInt(),
            ordersTotal = Orders.selectAll().count().toInt(),
            listingsActive = liveListings.size,
            bagsLeft = liveListings.sumOf { it[Listings.bagsLeft] },
            merchantsActive = Merchants.selectAll().where { Merchants.active eq true }.count().toInt(),
            merchantsTotal = Merchants.selectAll().count().toInt(),
            usersTotal = Users.selectAll().where { Users.deletedAt.isNull() }.count().toInt(),
            usersToday = Users.selectAll().where { Users.createdAt greater dayStart }.count().toInt(),
            // Платёж висит в PENDING дольше получаса: бокс зарезервирован,
            // денег нет, и на витрину он не вернулся. Это всегда чья-то
            // потерянная продажа, поэтому вынесено на первый экран.
            paymentsStuck = Payments.selectAll()
                .where {
                    (Payments.status eq PaymentStatus.PENDING) and
                        (Payments.createdAt less now.minusSeconds(1800))
                }
                .count().toInt(),
        )
    }

    /**
     * То, ради чего панель открывают в шесть утра. Порядок — по тяжести:
     * первое, что видно на телефоне, должно быть самым важным.
     */
    private fun alerts(
        server: ServerHealth,
        traffic: TrafficStats,
        business: BusinessStats,
    ): List<AdminAlert> {
        val alerts = mutableListOf<AdminAlert>()

        if (!server.dbOk) {
            alerts += AdminAlert("crit", "База не отвечает", "Запрос к Postgres не прошёл. Витрина и заказы сейчас не работают.")
        }
        if (traffic.errors5xxHour > 0) {
            alerts += AdminAlert(
                "crit",
                "Ошибки сервера: ${traffic.errors5xxHour} за час",
                "Каждая пятисотка — чей-то не оформленный заказ. Смотри логи контейнера api.",
            )
        }
        val adminFails = monitor.security.countSince(SecurityKind.ADMIN_LOGIN, 3600)
        if (adminFails >= 5) {
            alerts += AdminAlert(
                "crit",
                "Подбор пароля админки: $adminFails попыток за час",
                "Проверь вкладку «Безопасность» и забань адрес.",
            )
        }
        if (traffic.rejected429Hour >= 50) {
            alerts += AdminAlert(
                "warn",
                "Лимитер отбил ${traffic.rejected429Hour} запросов за час",
                "Похоже на перебор кодов. Виновника видно во вкладке «Безопасность».",
            )
        }
        if (business.paymentsStuck > 0) {
            alerts += AdminAlert(
                "warn",
                "Зависших платежей: ${business.paymentsStuck}",
                "Боксы зарезервированы, оплата не подтвердилась. Проверь вебхук Kaspi.",
            )
        }
        if (server.heapMaxMb > 0 && server.heapUsedMb * 100 / server.heapMaxMb >= 90) {
            alerts += AdminAlert(
                "warn",
                "Память на пределе: ${server.heapUsedMb} из ${server.heapMaxMb} МБ",
                "JVM близка к лимиту heap. Ещё немного — и посыплются 500-е.",
            )
        }
        if (server.dbLatencyMs >= 500) {
            alerts += AdminAlert("warn", "База отвечает медленно: ${server.dbLatencyMs} мс", "Обычно это единицы миллисекунд.")
        }
        if (!server.production) {
            alerts += AdminAlert(
                "info",
                "Демонстрационный режим",
                "SMS и оплата симулируются: деньги не списываются, код входа пишется в лог сервера.",
            )
        }
        return alerts
    }

    private fun processCpuPct(): Int = runCatching {
        val bean = ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean
        val load = bean.processCpuLoad
        // Первый вызов после старта JVM возвращает отрицательное значение.
        if (load < 0) -1 else (load * 100).toInt()
    }.getOrDefault(-1)

    // ── Безопасность ─────────────────────────────────────────

    fun security(): SecuritySnapshot = SecuritySnapshot(
        events = monitor.security.recent(),
        offenders = monitor.security.offenders { monitor.blocklist.isBanned(it) },
        bans = monitor.blocklist.list(),
    )

    // ── Заказы ───────────────────────────────────────────────

    fun orders(status: OrderStatus?, query: String?, limit: Int): AdminOrdersResponse = transaction {
        val q = query?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

        val rows = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .join(Users, JoinType.INNER, Orders.userId, Users.id)
            .selectAll()
            .apply { if (status != null) andWhere { Orders.status eq status } }
            .orderBy(Orders.createdAt to SortOrder.DESC)
            .toList()

        // Поиск идёт по уже выбранным строкам: он должен покрывать и номер
        // заказа, и код выдачи, и название заведения, и телефон — в SQL это
        // четыре OR с LIKE по трём таблицам ради выборки, которая всё равно
        // помещается в память.
        val filtered = if (q == null) rows else rows.filter { row ->
            row[Orders.id].lowercase().contains(q) ||
                row[Orders.pickupCode].contains(q) ||
                row[Merchants.name].lowercase().contains(q) ||
                row[Users.phone].contains(q) ||
                row[Users.firstName].lowercase().contains(q)
        }

        val payments = Payments.selectAll()
            .where { Payments.orderId.isNotNull() }
            .associateBy({ it[Payments.orderId]!! }, { it })

        AdminOrdersResponse(
            orders = filtered.take(limit).map { it.toAdminOrder(payments[it[Orders.id]]) },
            total = filtered.size,
        )
    }

    /**
     * Отмена заказа админом.
     *
     * Отличается от пользовательской [OrderService.cancel] только тем, что
     * не проверяет владельца: покупатель звонит в поддержку, а не отменяет
     * сам, когда заведение внезапно закрылось.
     */
    fun cancelOrder(orderId: String): Order {
        val userId = transaction {
            Orders.selectAll().where { Orders.id eq orderId }.limit(1)
                .map { it[Orders.userId] }
                .firstOrNull()
        } ?: throw ApiException(404, ErrorCode.ORDER_NOT_FOUND, "Заказ не найден")

        return orders.cancel(userId, orderId)
    }

    // ── Заведения ────────────────────────────────────────────

    fun merchants(): List<AdminMerchantDto> = transaction {
        val now = Instant.now()

        val listingsByMerchant = Listings.selectAll()
            .where { (Listings.active eq true) and (Listings.pickupTo greater now) }
            .groupBy { it[Listings.merchantId] }

        val ordersByMerchant = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .selectAll()
            .groupBy { it[Listings.merchantId] }

        Merchants.selectAll()
            .orderBy(Merchants.name to SortOrder.ASC)
            .map { row ->
                val id = row[Merchants.id]
                val live = listingsByMerchant[id].orEmpty()
                val placed = ordersByMerchant[id].orEmpty()

                AdminMerchantDto(
                    id = id,
                    name = row[Merchants.name],
                    city = row[Merchants.city],
                    address = row[Merchants.address],
                    category = row[Merchants.category],
                    active = row[Merchants.active],
                    commissionPct = row[Merchants.commissionPct],
                    listingsActive = live.size,
                    bagsLeft = live.sumOf { it[Listings.bagsLeft] },
                    ordersTotal = placed.size,
                    revenue = placed
                        .filter { it[Orders.status].countsTowardsSavings }
                        .sumOf { it[Orders.pricePaid] },
                    lastOrderAt = placed.maxOfOrNull { it[Orders.createdAt] }?.let(ISO::format),
                )
            }
    }

    /**
     * Выключение заведения. Токены кабинета отзываются тем же движением:
     * без этого выключенный партнёр продолжал бы публиковать боксы до
     * истечения своего токена.
     */
    fun setMerchantActive(merchantId: String, active: Boolean) = transaction {
        val updated = Merchants.update({ Merchants.id eq merchantId }) {
            it[Merchants.active] = active
            if (!active) it[sessionsRevokedAt] = Instant.now()
        }
        if (updated == 0) throw ApiException(404, ErrorCode.VALIDATION, "Заведение не найдено")
        Unit
    }

    /**
     * Перевыпуск кода входа в кабинет. Возвращается один раз — в базе
     * лежит только HMAC, и второй раз показать его будет неоткуда.
     */
    fun reissueMerchantCode(merchantId: String): MerchantCodeResponse = transaction {
        val prefix = Merchants.selectAll().where { Merchants.id eq merchantId }.limit(1)
            .map { it[Merchants.city].take(3).uppercase() }
            .firstOrNull()
            ?: throw ApiException(404, ErrorCode.VALIDATION, "Заведение не найдено")

        val code = "$prefix-${randomToken(6)}"
        Merchants.update({ Merchants.id eq merchantId }) {
            it[loginCodeHash] = hmacSha256(config.jwtSecret, code)
            it[loginCode] = null
            // Старый код мог утечь — вместе с ним гасим и живые сессии.
            it[sessionsRevokedAt] = Instant.now()
        }
        MerchantCodeResponse(code)
    }

    /** Снятие бокса с витрины. Оплаченные заказы по нему остаются в силе. */
    fun withdrawListing(listingId: Long) = transaction {
        val updated = Listings.update({ Listings.id eq listingId }) { it[active] = false }
        if (updated == 0) throw ApiException(404, ErrorCode.LISTING_NOT_FOUND, "Бокс не найден")
        Unit
    }
}

private fun ResultRow.toAdminOrder(payment: ResultRow?): AdminOrderDto {
    val name = listOf(this[Users.firstName], this[Users.lastName])
        .filter { it.isNotBlank() }
        .joinToString(" ")

    return AdminOrderDto(
        id = this[Orders.id],
        status = this[Orders.status],
        createdAt = ISO.format(this[Orders.createdAt]),
        closedAt = this[Orders.closedAt]?.let(ISO::format),
        customer = if (name.isNotBlank()) "$name · ${maskPhone(this[Users.phone])}" else maskPhone(this[Users.phone]),
        userId = this[Users.id],
        merchant = this[Merchants.name],
        merchantId = this[Merchants.id],
        city = this[Merchants.city],
        listingId = this[Orders.listingId].toInt(),
        window = "${HHMM.format(this[Listings.pickupFrom])}–${HHMM.format(this[Listings.pickupTo])}",
        pricePaid = this[Orders.pricePaid],
        savedMoney = this[Orders.savedMoney],
        pickupCode = this[Orders.pickupCode],
        paymentStatus = payment?.get(Payments.status),
        kaspiPaymentId = payment?.get(Payments.kaspiPaymentId),
    )
}

/**
 * Телефон в панели показывается неполным.
 *
 * Панель открывают с телефона в зале и на ноутбуке в коворкинге, а список
 * заказов — это список номеров живых людей. Для поиска хватает и маски:
 * поиск идёт по полному номеру на сервере, наружу уходит уже скрытый.
 */
private fun maskPhone(phone: String): String =
    if (phone.length < 8) "***" else phone.take(6) + "***" + phone.takeLast(2)
