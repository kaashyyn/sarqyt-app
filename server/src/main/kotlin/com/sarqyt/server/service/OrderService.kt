package com.sarqyt.server.service

import com.sarqyt.api.ErrorCode
import com.sarqyt.api.PaymentIntent
import com.sarqyt.api.PaymentStatus
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.db.KZ_ZONE
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.Payments
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.SqlExpressionBuilder.minus
import org.jetbrains.exposed.sql.SqlExpressionBuilder.plus
import org.jetbrains.exposed.sql.transactions.transaction
import com.sarqyt.server.security.numericCode
import com.sarqyt.server.security.randomToken
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.UUID

private val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy").withZone(KZ_ZONE)

private const val PICKUP_CODE_TRIES = 10
private const val ORDER_ID_TRIES = 10

/**
 * Заказы и оплата.
 *
 * Главное отличие от прежнего мока: заказ **не создаётся в момент нажатия
 * «Оплатить»**. Сначала бокс атомарно резервируется и заводится платёж,
 * и только подтверждённый платёж превращается в заказ (BACKEND_TZ.md §4.3).
 * Раньше приложение открывало Kaspi и тут же создавало заказ — человек мог
 * закрыть Kaspi, не заплатив, и всё равно получить QR.
 */
class OrderService(private val config: Config) {

    /** Шаг 1: резерв бокса + создание платежа. */
    fun initPayment(userId: String, listingId: Long): PaymentIntent = transaction {
        val row = Listings
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .selectAll().where { Listings.id eq listingId }
            .limit(1)
            .firstOrNull()
            ?: throw ApiException(404, ErrorCode.LISTING_NOT_FOUND, "Такого предложения больше нет")

        if (row[Listings.pickupTo] <= Instant.now()) {
            throw ApiException(409, ErrorCode.PICKUP_WINDOW_PASSED, "Окно выдачи уже закрылось")
        }

        // Атомарный резерв: условие bagsLeft > 0 проверяется самой СУБД
        // внутри UPDATE, поэтому два одновременных заказа на последний бокс
        // не могут оба пройти. Проверка «сначала SELECT, потом UPDATE»
        // здесь была бы гонкой.
        val reserved = Listings.update({ (Listings.id eq listingId) and (Listings.bagsLeft greater 0) }) {
            it[Listings.bagsLeft] = Listings.bagsLeft - 1
        }
        if (reserved == 0) {
            throw ApiException(409, ErrorCode.SOLD_OUT, "Последний бокс только что забрали")
        }

        val paymentId = UUID.randomUUID().toString()
        val amount = row[Listings.price]
        Payments.insert {
            it[id] = paymentId
            it[Payments.userId] = userId
            it[Payments.listingId] = listingId
            it[Payments.amount] = amount
            it[status] = PaymentStatus.PENDING
            it[createdAt] = Instant.now()
        }

        PaymentIntent(
            paymentId = paymentId,
            amount = amount,
            kaspiUrl = if (config.paymentsSimulated) "" else kaspiDeeplink(paymentId, amount),
            simulated = config.paymentsSimulated,
        )
    }

    /**
     * Шаг 2: подтверждение оплаты. Вызывается вебхуком Kaspi, а в
     * симулированном режиме — сразу после init.
     *
     * Идемпотентно: повторный вебхук по тому же платежу вернёт уже
     * созданный заказ, а не создаст второй (BACKEND_TZ.md §5).
     */
    fun confirmPayment(paymentId: String, kaspiId: String? = null, paidAmount: Int? = null): Order = transaction {
        val payment = Payments.selectAll().where { Payments.id eq paymentId }.limit(1).firstOrNull()
            ?: throw ApiException(404, ErrorCode.PAYMENT_FAILED, "Платёж не найден")

        if (payment[Payments.status] == PaymentStatus.SUCCESS) {
            val existing = payment[Payments.orderId]
            if (existing != null) return@transaction order(existing)!!
        }

        // Сумму из вебхука сверяем с той, на которую заводили платёж:
        // иначе бокс за 3000 ₸ закрывается переводом на 1 ₸.
        if (paidAmount != null && paidAmount != payment[Payments.amount]) {
            throw ApiException(
                400,
                ErrorCode.PAYMENT_FAILED,
                "Сумма оплаты не совпадает с суммой заказа",
            )
        }

        if (payment[Payments.status] == PaymentStatus.REFUNDED ||
            payment[Payments.status] == PaymentStatus.FAILED
        ) {
            throw ApiException(409, ErrorCode.PAYMENT_FAILED, "Платёж уже закрыт")
        }

        val listingId = payment[Payments.listingId]
        val userId = payment[Payments.userId]
        val row = Listings
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .selectAll().where { Listings.id eq listingId }
            .limit(1)
            .first()

        val merchantId = row[Merchants.id]
        val orderId = uniqueOrderId()
        val listing = row.toListing()
        val now = Instant.now()

        Orders.insert {
            it[id] = orderId
            it[Orders.userId] = userId
            it[Orders.listingId] = listingId
            it[status] = OrderStatus.ACTIVE
            it[pickupCode] = uniquePickupCode(merchantId)
            it[pricePaid] = payment[Payments.amount]
            it[savedMoney] = listing.oldPrice - listing.price
            it[createdAt] = now
        }

        Payments.update({ Payments.id eq paymentId }) {
            it[status] = PaymentStatus.SUCCESS
            it[Payments.orderId] = orderId
            it[kaspiPaymentId] = kaspiId
            it[confirmedAt] = now
        }

        order(orderId)!!
    }

    /** Платёж не прошёл — возвращаем зарезервированный бокс на витрину. */
    fun failPayment(paymentId: String) = transaction {
        val payment = Payments.selectAll().where { Payments.id eq paymentId }.limit(1).firstOrNull()
            ?: return@transaction
        if (payment[Payments.status] != PaymentStatus.PENDING) return@transaction

        Payments.update({ Payments.id eq paymentId }) { it[status] = PaymentStatus.FAILED }
        releaseBag(payment[Payments.listingId])
    }

    /**
     * Статус платежа. Проверка владельца обязательна: без неё любой
     * авторизованный пользователь читал чужой заказ вместе с кодом выдачи,
     * зная только идентификатор платежа.
     */
    fun paymentStatus(userId: String, paymentId: String): Pair<PaymentStatus, Order?> = transaction {
        val payment = Payments.selectAll()
            .where { (Payments.id eq paymentId) and (Payments.userId eq userId) }
            .limit(1)
            .firstOrNull()
            ?: throw ApiException(404, ErrorCode.PAYMENT_FAILED, "Платёж не найден")
        val status = payment[Payments.status]
        status to payment[Payments.orderId]?.let { order(it) }
    }

    fun orders(userId: String): List<Order> = transaction {
        Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .selectAll().where { Orders.userId eq userId }
            .orderBy(Orders.createdAt to SortOrder.DESC)
            .map { it.toOrder() }
    }

    fun order(orderId: String): Order? = transaction {
        Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .selectAll().where { Orders.id eq orderId }
            .limit(1)
            .map { it.toOrder() }
            .firstOrNull()
    }

    /**
     * Отмена покупателем. Возвращает бокс на витрину и помечает платёж
     * к возврату — в отличие от прежней клиентской логики, где отменённый
     * заказ навсегда оставался в счётчике «сэкономлено».
     */
    fun cancel(userId: String, orderId: String): Order = transaction {
        val existing = Orders.selectAll().where { (Orders.id eq orderId) and (Orders.userId eq userId) }
            .limit(1)
            .firstOrNull()
            ?: throw ApiException(404, ErrorCode.ORDER_NOT_FOUND, "Заказ не найден")

        if (existing[Orders.status] != OrderStatus.ACTIVE) {
            throw ApiException(409, ErrorCode.ORDER_ALREADY_CLOSED, "Заказ уже закрыт")
        }

        Orders.update({ Orders.id eq orderId }) {
            it[status] = OrderStatus.CANCELLED
            it[closedAt] = Instant.now()
        }
        releaseBag(existing[Orders.listingId])
        Payments.update({ Payments.orderId eq orderId }) { it[status] = PaymentStatus.REFUNDED }

        order(orderId)!!
    }

    /** Накопленная экономия. Считается по заказам, а не отдельным счётчиком, —
     *  поэтому отменённый заказ выпадает из неё автоматически. */
    fun savings(userId: String): Pair<Int, Float> = transaction {
        val rows = Orders.selectAll().where { Orders.userId eq userId }
            .filter { it[Orders.status].countsTowardsSavings }
        rows.sumOf { it[Orders.savedMoney] } to rows.map { it[Orders.savedCo2Kg] }.sum()
    }

    /**
     * Код выдачи: шесть цифр из SecureRandom и уникальность среди активных
     * заказов заведения. Четырёхзначный код из `kotlin.random.Random`
     * предсказывался по нескольким наблюдённым и мог совпасть с чужим —
     * а по коду заведение отдаёт бокс.
     */
    private fun uniquePickupCode(merchantId: String): String {
        repeat(PICKUP_CODE_TRIES) {
            val code = numericCode(6)
            val taken = Orders
                .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
                .selectAll().where {
                    (Orders.pickupCode eq code) and
                        (Listings.merchantId eq merchantId) and
                        (Orders.status eq OrderStatus.ACTIVE)
                }
                .limit(1)
                .any()
            if (!taken) return code
        }
        // Миллион кодов на заведение с активными заказами: если десять попыток
        // подряд заняты, дело не в удаче.
        throw ApiException(500, ErrorCode.INTERNAL, "Не удалось выдать код заказа, попробуйте ещё раз")
    }

    /** Номер заказа. Раньше это были пять цифр — коллизия роняла вставку в 500. */
    private fun uniqueOrderId(): String {
        repeat(ORDER_ID_TRIES) {
            val id = "SQ-" + randomToken(8)
            if (!Orders.selectAll().where { Orders.id eq id }.limit(1).any()) return id
        }
        throw ApiException(500, ErrorCode.INTERNAL, "Не удалось создать заказ, попробуйте ещё раз")
    }

    private fun releaseBag(listingId: Long) {
        Listings.update({ (Listings.id eq listingId) and (Listings.bagsLeft less Listings.bagsTotal) }) {
            it[Listings.bagsLeft] = Listings.bagsLeft + 1
        }
    }

    private fun kaspiDeeplink(paymentId: String, amount: Int): String =
        "https://kaspi.kz/pay/sarqyt?order=$paymentId&amount=$amount"
}

internal fun ResultRow.toOrder(): Order = Order(
    id = this[Orders.id],
    listing = toListing(),
    date = DAY.format(this[Orders.createdAt]),
    status = this[Orders.status],
    pickupCode = this[Orders.pickupCode],
    pricePaid = this[Orders.pricePaid],
    savedMoney = this[Orders.savedMoney],
    savedCo2Kg = this[Orders.savedCo2Kg],
)
