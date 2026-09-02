package com.sarqyt.server.service

import com.sarqyt.api.AdminAlert
import com.sarqyt.api.AdminApplicationDto
import com.sarqyt.api.AdminMerchantDto
import com.sarqyt.api.AdminOrderDto
import com.sarqyt.api.AdminOrdersResponse
import com.sarqyt.api.AdminOverview
import com.sarqyt.api.AdminUserDto
import com.sarqyt.api.AdminUsersResponse
import com.sarqyt.api.ONLINE_WINDOW_MINUTES
import com.sarqyt.api.AlertCode
import com.sarqyt.api.ApplicationStatus
import com.sarqyt.api.ApproveApplicationRequest
import com.sarqyt.api.ApproveApplicationResponse
import com.sarqyt.api.BusinessStats
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.AdminPayoutsResponse
import com.sarqyt.api.MerchantCodeResponse
import com.sarqyt.api.MerchantPayoutDto
import com.sarqyt.api.ContractDto
import com.sarqyt.api.PayoutAccountDto
import com.sarqyt.api.PayoutDto
import com.sarqyt.api.PaymentProvider
import com.sarqyt.api.PaymentStatus
import com.sarqyt.api.PendingPaymentDto
import com.sarqyt.api.SecuritySnapshot
import com.sarqyt.api.SecurityKind
import com.sarqyt.api.ServerHealth
import com.sarqyt.api.TrafficStats
import com.sarqyt.model.Category
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.db.KZ_ZONE
import com.sarqyt.server.db.Contracts
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.PartnerApplications
import com.sarqyt.server.db.Payments
import com.sarqyt.server.db.Payouts
import com.sarqyt.server.db.Users
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.security.hmacSha256
import com.sarqyt.server.security.randomToken
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.SqlExpressionBuilder.like
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.andWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.lowerCase
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import java.lang.management.ManagementFactory
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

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
            smsSimulated = config.codeDeliverySimulated,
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
            usersOnline = Users.selectAll()
                .where { Users.lastSeenAt greater now.minusSeconds(ONLINE_WINDOW_MINUTES * 60L) }
                .count().toInt(),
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
            alerts += AdminAlert(
                "crit",
                "База не отвечает",
                "Запрос к Postgres не прошёл. Витрина и заказы сейчас не работают.",
                AlertCode.DB_DOWN,
            )
        }
        if (traffic.errors5xxHour > 0) {
            alerts += AdminAlert(
                "crit",
                "Ошибки сервера: ${traffic.errors5xxHour} за час",
                "Каждая пятисотка — чей-то не оформленный заказ. Смотри логи контейнера api.",
                AlertCode.SERVER_ERRORS,
                traffic.errors5xxHour,
            )
        }
        val adminFails = monitor.security.countSince(SecurityKind.ADMIN_LOGIN, 3600)
        if (adminFails >= 5) {
            alerts += AdminAlert(
                "crit",
                "Подбор пароля админки: $adminFails попыток за час",
                "Проверь вкладку «Безопасность» и забань адрес.",
                AlertCode.ADMIN_BRUTEFORCE,
                adminFails,
            )
        }
        if (traffic.rejected429Hour >= 50) {
            alerts += AdminAlert(
                "warn",
                "Лимитер отбил ${traffic.rejected429Hour} запросов за час",
                "Похоже на перебор кодов. Виновника видно во вкладке «Безопасность».",
                AlertCode.RATE_LIMITED,
                traffic.rejected429Hour,
            )
        }
        if (business.paymentsStuck > 0) {
            alerts += AdminAlert(
                "warn",
                "Зависших платежей: ${business.paymentsStuck}",
                "Боксы зарезервированы, оплата не подтвердилась. Проверь вебхук Kaspi.",
                AlertCode.PAYMENTS_STUCK,
                business.paymentsStuck,
            )
        }
        if (server.heapMaxMb > 0 && server.heapUsedMb * 100 / server.heapMaxMb >= 90) {
            alerts += AdminAlert(
                "warn",
                "Память на пределе: ${server.heapUsedMb} из ${server.heapMaxMb} МБ",
                "JVM близка к лимиту heap. Ещё немного — и посыплются 500-е.",
                AlertCode.HEAP_HIGH,
                server.heapUsedMb,
                server.heapMaxMb,
            )
        }
        if (server.dbLatencyMs >= 500) {
            alerts += AdminAlert(
                "warn",
                "База отвечает медленно: ${server.dbLatencyMs} мс",
                "Обычно это единицы миллисекунд.",
                AlertCode.DB_SLOW,
                server.dbLatencyMs,
            )
        }
        if (!server.production) {
            alerts += AdminAlert(
                "info",
                "Демонстрационный режим",
                "SMS и оплата симулируются: деньги не списываются, код входа пишется в лог сервера.",
                AlertCode.DEMO_MODE,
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
        val q = query?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let(::escapeLike)

        // Фильтр и предел — в SQL. Раньше сюда выгружалась вся таблица
        // заказов с тремя JOIN и все платежи разом, а `take(limit)`
        // применялся уже в Kotlin: один открытый экран админки на
        // десятках тысяч заказов упирался в -Xmx1024m и ронял процесс
        // вместе с витриной.
        val base = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .join(Users, JoinType.INNER, Orders.userId, Users.id)
            .selectAll()
            .apply { if (status != null) andWhere { Orders.status eq status } }
            .apply {
                if (q != null) andWhere {
                    (Orders.id.lowerCase() like "%$q%") or
                        (Orders.pickupCode like "%$q%") or
                        (Merchants.name.lowerCase() like "%$q%") or
                        (Users.phone like "%$q%") or
                        (Users.firstName.lowerCase() like "%$q%")
                }
            }

        val total = base.count().toInt()
        val rows = base.orderBy(Orders.createdAt to SortOrder.DESC).limit(limit).toList()

        // Платежи только для показанных заказов, а не для всех существующих.
        val ids = rows.map { it[Orders.id] }
        val payments = if (ids.isEmpty()) {
            emptyMap()
        } else {
            Payments.selectAll()
                .where { Payments.orderId inList ids }
                .associateBy({ it[Payments.orderId]!! }, { it })
        }

        AdminOrdersResponse(
            orders = rows.map { it.toAdminOrder(payments[it[Orders.id]]) },
            total = total,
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

    /**
     * Покупатели: кто зарегистрирован, кто заказывает и кто сейчас в
     * приложении.
     *
     * Фильтр и предел — в SQL, по тем же причинам, что и в [orders]:
     * выгружать всю таблицу пользователей в память ради одного экрана
     * нельзя. Заказы считаются одним запросом по показанным строкам,
     * а не по каждой отдельно.
     *
     * Удалённые аккаунты из списка не выкидываются: строка остаётся ради
     * обезличенных заказов, и поддержке важно отличать «такого не было»
     * от «был и удалился».
     */
    fun users(query: String?, limit: Int): AdminUsersResponse = transaction {
        val q = query?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let(::escapeLike)
        val onlineSince = Instant.now().minusSeconds(ONLINE_WINDOW_MINUTES * 60L)

        val base = Users.selectAll().apply {
            if (q != null) andWhere {
                (Users.email.lowerCase() like "%$q%") or
                    (Users.phone like "%$q%") or
                    (Users.firstName.lowerCase() like "%$q%") or
                    (Users.lastName.lowerCase() like "%$q%") or
                    (Users.id.lowerCase() like "%$q%")
            }
        }

        val total = base.count().toInt()
        // Онлайн считается по всей выборке, а не по показанной странице:
        // иначе число менялось бы от лимита списка.
        val online = base.copy().andWhere { Users.lastSeenAt greater onlineSince }.count().toInt()

        // Свежие сверху: тот, кто только что заходил, нужен поддержке
        // чаще, чем зарегистрировавшийся год назад.
        val rows = base
            .orderBy(Users.lastSeenAt to SortOrder.DESC_NULLS_LAST, Users.createdAt to SortOrder.DESC)
            .limit(limit)
            .toList()

        val ids = rows.map { it[Users.id] }
        val ordersByUser = if (ids.isEmpty()) {
            emptyMap()
        } else {
            Orders.selectAll().where { Orders.userId inList ids }.groupBy { it[Orders.userId] }
        }

        AdminUsersResponse(
            users = rows.map { row ->
                val placed = ordersByUser[row[Users.id]].orEmpty()
                val lastSeen = row[Users.lastSeenAt]
                AdminUserDto(
                    id = row[Users.id],
                    email = row[Users.email]?.let(::maskEmail).orEmpty(),
                    phone = row[Users.phone]?.let(::maskPhone).orEmpty(),
                    name = listOf(row[Users.firstName], row[Users.lastName])
                        .filter { it.isNotBlank() }
                        .joinToString(" "),
                    city = row[Users.city].orEmpty(),
                    createdAt = ISO.format(row[Users.createdAt]),
                    lastSeenAt = lastSeen?.let(ISO::format),
                    online = lastSeen != null && lastSeen.isAfter(onlineSince),
                    ordersTotal = placed.size,
                    ordersPicked = placed.count { it[Orders.status] == OrderStatus.PICKED_UP },
                    spent = placed
                        .filter { it[Orders.status].countsTowardsSavings }
                        .sumOf { it[Orders.pricePaid] },
                    deleted = row[Users.deletedAt] != null,
                )
            },
            total = total,
            online = online,
        )
    }

    fun merchants(): List<AdminMerchantDto> = transaction {
        val now = Instant.now()

        val listingsByMerchant = Listings.selectAll()
            .where { (Listings.active eq true) and (Listings.pickupTo greater now) }
            .groupBy { it[Listings.merchantId] }

        val ordersByMerchant = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .selectAll()
            .groupBy { it[Listings.merchantId] }

        // Договор — по одному свежему на заведение: старые редакции остаются
        // в базе, но в списке нужен тот, по которому сейчас работают.
        val contractByMerchant = Contracts.selectAll()
            .groupBy { it[Contracts.merchantId] }
            .mapValues { (_, rows) -> rows.maxBy { it[Contracts.createdAt] } }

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
                    ownerPhone = row[Merchants.ownerPhone].orEmpty(),
                    ownerEmail = row[Merchants.ownerEmail].orEmpty(),
                    payoutAccount = row.toPayoutAccount(),
                    serviceFee = row[Merchants.serviceFee],
                    listingsActive = live.size,
                    bagsLeft = live.sumOf { it[Listings.bagsLeft] },
                    ordersTotal = placed.size,
                    revenue = placed
                        .filter { it[Orders.status].countsTowardsSavings }
                        .sumOf { it[Orders.pricePaid] },
                    lastOrderAt = placed.maxOfOrNull { it[Orders.createdAt] }?.let(ISO::format),
                    contract = contractByMerchant[id]?.toContractDto(),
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
     * Привязка телефона владельца — им он входит в кабинет кодом из
     * Telegram, не называя код заведения.
     *
     * Смена номера гасит живые сессии: сменили владельца — старый
     * не должен доработать сутки на своём токене.
     */
    fun setMerchantOwnerPhone(merchantId: String, rawPhone: String): String = transaction {
        val phone = rawPhone.trim().takeIf(String::isNotEmpty)?.let(::normalizeKzPhone)

        if (phone != null) {
            val busy = Merchants.selectAll()
                .where { (Merchants.ownerPhone eq phone) and (Merchants.id neq merchantId) }
                .limit(1)
                .any()
            if (busy) {
                throw ApiException(400, ErrorCode.VALIDATION, "Этот номер уже привязан к другому заведению")
            }
        }

        val updated = Merchants.update({ Merchants.id eq merchantId }) {
            it[ownerPhone] = phone
            it[sessionsRevokedAt] = Instant.now()
        }
        if (updated == 0) throw ApiException(404, ErrorCode.VALIDATION, "Заведение не найдено")
        phone.orEmpty()
    }

    // ── Переводы заведениям ──────────────────────────────────

    /**
     * Кому и сколько мы должны прямо сейчас.
     *
     * Считается по закрытым заказам без отметки о переводе: выданный бокс
     * и неявка одинаково означают, что еда ушла со склада заведения и его
     * доля заработана. Отменённый заказ сюда не попадает — деньги за него
     * вернулись покупателю.
     *
     * Порядок — по убыванию долга: вечером переводов десяток, и начинать
     * разумно с того, где сумма больше, а не с того, чьё название ближе
     * к началу алфавита.
     */
    fun payoutQueue(): AdminPayoutsResponse = transaction {
        val unpaid = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .selectAll()
            .where {
                (Orders.status inList PAYABLE_STATUSES) and Orders.payoutId.isNull()
            }
            .groupBy { it[Listings.merchantId] }

        val lastPaid = Payouts.selectAll()
            .groupBy { it[Payouts.merchantId] }
            .mapValues { (_, rows) -> rows.maxOf { it[Payouts.paidAt] } }

        val merchants = Merchants.selectAll()
            .map { row -> row to unpaid[row[Merchants.id]].orEmpty() }
            // Заведения без долга в очереди не нужны: список вечернего
            // перевода — это список работы, а не справочник партнёров.
            .filter { (_, orders) -> orders.isNotEmpty() }
            .map { (row, orders) ->
                val id = row[Merchants.id]
                MerchantPayoutDto(
                    merchantId = id,
                    name = row[Merchants.name],
                    city = row[Merchants.city],
                    payoutAccount = row.toPayoutAccount(),
                    pending = orders.sumOf { it[Orders.pricePaid] - it[Orders.serviceFee] },
                    orders = orders.size,
                    commission = orders.sumOf { it[Orders.serviceFee] },
                    // Дата самого раннего долга — это и есть «сколько дней
                    // мы держим чужие деньги». Ради неё строка и сортируется
                    // глазами, когда сумм много.
                    since = orders.mapNotNull { it[Orders.closedAt] }.minOrNull()?.let(ISO::format),
                    lastPaidAt = lastPaid[id]?.let(ISO::format),
                )
            }
            .sortedByDescending { it.pending }

        AdminPayoutsResponse(
            merchants = merchants,
            recent = Payouts
                .join(Merchants, JoinType.INNER, Payouts.merchantId, Merchants.id)
                .selectAll()
                .orderBy(Payouts.paidAt to SortOrder.DESC)
                .limit(RECENT_PAYOUTS)
                .map { it.toPayoutDto() },
            pendingTotal = merchants.sumOf { it.pending },
            commissionTotal = merchants.sumOf { it.commission },
        )
    }

    /**
     * Отметить, что доля заведения переведена.
     *
     * Порядок обратный житейскому: человек сначала делает перевод в Kaspi,
     * а потом нажимает кнопку. Сервер здесь ничего не отправляет — он
     * записывает, что деньги ушли, и снимает эти заказы с долга.
     *
     * Сумму считает он же, по заказам на этот момент: если бокс закрылся
     * между открытием экрана и нажатием, он попадёт в перевод, а на экране
     * его не было. Поэтому в ответе — посчитанная сумма, и панель показывает
     * именно её: перевести на неё в Kaspi можно и следом.
     */
    fun payMerchant(merchantId: String, note: String): PayoutDto = transaction {
        val merchant = Merchants.selectAll().where { Merchants.id eq merchantId }.limit(1).firstOrNull()
            ?: throw ApiException(404, ErrorCode.VALIDATION, "Заведение не найдено")

        val payoutId = "PO-" + randomToken(8)

        val ids = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .selectAll()
            .where {
                (Listings.merchantId eq merchantId) and
                    (Orders.status inList PAYABLE_STATUSES) and
                    Orders.payoutId.isNull()
            }
            .map { it[Orders.id] }

        if (ids.isEmpty()) {
            throw ApiException(400, ErrorCode.VALIDATION, "Этому заведению переводить нечего")
        }

        // Без счёта перевод записывать нельзя: строка появилась бы с пустым
        // получателем, заказы ушли бы в «перечислено», а деньги никуда не
        // ушли — и сверить это потом не с чем.
        if (merchant[Merchants.payoutIban].isNullOrBlank()) {
            throw ApiException(
                400,
                ErrorCode.VALIDATION,
                "У заведения не заполнен счёт для выплат — переводить некуда",
            )
        }

        // Отметка ставится условием на саму базу, а не после проверки в
        // коде: два открытых экрана панели иначе разложили бы одни и те же
        // заказы в два перевода, и заведение получило бы вдвое больше.
        Orders.update({ (Orders.id inList ids) and Orders.payoutId.isNull() }) {
            it[Orders.payoutId] = payoutId
        }

        // Суммы считаем по тому, что реально досталось этому переводу,
        // а не по списку выше: часть строк мог перехватить соседний.
        val mine = Orders.selectAll().where { Orders.payoutId eq payoutId }
            .map { it[Orders.pricePaid] to it[Orders.serviceFee] }
        if (mine.isEmpty()) {
            throw ApiException(409, ErrorCode.VALIDATION, "Эти заказы уже перечислены другим переводом")
        }

        val paidAt = Instant.now()
        val account = merchant.toPayoutAccount()
        val amount = mine.sumOf { it.first - it.second }
        val commission = mine.sumOf { it.second }

        Payouts.insert {
            it[Payouts.id] = payoutId
            it[Payouts.merchantId] = merchantId
            it[Payouts.amount] = amount
            it[Payouts.orders] = mine.size
            it[Payouts.commission] = commission
            it[Payouts.destination] = account.iban
            it[Payouts.destinationName] = account.name
            it[Payouts.note] = note.trim().take(200)
            it[Payouts.paidAt] = paidAt
        }

        PayoutDto(
            id = payoutId,
            merchantId = merchantId,
            merchant = merchant[Merchants.name],
            amount = amount,
            orders = mine.size,
            commission = commission,
            paidAt = ISO.format(paidAt),
            destination = account.iban,
            destinationName = account.name,
            note = note.trim().take(200),
        )
    }

    /**
     * Реквизиты перевода: счёт ИП или ТОО, на который уходит доля заведения.
     *
     * Отдельно от телефона владельца и без отзыва сессий: это не доступ,
     * а адрес доставки денег. Менять его должно быть можно, не выкидывая
     * кассира из кабинета посреди смены.
     *
     * Правится и здесь, и в кабинете самим заведением. Дублирование
     * намеренное: счёт чаще всего диктуют нам голосом при подключении,
     * а вводить его за заведение с чужих слов — как раз тот случай,
     * когда опечатка обнаруживается через два дня возвратом платежа.
     */
    fun setMerchantPayoutAccount(merchantId: String, raw: PayoutAccountDto): PayoutAccountDto = transaction {
        val account = normalizePayoutAccount(raw)
        val updated = Merchants.update({ Merchants.id eq merchantId }) {
            it[payoutIban] = account?.iban
            it[payoutBic] = account?.bic.orEmpty()
            it[payoutBin] = account?.bin.orEmpty()
            it[payoutName] = account?.name.orEmpty()
        }
        if (updated == 0) throw ApiException(404, ErrorCode.VALIDATION, "Заведение не найдено")
        account ?: PayoutAccountDto()
    }

    // ── Оплаты, ждущие подтверждения ─────────────────────────

    /**
     * Очередь на выставление счёта в Kaspi Pay.
     *
     * Нужна только в ручном режиме: покупатель зарезервировал бокс, а
     * счёт ему выставляет человек из приложения на телефоне. Пока счёт
     * не оплачен, бокс снят с витрины — поэтому здесь и время до возврата.
     */
    fun pendingPayments(ttlMinutes: Long): List<PendingPaymentDto> = transaction {
        val now = Instant.now()
        Payments
            .join(Users, JoinType.INNER, Payments.userId, Users.id)
            .join(Listings, JoinType.INNER, Payments.listingId, Listings.id)
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .selectAll()
            .where {
                // Только ручные платежи. QR-оплаты тоже висят в PENDING,
                // но человеку с ними делать нечего: покупатель платит сам,
                // и вебхук закрывает их без единого нажатия. В очереди
                // они были бы строчками, которые нельзя ни выполнить,
                // ни отличить от настоящей работы.
                (Payments.status eq PaymentStatus.PENDING) and
                    (Payments.provider eq PaymentProvider.MANUAL)
            }
            .orderBy(Payments.createdAt to SortOrder.ASC)
            .map { row ->
                // Срок берётся из платежа: его назначает провайдер, и он
                // не обязан совпадать с общим для режима. Пусто бывает
                // только у платежей, заведённых до появления колонки.
                val expiresAt = row[Payments.expiresAt]
                val leftMinutes = if (expiresAt != null) {
                    (expiresAt.epochSecond - now.epochSecond) / 60
                } else {
                    ttlMinutes - (now.epochSecond - row[Payments.createdAt].epochSecond) / 60
                }
                PendingPaymentDto(
                    paymentId = row[Payments.id],
                    amount = row[Payments.amount],
                    // Номер целиком, а не маской: по нему выставляют счёт,
                    // и маска сделала бы экран бесполезным.
                    customerPhone = row[Users.phone].orEmpty(),
                    customerName = listOf(row[Users.firstName], row[Users.lastName])
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                        .ifBlank { "Без имени" },
                    merchant = row[Merchants.name],
                    // У сюрприз-бокса названия нет по смыслу — тогда
                    // человеку в счёте важно само заведение.
                    listingTitle = row[Listings.title].ifBlank { "Сюрприз-бокс" },
                    createdAt = ISO.format(row[Payments.createdAt]),
                    expiresInMinutes = leftMinutes.coerceAtLeast(0).toInt(),
                )
            }
    }

    /**
     * Привязка почты владельца — то, чем стала привязка телефона после
     * переезда с Telegram: код входа в кабинет приходит именно на неё.
     *
     * Смена гасит живые сессии по той же причине, что и у телефона:
     * сменили владельца — старый не должен доработать сутки на своём токене.
     */
    fun setMerchantOwnerEmail(merchantId: String, rawEmail: String): String = transaction {
        val address = rawEmail.trim().takeIf(String::isNotEmpty)?.let(::normalizeEmail)

        if (address != null) {
            val busy = Merchants.selectAll()
                .where { (Merchants.ownerEmail eq address) and (Merchants.id neq merchantId) }
                .limit(1)
                .any()
            if (busy) {
                throw ApiException(400, ErrorCode.VALIDATION, "Эта почта уже привязана к другому заведению")
            }
        }

        val updated = Merchants.update({ Merchants.id eq merchantId }) {
            it[ownerEmail] = address
            it[sessionsRevokedAt] = Instant.now()
        }
        if (updated == 0) throw ApiException(404, ErrorCode.VALIDATION, "Заведение не найдено")
        address.orEmpty()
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
            it[loginCodeHash] = hmacSha256(config.codeHmacKey, code)
            it[loginCode] = null
            // Старый код мог утечь — вместе с ним гасим и живые сессии.
            it[sessionsRevokedAt] = Instant.now()
        }
        MerchantCodeResponse(code)
    }

    // ── Заявки на подключение ────────────────────────────────

    /** Заявки: новые сверху, рассмотренные ниже. */
    fun applications(): List<AdminApplicationDto> = transaction {
        PartnerApplications.selectAll()
            .orderBy(PartnerApplications.createdAt to SortOrder.DESC)
            .map { it.toAdminApplication() }
    }

    /**
     * Одобрение: из заявки создаётся заведение, а телефон из неё
     * привязывается владельцем.
     *
     * Привязка — самое важное здесь. Именно она даёт владельцу вход без
     * нашего участия: он открывает партнёрский сайт, вводит свой номер и
     * получает код в Telegram. Раньше одобрения не существовало вовсе —
     * заявки лежали в базе, а заведение заводили руками через SQL.
     *
     * Код заведения (для планшета на кассе) возвращается один раз: в базе
     * лежит только его HMAC.
     */
    fun approveApplication(id: String, request: ApproveApplicationRequest): ApproveApplicationResponse = transaction {
        val row = PartnerApplications.selectAll().where { PartnerApplications.id eq id }.limit(1).firstOrNull()
            ?: throw ApiException(404, ErrorCode.VALIDATION, "Заявка не найдена")

        if (row[PartnerApplications.status] != ApplicationStatus.PENDING) {
            throw ApiException(
                409,
                ErrorCode.VALIDATION,
                "Заявка уже рассмотрена: ${row[PartnerApplications.status].label}",
            )
        }

        if (request.lat !in -90.0..90.0 || request.lng !in -180.0..180.0) {
            throw ApiException(400, ErrorCode.VALIDATION, "Координаты вне допустимого диапазона")
        }

        val phone = row[PartnerApplications.phone]
        val ownerEmail = row[PartnerApplications.email].takeIf(String::isNotBlank)
        // Почта уникальна среди заведений: если она уже чья-то, одобрять
        // нечего — это второе заведение того же владельца, и заводить его
        // надо руками, решив, чей кабинет тут главный. Проверяем именно её,
        // а не телефон: по ней теперь идёт вход.
        val busy = ownerEmail != null &&
            Merchants.selectAll().where { Merchants.ownerEmail eq ownerEmail }.limit(1).any()
        if (busy) {
            throw ApiException(409, ErrorCode.VALIDATION, "Эта почта уже привязана к другому заведению")
        }

        val categories = parseCategories(row[PartnerApplications.categories])
        val city = row[PartnerApplications.city]
        val merchantId = UUID.randomUUID().toString()
        val code = "${city.take(3).uppercase()}-${randomToken(6)}"

        Merchants.insert {
            it[Merchants.id] = merchantId
            it[name] = row[PartnerApplications.name]
            it[category] = request.category ?: categories.firstOrNull() ?: Category.CAFE
            it[Merchants.city] = city
            it[lat] = request.lat
            it[lng] = request.lng
            it[address] = request.address.trim().take(500)
                .ifBlank { row[PartnerApplications.address] }
            it[imageUrl] = request.imageUrl.trim()
            it[serviceFee] = request.serviceFee
            it[loginCodeHash] = hmacSha256(config.codeHmacKey, code)
            it[ownerPhone] = phone
            it[Merchants.ownerEmail] = ownerEmail
            it[active] = true
            it[createdAt] = Instant.now()
        }

        PartnerApplications.update({ PartnerApplications.id eq id }) {
            it[status] = ApplicationStatus.APPROVED
        }

        ApproveApplicationResponse(
            merchantId = merchantId,
            loginCode = code,
            ownerPhone = maskPhone(phone),
            ownerCanSignInHimself = config.emailEnabled && ownerEmail != null,
        )
    }

    fun rejectApplication(id: String) = transaction {
        val updated = PartnerApplications.update({
            (PartnerApplications.id eq id) and (PartnerApplications.status eq ApplicationStatus.PENDING)
        }) {
            it[status] = ApplicationStatus.REJECTED
        }
        if (updated == 0) throw ApiException(404, ErrorCode.VALIDATION, "Заявка не найдена или уже рассмотрена")
        Unit
    }

    /** Снятие бокса с витрины. Оплаченные заказы по нему остаются в силе. */
    fun withdrawListing(listingId: Long) = transaction {
        val updated = Listings.update({ Listings.id eq listingId }) { it[active] = false }
        if (updated == 0) throw ApiException(404, ErrorCode.LISTING_NOT_FOUND, "Бокс не найден")
        Unit
    }
}

private fun ResultRow.toAdminApplication() = AdminApplicationDto(
    id = this[PartnerApplications.id],
    name = this[PartnerApplications.name],
    categories = parseCategories(this[PartnerApplications.categories]),
    city = this[PartnerApplications.city],
    address = this[PartnerApplications.address],
    contactName = this[PartnerApplications.contactName],
    phone = maskPhone(this[PartnerApplications.phone]),
    email = this[PartnerApplications.email],
    bin = this[PartnerApplications.bin],
    comment = this[PartnerApplications.comment],
    status = this[PartnerApplications.status],
    createdAt = ISO.format(this[PartnerApplications.createdAt]),
)

/**
 * Категории заявки лежат строкой через запятую — их читает человек.
 * Неизвестные значения выбрасываем молча: список категорий с тех пор
 * мог поменяться, а заявку из-за этого терять нельзя.
 */
private fun parseCategories(raw: String): List<Category> =
    raw.split(",")
        .mapNotNull { name -> Category.entries.find { it.name.equals(name.trim(), ignoreCase = true) } }

private fun ResultRow.toAdminOrder(payment: ResultRow?): AdminOrderDto {
    val name = listOf(this[Users.firstName], this[Users.lastName])
        .filter { it.isNotBlank() }
        .joinToString(" ")

    return AdminOrderDto(
        id = this[Orders.id],
        status = this[Orders.status],
        createdAt = ISO.format(this[Orders.createdAt]),
        closedAt = this[Orders.closedAt]?.let(ISO::format),
        // Контакт показываем маскированным и предпочитаем почту: она теперь
        // ключ входа, а телефон человек может и не оставить.
        customer = contactLabel(name, this[Users.email], this[Users.phone]),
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
        kaspiPaymentId = payment?.get(Payments.providerPaymentId),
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

/**
 * Подпись покупателя в списке заказов: имя плюс скрытый контакт.
 *
 * Почта идёт первой — после переезда с Telegram именно она ключ входа,
 * а телефон необязателен и у части аккаунтов его просто нет.
 */
private fun contactLabel(name: String, email: String?, phone: String?): String {
    val contact = email?.let(::maskEmail) ?: phone?.let(::maskPhone) ?: "без контакта"
    return if (name.isNotBlank()) "$name · $contact" else contact
}

/**
 * Экранирование спецсимволов LIKE.
 *
 * Инъекции здесь нет — Exposed передаёт значение параметром, — но `%`
 * в поисковой строке превращает запрос в полный скан по трём таблицам,
 * а `_` молча совпадает с чем угодно. Обратный слэш идёт первым, иначе
 * экранируются уже добавленные им же символы.
 */
private fun escapeLike(value: String): String = value
    .replace("\\", "\\\\")
    .replace("%", "\\%")
    .replace("_", "\\_")

/**
 * Заказы, за которые заведению причитаются деньги.
 *
 * Неявка здесь наравне с выдачей: бокс был собран и списан, а не пришёл
 * покупатель. Отменённые заказы возвращаются покупателю целиком и в долг
 * не превращаются.
 */
private val PAYABLE_STATUSES = listOf(OrderStatus.PICKED_UP, OrderStatus.NO_SHOW)

/** Сколько последних переводов показывать: столько же, сколько вечеров. */
private const val RECENT_PAYOUTS = 30

private fun ResultRow.toPayoutDto() = PayoutDto(
    id = this[Payouts.id],
    merchantId = this[Payouts.merchantId],
    merchant = this[Merchants.name],
    amount = this[Payouts.amount],
    orders = this[Payouts.orders],
    commission = this[Payouts.commission],
    paidAt = ISO.format(this[Payouts.paidAt]),
    destination = this[Payouts.destination],
    destinationName = this[Payouts.destinationName],
    note = this[Payouts.note],
)

/** Реквизиты заведения из его строки — в том же виде, что и в кабинете. */
private fun ResultRow.toPayoutAccount() = PayoutAccountDto(
    iban = this[Merchants.payoutIban].orEmpty(),
    bic = this[Merchants.payoutBic],
    bin = this[Merchants.payoutBin],
    name = this[Merchants.payoutName],
)

/** Договор в том же виде, в каком его видит кабинет заведения. */
private fun ResultRow.toContractDto() = ContractDto(
    number = this[Contracts.number],
    status = this[Contracts.status],
    templateVersion = this[Contracts.templateVersion],
    documentHash = this[Contracts.documentHash],
    createdAt = ISO.format(this[Contracts.createdAt]),
    signedAt = this[Contracts.signedAt]?.let(ISO::format),
    signerName = this[Contracts.signerName],
    signerId = this[Contracts.signerBin].ifBlank { this[Contracts.signerIin] },
    chainVerified = this[Contracts.chainVerified],
)
