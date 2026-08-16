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
import com.sarqyt.server.db.Users
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.SqlExpressionBuilder.minus
import org.jetbrains.exposed.sql.SqlExpressionBuilder.plus
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.transactions.transaction
import com.sarqyt.server.security.numericCode
import com.sarqyt.server.security.randomToken
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

private val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy").withZone(KZ_ZONE)

private const val PICKUP_CODE_TRIES = 10
private const val ORDER_ID_TRIES = 10

/**
 * Сколько бокс ждёт оплаты, прежде чем вернуться на витрину.
 *
 * Без срока резерв был вечным: вернуть бокс мог только вебхук Kaspi, а он
 * не приходит, если человек просто закрыл окно оплаты. Один покупатель
 * обнулял остатки заведения — по запросу на каждый бокс.
 */
private const val PAYMENT_TTL_MINUTES = 15L

/**
 * Столько же, но для ручного режима: счёт в Kaspi выставляет человек,
 * и пятнадцати минут ему не хватит — заказ может прийти ночью. Час
 * позволяет разобрать очередь утром, не потеряв покупателя.
 */
private const val MANUAL_PAYMENT_TTL_MINUTES = 90L

/** Больше трёх незакрытых платежей разом не нужно и честному покупателю. */
private const val MAX_PENDING_PER_USER = 3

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

    /** Сколько бокс ждёт оплаты в текущем режиме. */
    val paymentTtlMinutes: Long
        get() = if (config.paymentsManual) MANUAL_PAYMENT_TTL_MINUTES else PAYMENT_TTL_MINUTES

    /** Шаг 1: резерв бокса + создание платежа. */
    fun initPayment(userId: String, listingId: Long): PaymentIntent = transaction {
        // В ручном режиме счёт выставляется на номер телефона. Без него
        // заказ повиснет неоплаченным, а бокс на полтора часа уйдёт
        // с витрины — поэтому спрашиваем номер до резерва, а не после.
        val invoicePhone = if (config.paymentsManual) {
            Users.selectAll().where { Users.id eq userId }.limit(1)
                .firstOrNull()?.get(Users.phone)
                ?.takeIf { phone -> phone.isNotBlank() && !phone.startsWith("deleted:") }
                ?: throw ApiException(
                    400,
                    ErrorCode.PHONE_REQUIRED,
                    "Добавьте номер телефона — на него придёт счёт в Kaspi",
                )
        } else {
            ""
        }

        val row = Listings
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .selectAll().where { Listings.id eq listingId }
            .limit(1)
            .firstOrNull()
            ?: throw ApiException(404, ErrorCode.LISTING_NOT_FOUND, "Такого предложения больше нет")

        if (row[Listings.pickupTo] <= Instant.now()) {
            throw ApiException(409, ErrorCode.PICKUP_WINDOW_PASSED, "Окно выдачи уже закрылось")
        }

        // Потолок незакрытых платежей. Без него один аккаунт разбирал весь
        // склад заведения за столько запросов, сколько там боксов: каждый
        // резервировал бокс, а платить было не обязательно.
        val pending = Payments.selectAll()
            .where { (Payments.userId eq userId) and (Payments.status eq PaymentStatus.PENDING) }
            .count()
        if (pending >= MAX_PENDING_PER_USER) {
            throw ApiException(
                429,
                ErrorCode.TOO_MANY_REQUESTS,
                "У вас есть незавершённая оплата. Закончите её или подождите $paymentTtlMinutes минут.",
            )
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
        // Покупатель платит цену бокса плюс сервисный сбор Sarqyt App.
        // Заведению уходит цена целиком, сбор — наш заработок.
        val amount = row[Listings.price] + row[Merchants.serviceFee]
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
            // Ссылки для самостоятельной оплаты в ручном режиме не бывает:
            // счёт выставляют из приложения Kaspi Pay руками.
            kaspiUrl = when {
                config.paymentsSimulated || config.paymentsManual -> ""
                else -> kaspiDeeplink(paymentId, amount)
            },
            simulated = config.paymentsSimulated,
            manual = config.paymentsManual,
            invoicePhone = invoicePhone,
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
            it[Orders.serviceFee] = row[Merchants.serviceFee]
            // Экономия считается от того, что человек заплатил на самом
            // деле — вместе со сбором, а не от одной цены бокса.
            it[savedMoney] = (listing.oldPrice - payment[Payments.amount]).coerceAtLeast(0)
            it[createdAt] = now
        }

        // Условие по статусу внутри UPDATE, а не проверка выше по коду:
        // два одновременных вебхука по одному платежу читали PENDING оба
        // и создавали два заказа на один оплаченный бокс.
        val claimed = Payments.update({
            (Payments.id eq paymentId) and (Payments.status eq PaymentStatus.PENDING)
        }) {
            it[status] = PaymentStatus.SUCCESS
            it[Payments.orderId] = orderId
            it[kaspiPaymentId] = kaspiId
            it[confirmedAt] = now
        }
        if (claimed == 0) {
            // Платёж закрыли между нашим SELECT и этой строкой. Свой заказ
            // откатываем и отдаём тот, что создал победивший вызов.
            Orders.deleteWhere { Orders.id eq orderId }
            val winner = Payments.selectAll().where { Payments.id eq paymentId }.limit(1).first()
            return@transaction winner[Payments.orderId]?.let { order(it) }
                ?: throw ApiException(409, ErrorCode.PAYMENT_FAILED, "Платёж уже закрыт")
        }

        order(orderId)!!
    }

    /**
     * Возврат боксов по платежам, за которые никто не заплатил.
     *
     * Вызывается по расписанию из [com.sarqyt.server.module]. Без него
     * единственным способом вернуть бокс на витрину был вебхук Kaspi —
     * то есть закрытое окно оплаты стоило заведению бокса навсегда.
     */
    fun releaseStalePayments(): Int = transaction {
        val deadline = Instant.now().minus(paymentTtlMinutes, ChronoUnit.MINUTES)
        val stale = Payments.selectAll()
            .where { (Payments.status eq PaymentStatus.PENDING) and (Payments.createdAt less deadline) }
            .map { it[Payments.id] to it[Payments.listingId] }

        stale.count { (paymentId, listingId) ->
            // Условие по статусу обязательно: вебхук мог подтвердить платёж
            // между выборкой выше и этой строкой, и тогда бокс уже продан.
            val updated = Payments.update({
                (Payments.id eq paymentId) and (Payments.status eq PaymentStatus.PENDING)
            }) {
                it[status] = PaymentStatus.FAILED
            }
            if (updated > 0) releaseBag(listingId)
            updated > 0
        }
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

        // Статус проверяется внутри UPDATE, а не отдельным SELECT выше.
        // Раньше выдача в кабинете и отмена с телефона читали ACTIVE обе
        // и обе писали свой статус: человек забирал бокс, получал возврат,
        // а из выплат заведения заказ пропадал.
        val closed = Orders.update({
            (Orders.id eq orderId) and
                (Orders.userId eq userId) and
                (Orders.status eq OrderStatus.ACTIVE)
        }) {
            it[status] = OrderStatus.CANCELLED
            it[closedAt] = Instant.now()
        }
        if (closed == 0) throw ApiException(409, ErrorCode.ORDER_ALREADY_CLOSED, "Заказ уже закрыт")

        releaseBag(existing[Orders.listingId])
        Payments.update({ Payments.orderId eq orderId }) { it[status] = PaymentStatus.REFUNDED }

        order(orderId)!!
    }

    /**
     * Подтверждение получения гостем: он отсканировал QR, висящий на кассе.
     *
     * Второй путь выдачи рядом с вводом кода в кабинете, а не замена ему:
     * планшет в зале есть не у всех, а наклейку печатает кто угодно.
     * Токен из QR доказывает только присутствие в заведении, поэтому
     * закрывается ровно свой заказ этого гостя — чужие по нему недостижимы.
     *
     * Когда активных заказов несколько, закрывается самый ранний по окну
     * выдачи: гость с двумя боксами забирает их подряд, и вопрос «какой
     * именно из них» у кассы не задают.
     */
    fun pickupByQr(userId: String, rawToken: String): Pair<Order, String> = transaction {
        val token = rawToken.trim().uppercase()
        val merchant = Merchants.selectAll()
            .where { (Merchants.pickupQrToken eq token) and (Merchants.active eq true) }
            .limit(1)
            .map { it[Merchants.id] to it[Merchants.name] }
            .firstOrNull()
            ?: throw ApiException(404, ErrorCode.ORDER_NOT_FOUND, "QR не распознан — попросите сотрудника показать актуальный")

        val (merchantId, merchantName) = merchant

        val row = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .selectAll().where {
                (Orders.userId eq userId) and
                    (Listings.merchantId eq merchantId) and
                    (Orders.status eq OrderStatus.ACTIVE)
            }
            .orderBy(Listings.pickupTo to SortOrder.ASC)
            .limit(1)
            .firstOrNull()
            ?: throw ApiException(
                404,
                ErrorCode.ORDER_NOT_FOUND,
                "В «$merchantName» у вас нет активного заказа",
            )

        val orderId = row[Orders.id]
        // Как в confirmPickup: статус проверяет сама СУБД внутри UPDATE —
        // между выборкой и записью заказ могли закрыть в кабинете.
        val closed = Orders.update({
            (Orders.id eq orderId) and (Orders.status eq OrderStatus.ACTIVE)
        }) {
            it[status] = OrderStatus.PICKED_UP
            it[closedAt] = Instant.now()
        }
        if (closed == 0) throw ApiException(409, ErrorCode.ORDER_ALREADY_CLOSED, "Заказ уже закрыт")

        order(orderId)!! to merchantName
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
