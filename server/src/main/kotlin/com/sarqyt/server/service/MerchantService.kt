package com.sarqyt.server.service

import com.sarqyt.api.ErrorCode
import com.sarqyt.api.MerchantDto
import com.sarqyt.api.MerchantOrderDto
import com.sarqyt.api.PayoutsResponse
import com.sarqyt.model.Listing
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.security.hmacSha256
import com.sarqyt.server.db.KZ_ZONE
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.Users
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.SqlExpressionBuilder.minus
import org.jetbrains.exposed.sql.SqlExpressionBuilder.plus
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm").withZone(KZ_ZONE)
private val ISO: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT

/** Кабинет заведения (BACKEND_TZ.md §4.7). */
class MerchantService(private val config: Config) {

    /**
     * Вход по коду. Код хранится хэшем, поэтому ищем по хэшу — совпадение
     * или его отсутствие занимает одинаковое время, и по базе коды не утекают.
     */
    fun loginByCode(code: String): MerchantDto = transaction {
        val hash = hmacSha256(config.jwtSecret, code.trim().uppercase())
        Merchants.selectAll()
            .where { (Merchants.loginCodeHash eq hash) and (Merchants.active eq true) }
            .limit(1)
            .map { it.toMerchantDto() }
            .firstOrNull()
            ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Код заведения не найден")
    }

    fun merchant(id: String): MerchantDto? = transaction {
        Merchants.selectAll().where { Merchants.id eq id }.limit(1).map { it.toMerchantDto() }.firstOrNull()
    }

    fun listings(merchantId: String): List<Listing> = transaction {
        Listings
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .selectAll().where { (Listings.merchantId eq merchantId) and (Listings.active eq true) }
            .orderBy(Listings.pickupFrom to SortOrder.ASC)
            .map { it.toListing() }
    }

    fun createListing(
        merchantId: String,
        description: String,
        price: Int,
        oldPrice: Int,
        bags: Int,
        date: String,
        from: String,
        to: String,
    ): Listing = transaction {
        if (price <= 0 || oldPrice < price) {
            throw ApiException(400, ErrorCode.VALIDATION, "Цена должна быть больше нуля и меньше старой")
        }
        if (bags !in 1..99) {
            throw ApiException(400, ErrorCode.VALIDATION, "Количество боксов — от 1 до 99")
        }

        val day = runCatching { LocalDate.parse(date) }.getOrElse {
            throw ApiException(400, ErrorCode.VALIDATION, "Дата должна быть в формате ГГГГ-ММ-ДД")
        }
        val start = runCatching { day.atTime(LocalTime.parse(from)).atZone(KZ_ZONE).toInstant() }
            .getOrElse { throw ApiException(400, ErrorCode.VALIDATION, "Время начала окна некорректно") }
        val end = runCatching { day.atTime(LocalTime.parse(to)).atZone(KZ_ZONE).toInstant() }
            .getOrElse { throw ApiException(400, ErrorCode.VALIDATION, "Время конца окна некорректно") }

        if (!end.isAfter(start)) {
            throw ApiException(400, ErrorCode.VALIDATION, "Окно выдачи должно заканчиваться позже начала")
        }
        if (end.isBefore(Instant.now())) {
            throw ApiException(400, ErrorCode.VALIDATION, "Окно выдачи уже прошло")
        }

        val id = Listings.insertAndGetId {
            it[Listings.merchantId] = merchantId
            it[Listings.description] = description.trim().take(500)
            it[Listings.price] = price
            it[Listings.oldPrice] = oldPrice
            it[bagsTotal] = bags
            it[bagsLeft] = bags
            it[pickupFrom] = start
            it[pickupTo] = end
            it[createdAt] = Instant.now()
        }

        Listings
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .selectAll().where { Listings.id eq id }
            .limit(1)
            .map { it.toListing() }
            .first()
    }

    /**
     * Снятие бокса с публикации. Уже оплаченные заказы не трогаем —
     * их всё равно придётся выдать, иначе человек придёт к закрытой двери.
     */
    fun withdrawListing(merchantId: String, listingId: Long) = transaction {
        val updated = Listings.update({
            (Listings.id eq listingId) and (Listings.merchantId eq merchantId)
        }) {
            it[active] = false
        }
        if (updated == 0) throw ApiException(404, ErrorCode.LISTING_NOT_FOUND, "Бокс не найден")
    }

    fun orders(merchantId: String): List<MerchantOrderDto> = transaction {
        Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .join(Users, JoinType.INNER, Orders.userId, Users.id)
            .selectAll().where { Listings.merchantId eq merchantId }
            .orderBy(Orders.createdAt to SortOrder.DESC)
            .map { it.toMerchantOrder() }
    }

    /**
     * Подтверждение выдачи по коду. Единственный способ закрыть заказ —
     * со стороны заведения: раньше статус менял сам покупатель, то есть
     * любой мог отметить бокс полученным, не приходя.
     */
    fun confirmPickup(merchantId: String, rawCode: String): MerchantOrderDto = transaction {
        val code = rawCode.trim().filter(Char::isDigit)
        // Ищем среди активных, а не среди всех: раньше брался просто самый
        // свежий заказ с таким кодом, и закрытый заказ перекрывал живой —
        // человек с валидным кодом получал «код уже использован».
        val active = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .join(Users, JoinType.INNER, Orders.userId, Users.id)
            .selectAll().where {
                (Orders.pickupCode eq code) and
                    (Listings.merchantId eq merchantId) and
                    (Orders.status eq OrderStatus.ACTIVE)
            }
            .orderBy(Orders.createdAt to SortOrder.DESC)
            .toList()

        if (active.size > 1) {
            // Коды уникальны среди активных заказов заведения (см. OrderService),
            // так что сюда попасть можно только из данных, созданных старой версией.
            throw ApiException(
                409,
                ErrorCode.VALIDATION,
                "Код неоднозначен: два активных заказа с ним. Закройте заказ по номеру.",
            )
        }

        val row = active.firstOrNull() ?: run {
            val closed = Orders
                .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
                .selectAll().where { (Orders.pickupCode eq code) and (Listings.merchantId eq merchantId) }
                .orderBy(Orders.createdAt to SortOrder.DESC)
                .limit(1)
                .firstOrNull()
            if (closed != null) {
                throw ApiException(
                    409,
                    ErrorCode.ORDER_ALREADY_CLOSED,
                    "Код уже использован — заказ ${closed[Orders.id]} " +
                        "со статусом «${closed[Orders.status].label}»",
                )
            }
            throw ApiException(404, ErrorCode.ORDER_NOT_FOUND, "Код не найден")
        }

        Orders.update({ Orders.id eq row[Orders.id] }) {
            it[status] = OrderStatus.PICKED_UP
            it[closedAt] = Instant.now()
        }
        row.toMerchantOrder().copy(status = OrderStatus.PICKED_UP)
    }

    /** Неявка: бокс на витрину не возвращается, деньги остаются заведению. */
    fun markNoShow(merchantId: String, orderId: String): MerchantOrderDto = transaction {
        val row = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .join(Users, JoinType.INNER, Orders.userId, Users.id)
            .selectAll().where { (Orders.id eq orderId) and (Listings.merchantId eq merchantId) }
            .limit(1)
            .firstOrNull()
            ?: throw ApiException(404, ErrorCode.ORDER_NOT_FOUND, "Заказ не найден")

        if (row[Orders.status] != OrderStatus.ACTIVE) {
            throw ApiException(409, ErrorCode.ORDER_ALREADY_CLOSED, "Заказ уже закрыт")
        }

        Orders.update({ Orders.id eq orderId }) {
            it[status] = OrderStatus.NO_SHOW
            it[closedAt] = Instant.now()
        }
        row.toMerchantOrder().copy(status = OrderStatus.NO_SHOW)
    }

    /**
     * Выплаты. Считаются по выданным боксам и неявкам: неявка для заведения
     * — такая же выручка, еда была собрана и списана.
     */
    fun payouts(merchantId: String): PayoutsResponse = transaction {
        val commissionPct = Merchants.selectAll().where { Merchants.id eq merchantId }.limit(1)
            .firstOrNull()?.get(Merchants.commissionPct)
            ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Заведение не найдено")

        val closed = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .selectAll().where {
                (Listings.merchantId eq merchantId) and
                    (Orders.status inList listOf(OrderStatus.PICKED_UP, OrderStatus.NO_SHOW))
            }
            .map { it[Orders.pricePaid] }

        val gross = closed.sum()
        val commission = gross * commissionPct / 100
        PayoutsResponse(
            gross = gross,
            commission = commission,
            net = gross - commission,
            closedOrders = closed.size,
        )
    }
}

private fun ResultRow.toMerchantDto() = MerchantDto(
    id = this[Merchants.id],
    name = this[Merchants.name],
    category = this[Merchants.category],
    city = this[Merchants.city],
    address = this[Merchants.address],
    commissionPct = this[Merchants.commissionPct],
)

private fun ResultRow.toMerchantOrder(): MerchantOrderDto {
    val name = listOf(this[Users.firstName], this[Users.lastName])
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .ifBlank { this[Users.phone] }

    return MerchantOrderDto(
        id = this[Orders.id],
        listingId = this[Orders.listingId].toInt(),
        pickupCode = this[Orders.pickupCode],
        customer = name,
        pricePaid = this[Orders.pricePaid],
        status = this[Orders.status],
        window = "${HHMM.format(this[Listings.pickupFrom])}–${HHMM.format(this[Listings.pickupTo])}",
        createdAt = ISO.format(this[Orders.createdAt]),
    )
}
