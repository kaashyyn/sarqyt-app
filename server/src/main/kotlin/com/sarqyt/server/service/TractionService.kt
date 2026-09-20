package com.sarqyt.server.service

import com.sarqyt.api.ApplicationStatus
import com.sarqyt.api.ProductTraction
import com.sarqyt.api.SocialNetwork
import com.sarqyt.api.SocialSnapshotDto
import com.sarqyt.api.SocialSnapshotRequest
import com.sarqyt.api.SocialTraction
import com.sarqyt.api.TractionDay
import com.sarqyt.api.TractionFunnel
import com.sarqyt.api.TractionResponse
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.ApiException
import com.sarqyt.server.db.KZ_ZONE
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.PartnerApplications
import com.sarqyt.server.db.ReferralClicks
import com.sarqyt.server.db.SocialSnapshots
import com.sarqyt.server.db.Users
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.statements.UpdateBuilder
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlin.math.roundToInt

/** Сколько дней истории показываем графиком. Месяц — то, что влезает в телефон. */
private const val DAILY_DAYS = 30L

/** Сколько замеров соцсетей отдаём на сеть: примерно квартал недельных. */
private const val SOCIAL_HISTORY = 16

/**
 * Трекшн: во что превратились месяцы работы.
 *
 * Отдельный сервис, а не ещё один метод [AdminService], по границе
 * вопроса: обзор отвечает «живо ли всё сейчас» и считается каждые
 * пятнадцать секунд, здесь же — вся история разом, и запрос этот
 * делают несколько раз в неделю.
 *
 * Агрегаты считаются в Kotlin по выгруженным строкам, как и в соседних
 * сервисах: на нынешнем масштабе это дешевле группировок с JOIN, а одна
 * и та же выборка заказов кормит сразу и деньги, и повторные покупки,
 * и дневной график.
 */
class TractionService {

    fun traction(): TractionResponse = transaction {
        val now = Instant.now()
        val today = LocalDate.now(KZ_ZONE)
        val dayStart = today.atStartOfDay(KZ_ZONE).toInstant()
        val weekAgo = now.minusSeconds(7 * 86_400)
        val monthAgo = now.minusSeconds(30 * 86_400)

        // Удалённые аккаунты не в счёт: человек ушёл, и считать его
        // в росте значило бы рисовать себе аудиторию, которой нет.
        val users = Users.selectAll().where { Users.deletedAt.isNull() }.map {
            UserRow(
                createdAt = it[Users.createdAt],
                lastSeenAt = it[Users.lastSeenAt],
                referredBy = it[Users.referredBy],
                id = it[Users.id],
            )
        }

        // Отменённые заказы — не выручка: деньги за них вернулись.
        val orders = Orders.selectAll()
            .where { Orders.status neq OrderStatus.CANCELLED }
            .map {
                OrderRow(
                    userId = it[Orders.userId],
                    listingId = it[Orders.listingId],
                    createdAt = it[Orders.createdAt],
                    pricePaid = it[Orders.pricePaid],
                    serviceFee = it[Orders.serviceFee],
                    savedMoney = it[Orders.savedMoney],
                    savedCo2Kg = it[Orders.savedCo2Kg],
                )
            }

        val ordersByUser = orders.groupBy { it.userId }
        val merchantByListing = Listings.selectAll()
            .associate { it[Listings.id].value to it[Listings.merchantId] }
        val liveListings = Listings.selectAll()
            .where { (Listings.active eq true) and (Listings.pickupTo greater now) }
            .toList()

        val product = ProductTraction(
            usersTotal = users.size,
            usersToday = users.count { it.createdAt >= dayStart },
            usersWeek = users.count { it.createdAt >= weekAgo },
            usersMonth = users.count { it.createdAt >= monthAgo },
            dau = users.count { it.lastSeenAt != null && it.lastSeenAt >= now.minusSeconds(86_400) },
            wau = users.count { it.lastSeenAt != null && it.lastSeenAt >= weekAgo },
            mau = users.count { it.lastSeenAt != null && it.lastSeenAt >= monthAgo },

            ordersTotal = orders.size,
            ordersWeek = orders.count { it.createdAt >= weekAgo },
            ordersMonth = orders.count { it.createdAt >= monthAgo },
            gmvTotal = orders.sumOf { it.pricePaid },
            gmvMonth = orders.filter { it.createdAt >= monthAgo }.sumOf { it.pricePaid },
            feeTotal = orders.sumOf { it.serviceFee },
            feeMonth = orders.filter { it.createdAt >= monthAgo }.sumOf { it.serviceFee },
            avgCheck = if (orders.isEmpty()) 0 else orders.sumOf { it.pricePaid } / orders.size,
            savedMoney = orders.sumOf { it.savedMoney },
            savedCo2Kg = orders.sumOf { it.savedCo2Kg.toDouble() }.roundToInt(),

            buyers = ordersByUser.size,
            repeatBuyers = ordersByUser.count { it.value.size >= 2 },

            merchantsTotal = Merchants.selectAll().count().toInt(),
            merchantsActive = Merchants.selectAll().where { Merchants.active eq true }.count().toInt(),
            merchantsSelling = orders.mapNotNull { merchantByListing[it.listingId] }.distinct().size,
            applicationsPending = PartnerApplications.selectAll()
                .where { PartnerApplications.status eq ApplicationStatus.PENDING }
                .count().toInt(),
            listingsActive = liveListings.size,
            bagsLeft = liveListings.sumOf { it[Listings.bagsLeft] },
        )

        TractionResponse(
            product = product,
            daily = daily(today, users, orders),
            funnel = funnel(users, ordersByUser),
            social = social(),
        )
    }

    /**
     * Дневной график за месяц.
     *
     * Дни без единого события всё равно попадают в список: пустой
     * понедельник — это результат, и пропуск в графике превращает
     * неделю простоя в незаметную щель между столбиками.
     */
    private fun daily(today: LocalDate, users: List<UserRow>, orders: List<OrderRow>): List<TractionDay> {
        val from = today.minusDays(DAILY_DAYS - 1)
        val usersByDay = users.map { it.createdAt.day() }.groupingBy { it }.eachCount()
        val ordersByDay = orders.groupBy { it.createdAt.day() }

        return (0 until DAILY_DAYS).map { offset ->
            val day = from.plusDays(offset)
            val dayOrders = ordersByDay[day].orEmpty()
            TractionDay(
                date = day.toString(),
                users = usersByDay[day] ?: 0,
                orders = dayOrders.size,
                gmv = dayOrders.sumOf { it.pricePaid },
            )
        }
    }

    /**
     * Воронка: чужая аудитория → аккаунт → заказ → второй заказ.
     *
     * Клики считаются все, включая ботов, которые открывают превью
     * ссылки: отделить их от людей по обрезанному User-Agent надёжно
     * нельзя, и завышать первую ступень честнее, чем выкидывать из неё
     * живых людей со странным браузером.
     */
    private fun funnel(users: List<UserRow>, ordersByUser: Map<String, List<OrderRow>>): TractionFunnel {
        val referred = users.filter { !it.referredBy.isNullOrBlank() }
        return TractionFunnel(
            referralClicks = ReferralClicks.selectAll().count().toInt(),
            referredUsers = referred.size,
            referredBuyers = referred.count { ordersByUser.containsKey(it.id) },
            users = users.size,
            firstOrder = ordersByUser.size,
            secondOrder = ordersByUser.count { it.value.size >= 2 },
        )
    }

    // ── Соцсети ──────────────────────────────────────────────

    /** По строке на каждую сеть, даже если замеров по ней ещё не было. */
    fun social(): List<SocialTraction> {
        val byNetwork = transaction {
            SocialSnapshots.selectAll()
                .orderBy(SocialSnapshots.takenOn to SortOrder.ASC)
                .mapNotNull(::snapshot)
        }.groupBy { it.network }

        return SocialNetwork.entries.map { network ->
            val history = byNetwork[network].orEmpty().takeLast(SOCIAL_HISTORY)
            SocialTraction(
                network = network,
                latest = history.lastOrNull(),
                previous = history.getOrNull(history.size - 2),
                history = history,
            )
        }
    }

    /** Ввод замера. Повторный ввод за ту же дату переписывает строку. */
    fun saveSnapshot(request: SocialSnapshotRequest): SocialTraction {
        val date = validDate(request.date)
        val note = request.note.trim().take(300)
        val numbers = listOf(request.followers, request.reach, request.views, request.posts)
        if (numbers.any { it < 0 }) {
            throw ApiException(400, "BAD_REQUEST", "Отрицательных значений здесь быть не может")
        }
        transaction {
            fun UpdateBuilder<*>.fill() {
                this[SocialSnapshots.followers] = request.followers
                this[SocialSnapshots.reach] = request.reach
                this[SocialSnapshots.views] = request.views
                this[SocialSnapshots.posts] = request.posts
                this[SocialSnapshots.note] = note
            }

            val exists = SocialSnapshots.selectAll()
                .where { (SocialSnapshots.network eq request.network.name) and (SocialSnapshots.takenOn eq date) }
                .count() > 0
            if (exists) {
                SocialSnapshots.update({
                    (SocialSnapshots.network eq request.network.name) and (SocialSnapshots.takenOn eq date)
                }) { it.fill() }
            } else {
                SocialSnapshots.insert {
                    it[SocialSnapshots.network] = request.network.name
                    it[SocialSnapshots.takenOn] = date
                    it.fill()
                }
            }
        }
        return social().first { it.network == request.network }
    }

    fun deleteSnapshot(network: SocialNetwork, date: String) = transaction {
        val removed = SocialSnapshots.deleteWhere {
            (SocialSnapshots.network eq network.name) and (SocialSnapshots.takenOn eq validDate(date))
        }
        if (removed == 0) throw ApiException(404, "NOT_FOUND", "Замер не найден")
    }

    /**
     * Дата замера строкой. Будущее не принимается: замер — это то, что
     * уже видно в приложении соцсети, а не план на следующий месяц.
     */
    private fun validDate(raw: String): String {
        val parsed = runCatching { LocalDate.parse(raw.trim()) }
            .getOrElse { e ->
                if (e is DateTimeParseException) throw ApiException(400, "BAD_REQUEST", "Дата в формате ГГГГ-ММ-ДД")
                throw e
            }
        if (parsed.isAfter(LocalDate.now(KZ_ZONE))) {
            throw ApiException(400, "BAD_REQUEST", "Дата замера не может быть в будущем")
        }
        return parsed.toString()
    }

    private fun snapshot(row: ResultRow): SocialSnapshotDto? {
        val network = SocialNetwork.entries.firstOrNull { it.name == row[SocialSnapshots.network] } ?: return null
        return SocialSnapshotDto(
            network = network,
            date = row[SocialSnapshots.takenOn],
            followers = row[SocialSnapshots.followers],
            reach = row[SocialSnapshots.reach],
            views = row[SocialSnapshots.views],
            posts = row[SocialSnapshots.posts],
            note = row[SocialSnapshots.note],
        )
    }

    private fun Instant.day(): LocalDate = atZone(KZ_ZONE).toLocalDate()

    private data class UserRow(
        val id: String,
        val createdAt: Instant,
        val lastSeenAt: Instant?,
        val referredBy: String?,
    )

    private data class OrderRow(
        val userId: String,
        val listingId: Long,
        val createdAt: Instant,
        val pricePaid: Int,
        val serviceFee: Int,
        val savedMoney: Int,
        val savedCo2Kg: Float,
    )
}
