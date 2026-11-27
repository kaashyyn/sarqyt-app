package com.sarqyt.server.service

import com.sarqyt.api.ErrorCode
import com.sarqyt.api.PaymentIntent
import com.sarqyt.api.KZT
import com.sarqyt.api.PaymentProvider as ProviderId
import com.sarqyt.api.PaymentStatus
import com.sarqyt.api.PaymentStatusResponse
import com.sarqyt.api.serviceFeeFor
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
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.SqlExpressionBuilder.minus
import org.jetbrains.exposed.sql.SqlExpressionBuilder.plus
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.transactions.transaction
import org.slf4j.LoggerFactory
import com.sarqyt.server.security.numericCode
import com.sarqyt.server.security.randomToken
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

private val log = LoggerFactory.getLogger("Orders")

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
 * Столько же, но для ручного режима: счёт в Kaspi выставляет человек.
 *
 * Пять минут — сознательно короткий срок для запуска, пока заказы
 * разбирают вручную и сразу: столько бокс держится за покупателем, не
 * дожидаясь оплаты. Обратная сторона — заказ, пришедший ночью или мимо
 * человека у кассы, вернётся на витрину сам, и покупателю придётся
 * оформлять заново. Когда очередь начнут разбирать не мгновенно, срок
 * стоит вернуть к десяткам минут.
 */
private const val MANUAL_PAYMENT_TTL_MINUTES = 5L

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
class OrderService(
    private val config: Config,
    /**
     * Журнал платёжных событий. Необязателен: в юнит-тестах сервиса
     * наблюдение не поднимают, а ронять оплату из-за журнала нельзя.
     */
    private val audit: PaymentAudit = PaymentAudit.NONE,
    /**
     * Кто проводит оплату. По умолчанию выбирается по конфигурации;
     * параметром подменяется в тестах, где боевой провайдер недоступен
     * (у него нет ни договора, ни реквизитов).
     */
    private val provider: PaymentProvider = paymentProvider(config, audit),
) {

    /** Сколько бокс ждёт оплаты в текущем режиме. */
    val paymentTtlMinutes: Long
        get() = if (config.paymentsManual) MANUAL_PAYMENT_TTL_MINUTES else PAYMENT_TTL_MINUTES

    /**
     * Шаг 1: резерв бокса + создание платежа.
     *
     * @param idempotencyKey ключ повтора запроса. Приложение шлёт один и тот
     *   же ключ при ретрае на плохой сети, и второй резерв того же бокса
     *   не создаётся — возвращается уже заведённый платёж.
     */
    fun initPayment(userId: String, listingId: Long, idempotencyKey: String? = null): PaymentIntent {
        // Три фазы вместо одной транзакции, и делит их сетевой вызов.
        //
        // Создание QR — это запрос к чужому серверу на несколько секунд.
        // Внутри транзакции он держал бы соединение с базой всё это время:
        // десяток одновременных заказов в час пик выбирает весь пул, и
        // вместе с оплатой встаёт витрина, которая ни при чём.
        //
        // Поэтому: транзакция резервирует бокс и заводит платёж, дальше
        // соединение отпускается, и только потом мы идём к провайдеру.
        val prepared = reserve(userId, listingId, idempotencyKey)
        if (prepared is InitStep.Ready) return prepared.intent
        val reserved = prepared as InitStep.Reserved

        // Бокс уже снят с витрины, поэтому любой отказ ниже обязан его
        // вернуть. Раньше это делал откат транзакции; теперь — явно.
        val checkout = try {
            provider.checkout(reserved.paymentId, reserved.amount)
        } catch (e: Throwable) {
            failPayment(reserved.paymentId)
            throw e
        }

        // Ручной счёт выставляют на номер, и без номера он не выставится.
        // Проверка здесь, а не при резерве: когда работает QR, номер не
        // нужен вовсе, и спрашивать его у всех ради запасного пути значит
        // ставить лишний экран между человеком и оплатой.
        if (checkout.manual && reserved.invoicePhone.isBlank()) {
            failPayment(reserved.paymentId)
            throw ApiException(
                400,
                ErrorCode.PHONE_REQUIRED,
                "Добавьте номер телефона — на него придёт счёт в Kaspi",
            )
        }

        // Срок резерва: сколько назначил провайдер, а если не назначил —
        // сколько принято в этом режиме. У QR срок ставит Kaspi, и он
        // не обязан совпадать с нашей константой.
        val expiresAt = checkout.expiresAt
            ?: Instant.now().plus(checkoutTtlMinutes(checkout), ChronoUnit.MINUTES)

        transaction {
            Payments.update({ Payments.id eq reserved.paymentId }) {
                // Провайдер записывается по факту, а не по настройке:
                // при отказе шлюза платёж действительно ручной, и в
                // отчётах он должен выглядеть ручным.
                it[Payments.provider] = checkout.provider
                it[checkoutUrl] = checkout.url.takeIf(String::isNotBlank)
                it[providerPaymentId] = checkout.providerRef.takeIf(String::isNotBlank)
                it[Payments.expiresAt] = expiresAt
            }
        }
        if (checkout.url.isNotBlank()) {
            audit.record(PaymentEvent.REDIRECT_CREATED, reserved.paymentId, "провайдер ${checkout.provider}")
        }

        return PaymentIntent(
            paymentId = reserved.paymentId,
            amount = reserved.amount,
            kaspiUrl = checkout.url,
            simulated = checkout.simulated,
            manual = checkout.manual,
            invoicePhone = if (checkout.manual) reserved.invoicePhone else "",
            expiresInMinutes = minutesUntil(expiresAt),
            provider = checkout.provider,
            currency = KZT,
        )
    }

    /** Чем кончилась первая фаза: платёж заведён или это был повтор. */
    private sealed interface InitStep {
        /** Повтор запроса — отвечаем тем, что уже есть. */
        data class Ready(val intent: PaymentIntent) : InitStep

        /** Бокс снят с витрины, платёж заведён, ссылки ещё нет. */
        data class Reserved(val paymentId: String, val amount: Int, val invoicePhone: String) : InitStep
    }

    /** Фаза 1: всё, что делается в базе до похода к провайдеру. */
    private fun reserve(userId: String, listingId: Long, idempotencyKey: String?): InitStep = transaction {
        // Номер, на который выставят ручной счёт.
        //
        // Считается до проверки повтора, а не после: ответ на ретрай уходил
        // с пустым invoicePhone, и приложение после переподключения
        // перестраивало экран без номера, на который придёт счёт.
        val invoicePhone = if (config.paymentsManual) {
            Users.selectAll().where { Users.id eq userId }.limit(1)
                .firstOrNull()?.get(Users.phone)
                ?.takeIf { phone -> phone.isNotBlank() && !phone.startsWith("deleted:") }
                .orEmpty()
        } else {
            ""
        }

        // Когда ручной счёт — единственный способ, номера требуем сразу:
        // отказать до резерва дешевле, чем снять бокс с витрины и вернуть
        // его через строчку. С включённым QR так нельзя — там ручной счёт
        // лишь запасной путь, и до ответа шлюза неизвестно, нужен ли номер.
        if (config.paymentsManual && !config.ipayEnabled && invoicePhone.isBlank()) {
            throw ApiException(
                400,
                ErrorCode.PHONE_REQUIRED,
                "Добавьте номер телефона — на него придёт счёт в Kaspi",
            )
        }

        // Повтор того же запроса. Проверяется до резерва: иначе ретрай
        // съедал второй бокс, а первый висел до истечения TTL.
        if (!idempotencyKey.isNullOrBlank()) {
            val existing = Payments.selectAll()
                .where { (Payments.idempotencyKey eq idempotencyKey) and (Payments.userId eq userId) }
                .limit(1)
                .firstOrNull()
            if (existing != null) {
                audit.record(PaymentEvent.DUPLICATE_EVENT, existing[Payments.id], "повтор initPayment по ключу")
                return@transaction InitStep.Ready(existing.toIntent(invoicePhone))
            }
        }

        val merchantId = Listings.selectAll().where { Listings.id eq listingId }
            .limit(1).firstOrNull()?.get(Listings.merchantId)
            ?: throw ApiException(404, ErrorCode.LISTING_NOT_FOUND, "Такого предложения больше нет")
        // Lock in the same order as merchant publishing: merchant, then listing.
        // Disabling a venue or withdrawing a listing cannot race the reserve.
        val merchant = Merchants.selectAll().where { Merchants.id eq merchantId }
            .forUpdate().firstOrNull()
            ?.takeIf { it[Merchants.active] }
            ?: throw ApiException(404, ErrorCode.LISTING_NOT_FOUND, "Такого предложения больше нет")
        val row = Listings.selectAll()
            .where { (Listings.id eq listingId) and (Listings.active eq true) }
            .forUpdate()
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
        val reserved = Listings.update({ (Listings.id eq listingId) and (Listings.active eq true) and (Listings.bagsLeft greater 0) }) {
            it[Listings.bagsLeft] = Listings.bagsLeft - 1
        }
        if (reserved == 0) {
            throw ApiException(409, ErrorCode.SOLD_OUT, "Последний бокс только что забрали")
        }

        val paymentId = UUID.randomUUID().toString()
        // Покупатель платит цену бокса плюс сервисный сбор Sarqyt App.
        // Заведению уходит цена целиком, сбор — наш заработок.
        val amount = row[Listings.price] + serviceFeeFor(row[Listings.price], merchant[Merchants.serviceFee])
        val providerId = provider.id
        Payments.insert {
            it[id] = paymentId
            it[Payments.userId] = userId
            it[Payments.listingId] = listingId
            it[Payments.amount] = amount
            it[Payments.serviceFee] = amount - row[Listings.price]
            it[currency] = KZT
            it[Payments.provider] = providerId
            it[Payments.idempotencyKey] = idempotencyKey?.takeIf(String::isNotBlank)
            it[status] = PaymentStatus.PENDING
            it[createdAt] = Instant.now()
        }
        audit.record(PaymentEvent.CREATED, paymentId, "сумма $amount $KZT, провайдер $providerId")

        InitStep.Reserved(paymentId = paymentId, amount = amount, invoicePhone = invoicePhone)
    }

    /**
     * Ответ по уже существующему платежу — для повторов запроса.
     *
     * Ссылка берётся из платежа, а не создаётся заново. Раньше здесь
     * вызывался `provider.checkout()`, и с QR это означало бы новый счёт
     * в Kaspi на каждый ретрай с плохой сети: несколько живых QR на один
     * бокс и съеденный лимит платежей по тарифу.
     */
    private fun ResultRow.toIntent(invoicePhone: String): PaymentIntent {
        val url = this[Payments.checkoutUrl].orEmpty()
        // Ссылки нет и платёж не симулированный — значит, счёт выставляет
        // человек. Другого способа заплатить у этого платежа не появится.
        val manual = url.isBlank() && !config.paymentsSimulated
        return PaymentIntent(
            paymentId = this[Payments.id],
            amount = this[Payments.amount],
            kaspiUrl = url,
            simulated = config.paymentsSimulated,
            manual = manual,
            invoicePhone = if (manual) invoicePhone else "",
            // Срок считается от конца резерва, а не выдаётся полным: ретрай
            // на десятой минуте не продлевает резерв бокса, и клиент не должен
            // обещать человеку больше времени, чем тот на самом деле имеет.
            expiresInMinutes = minutesUntil(this.expiryOrDefault()),
            provider = this[Payments.provider],
            currency = this[Payments.currency],
        )
    }

    /**
     * Когда истекает резерв под этим платежом.
     *
     * У платежей, заведённых до появления колонки `expires_at`, её нет —
     * для них срок по-прежнему отсчитывается от создания. Отдельная
     * миграция ради нескольких живых строк не нужна: они истекут сами
     * в течение получаса после выкатки.
     */
    private fun ResultRow.expiryOrDefault(): Instant =
        this[Payments.expiresAt]
            ?: this[Payments.createdAt].plus(paymentTtlMinutes, ChronoUnit.MINUTES)

    /**
     * Сколько минут осталось до [moment]; в прошлом — ноль.
     *
     * Округление вверх, а не вниз. Отсчёт начинается на доли секунды
     * позже, чем назначен срок, и целочисленное деление превращало
     * честные «пять минут» в «четыре» прямо на экране оплаты.
     */
    private fun minutesUntil(moment: Instant): Int {
        val seconds = ChronoUnit.SECONDS.between(Instant.now(), moment)
        return if (seconds <= 0) 0 else ((seconds + 59) / 60).toInt()
    }

    /**
     * Сколько живёт резерв, если провайдер сам срока не назначил.
     *
     * Ручному счёту дают меньше: за ним стоит человек у кассы, и пока он
     * не выставит счёт, бокс лежит без движения. У автоматической оплаты
     * всё это время тратит сам покупатель, и торопить его незачем.
     */
    private fun checkoutTtlMinutes(checkout: Checkout): Long =
        if (checkout.manual) MANUAL_PAYMENT_TTL_MINUTES else PAYMENT_TTL_MINUTES

    /**
     * Шаг 2: подтверждение оплаты. Вызывается вебхуком Kaspi, а в
     * симулированном режиме — сразу после init.
     *
     * Идемпотентно: повторный вебхук по тому же платежу вернёт уже
     * созданный заказ, а не создаст второй (BACKEND_TZ.md §5).
     */
    fun confirmPayment(
        paymentId: String,
        kaspiId: String? = null,
        paidAmount: Int? = null,
        /** Валюта из уведомления провайдера. null — провайдер её не прислал. */
        paidCurrency: String? = null,
    ): Order = try {
        confirmPaymentTx(paymentId, kaspiId, paidAmount, paidCurrency)
    } catch (late: LatePaymentException) {
        // Тревога — отдельной транзакцией: основная откатывается вместе
        // с исключением и забрала бы запись о тревоге с собой. Повторный
        // вебхук по тому же платежу упрётся в уникальный индекс — это
        // и нужно, одного сообщения достаточно.
        runCatching {
            transaction {
                queueTelegramAlert(config, "late-paid:${late.paymentId}", buildString {
                    appendLine("⚠️ Оплата после отмены резерва — нужен возврат")
                    appendLine("Платёж: ${late.paymentId}")
                    appendLine("Сумма: ${late.amount} ₸")
                    late.providerRef?.let { appendLine("Номер у провайдера: $it") }
                    append("Заказ не создан: бокс уже вернулся на витрину.")
                })
            }
        }.onFailure { e -> log.warn("Не удалось поставить тревогу о поздней оплате {}: {}", late.paymentId, e.message) }
        throw ApiException(409, ErrorCode.PAYMENT_FAILED, "Платёж уже закрыт")
    }

    private fun confirmPaymentTx(
        paymentId: String,
        kaspiId: String?,
        paidAmount: Int?,
        paidCurrency: String?,
    ): Order = transaction {
        val payment = Payments.selectAll().where { Payments.id eq paymentId }.limit(1).firstOrNull()
            ?: run {
                audit.record(PaymentEvent.WEBHOOK_REJECTED, paymentId, "платёж не найден")
                throw ApiException(404, ErrorCode.PAYMENT_FAILED, "Платёж не найден")
            }

        if (payment[Payments.status] == PaymentStatus.SUCCESS) {
            val existing = payment[Payments.orderId]
            if (existing != null) {
                // Повторная доставка того же события. Не ошибка: провайдер
                // обязан повторять вебхук, пока не получит 200.
                audit.record(PaymentEvent.DUPLICATE_EVENT, paymentId, "платёж уже подтверждён")
                return@transaction order(existing)!!
            }
        }

        // Сумму из вебхука сверяем с той, на которую заводили платёж:
        // иначе бокс за 3000 ₸ закрывается переводом на 1 ₸.
        if (paidAmount != null && paidAmount != payment[Payments.amount]) {
            audit.record(
                PaymentEvent.AMOUNT_MISMATCH,
                paymentId,
                "ожидали ${payment[Payments.amount]}, пришло $paidAmount",
            )
            throw ApiException(
                400,
                ErrorCode.PAYMENT_FAILED,
                "Сумма оплаты не совпадает с суммой заказа",
            )
        }

        // Валюта — такая же обязательная сверка, как сумма: «1550» в другой
        // валюте закрывает заказ на 1550 ₸ по курсу, который никто не считал.
        if (paidCurrency != null && !paidCurrency.equals(payment[Payments.currency], ignoreCase = true)) {
            audit.record(
                PaymentEvent.AMOUNT_MISMATCH,
                paymentId,
                "валюта: ожидали ${payment[Payments.currency]}, пришло $paidCurrency",
            )
            throw ApiException(
                400,
                ErrorCode.PAYMENT_FAILED,
                "Валюта оплаты не совпадает с валютой заказа",
            )
        }

        // Номер платежа провайдера, уже закреплённый за другим нашим
        // платежом, — это либо повтор чужого события, либо подделка.
        // База такое не пропустит (уникальный индекс), но упасть с 500
        // на вставке заказа хуже, чем отказать осмысленно.
        if (kaspiId != null) {
            val takenBy = Payments.selectAll()
                .where {
                    (Payments.providerPaymentId eq kaspiId) and
                        (Payments.provider eq payment[Payments.provider]) and
                        (Payments.id neq paymentId)
                }
                .limit(1)
                .firstOrNull()
            if (takenBy != null) {
                audit.record(
                    PaymentEvent.WEBHOOK_REJECTED,
                    paymentId,
                    "номер провайдера уже закреплён за другим платежом",
                )
                throw ApiException(409, ErrorCode.PAYMENT_FAILED, "Платёж провайдера уже учтён")
            }
        }

        if (payment[Payments.status] == PaymentStatus.REFUNDED ||
            payment[Payments.status] == PaymentStatus.FAILED
        ) {
            // Деньги пришли по платежу, резерв которого уже сняли: человек
            // отменил оплату или вышел срок, а QR в Kaspi ещё жил. Заказа
            // не будет, но и молчать нельзя — деньги надо вернуть руками.
            audit.record(PaymentEvent.WEBHOOK_REJECTED, paymentId, "оплата пришла после снятия резерва")
            throw LatePaymentException(
                paymentId = paymentId,
                amount = payment[Payments.amount],
                providerRef = kaspiId,
            )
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
            // Записываем посчитанную цену за сервис, а не постоянную часть
            // из карточки заведения: в выплатах и в отчётах должно стоять
            // то, что человек заплатил на самом деле.
            it[Orders.serviceFee] = payment[Payments.serviceFee]
                ?: (payment[Payments.amount] - row[Listings.price]).coerceAtLeast(0)
            // Экономия считается от того, что человек заплатил на самом
            // деле — вместе со сбором, а не от одной цены бокса.
            it[savedMoney] = (listing.oldPrice - payment[Payments.amount]).coerceAtLeast(0)
            it[savedCo2Kg] = config.orderSavedCo2Kg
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
            it[providerPaymentId] = kaspiId
            it[confirmedAt] = now
        }
        if (claimed == 0) {
            // Платёж закрыли между нашим SELECT и этой строкой. Свой заказ
            // откатываем и отдаём тот, что создал победивший вызов.
            Orders.deleteWhere { Orders.id eq orderId }
            val winner = Payments.selectAll().where { Payments.id eq paymentId }.limit(1).first()
            return@transaction winner[Payments.orderId]?.let { order(it) }
                // Победила отмена: деньги пришли, а резерв сняли мгновением
                // раньше. Тот же случай, что поздняя оплата выше.
                ?: throw LatePaymentException(paymentId, payment[Payments.amount], kaspiId)
        }

        audit.record(PaymentEvent.SUCCEEDED, paymentId, "заказ $orderId, сумма ${payment[Payments.amount]}")
        queueTelegramAlert(config, "paid:$orderId", buildString {
            appendLine("✅ Заказ оплачен")
            appendLine("Заведение: ${listing.name}")
            appendLine("Заказ: $orderId")
            appendLine("Оплачено: ${payment[Payments.amount]} ₸")
            // Номер операции Kaspi — по нему оплата находится в Kaspi Pay:
            // имени и телефона плательщика шлюз не отдаёт.
            kaspiId?.takeIf { it.isNotBlank() && it.all(Char::isDigit) }?.let { appendLine("Операция Kaspi: $it") }
            append("Выдача: ${listing.pickupTime}")
        })
        order(orderId)!!
    }

    /**
     * Возврат боксов по платежам, за которые никто не заплатил.
     *
     * Вызывается по расписанию из [com.sarqyt.server.module]. Без него
     * единственным способом вернуть бокс на витрину был вебхук Kaspi —
     * то есть закрытое окно оплаты стоило заведению бокса навсегда.
     */
    fun releaseStalePayments(): Int {
        val now = Instant.now()
        val legacyDeadline = now.minus(paymentTtlMinutes, ChronoUnit.MINUTES)

        // Выборка отдельной транзакцией: ниже идут запросы к провайдеру,
        // и держать под них соединение с базой незачем.
        val stale = transaction {
            Payments.selectAll()
                .where {
                    (Payments.status eq PaymentStatus.PENDING) and
                        (
                            (Payments.expiresAt.isNotNull() and (Payments.expiresAt less now)) or
                                (Payments.expiresAt.isNull() and (Payments.createdAt less legacyDeadline))
                            )
                }
                .map { StalePayment(it[Payments.id], it[Payments.listingId], it[Payments.providerPaymentId]) }
        }

        val released = stale.count { (paymentId, listingId, providerRef) ->
            // Прежде чем отобрать бокс — спросить провайдера, не заплатил ли
            // человек на самом деле.
            //
            // Вебхук доставляется с тремя попытками и потом сдаётся. Если все
            // три пришлись на передеплой, деньги списаны, а заказа нет — это
            // худший исход из возможных, и стоит он одного запроса. Тот же
            // запрос закрывает и обычную гонку: покупатель платит на последней
            // секунде, вебхук ещё в пути, а таймер уже сработал.
            if (providerRef != null && provider.paymentStatus(providerRef) == ProviderPaymentStatus.PAID) {
                audit.record(PaymentEvent.SUCCEEDED, paymentId, "оплата найдена опросом провайдера")
                // Падение здесь не должно ронять остальную уборку: платёж
                // остаётся PENDING и попадёт в следующий круг.
                runCatching { confirmPayment(paymentId, kaspiId = providerRef) }
                    .onFailure { e -> log.warn("Не удалось закрыть платёж {} по опросу: {}", paymentId, e.message) }
                return@count false
            }

            transaction {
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
        return released + releaseAbandonedQr(now, legacyDeadline)
    }

    /**
     * Возврат боксов по живым QR, от которых уже отказались.
     *
     * Срок QR назначает Kaspi, и он бывает долгим. Человек нажал «Оплатить»,
     * передумал, отменил в Kaspi — а бокс до конца срока пропадал с витрины
     * для всех, включая его самого. Статус у провайдера финальный раньше
     * срока, поэтому спрашиваем его, не дожидаясь таймера. Заодно ловим
     * оплату с потерянным вебхуком.
     *
     * @return сколько боксов вернули
     */
    private fun releaseAbandonedQr(now: Instant, legacyDeadline: Instant): Int {
        val live = transaction {
            Payments.selectAll()
                .where {
                    (Payments.status eq PaymentStatus.PENDING) and
                        Payments.providerPaymentId.isNotNull() and
                        (
                            (Payments.expiresAt.isNotNull() and (Payments.expiresAt greaterEq now)) or
                                (Payments.expiresAt.isNull() and (Payments.createdAt greaterEq legacyDeadline))
                            )
                }
                .map { it[Payments.id] to it[Payments.providerPaymentId]!! }
        }
        return live.count { (paymentId, providerRef) ->
            when (provider.paymentStatus(providerRef)) {
                ProviderPaymentStatus.PAID -> {
                    runCatching { confirmPayment(paymentId, kaspiId = providerRef) }
                        .onFailure { e -> log.warn("Не удалось закрыть платёж {} по опросу: {}", paymentId, e.message) }
                    false
                }
                ProviderPaymentStatus.LOST -> failPayment(paymentId)
                ProviderPaymentStatus.PENDING, null -> false
            }
        }
    }

    /** Платёж с истёкшим резервом — то, что нужно фоновой уборке. */
    private data class StalePayment(
        val paymentId: String,
        val listingId: Long,
        /** Номер у провайдера; null — спрашивать не у кого (ручной счёт). */
        val providerRef: String?,
    )

    /**
     * Наш платёж по номеру операции на стороне провайдера.
     *
     * Нужен вебхуку QR-оплаты: шлюз знает только свой номер операции —
     * поля, куда можно было бы вписать наш идентификатор, у QR нет.
     * Поэтому связка держится на том, что номер операции сохраняется
     * в платёж сразу при создании ссылки, до того как её увидит покупатель.
     *
     * Провайдер входит в условие: пара «провайдер + его номер» уникальна,
     * одно поле — нет, и два шлюза вправе выдать одинаковый номер.
     */
    fun paymentIdByProviderRef(providerId: ProviderId, ref: String): String? = transaction {
        Payments.selectAll()
            .where { (Payments.provider eq providerId) and (Payments.providerPaymentId eq ref) }
            .limit(1)
            .firstOrNull()
            ?.get(Payments.id)
    }

    /** Платёж не прошёл — возвращаем зарезервированный бокс на витрину. */
    /** @return true, если этот вызов закрыл платёж и вернул бокс */
    fun failPayment(paymentId: String): Boolean = transaction {
        val payment = Payments.selectAll().where { Payments.id eq paymentId }.limit(1).firstOrNull()
            ?: return@transaction false

        // Статус — в условии UPDATE, а не только в проверке выше: вебхук
        // и фоновая уборка приходят по одному платежу одновременно, и
        // проверка «сначала SELECT, потом UPDATE» возвращала бокс дважды.
        val closed = Payments.update({
            (Payments.id eq paymentId) and (Payments.status eq PaymentStatus.PENDING)
        }) {
            it[status] = PaymentStatus.FAILED
        }
        if (closed == 0) return@transaction false

        releaseBag(payment[Payments.listingId])
        audit.record(PaymentEvent.FAILED, paymentId, "провайдер сообщил об отказе")
        true
    }

    /**
     * Покупатель отказался платить — бокс возвращается на витрину сразу.
     *
     * Без этого единственным способом вернуть бокс было истечение резерва:
     * человек закрывал окно Kaspi, ничего не платил, а витрина ещё
     * пятнадцать минут показывала на бокс меньше. Заведению это стоило
     * продаж, а покупателю — доверия: на экране «Осталось 14» там, где
     * лежит пятнадцать.
     *
     * Владелец платежа обязателен: иначе чужой отказ отменял бы уже
     * оформленный чужой резерв по одному идентификатору.
     *
     * @return true, если резерв действительно сняли этим вызовом
     */
    fun cancelPayment(userId: String, paymentId: String): Boolean {
        // Сначала спросить провайдера. Человек мог заплатить в Kaspi и
        // вернуться нажать «Отменить», пока вебхук ещё в пути: снятый
        // в этот момент резерв означал бы списанные деньги без заказа.
        val providerRef = transaction {
            val row = Payments.selectAll()
                .where { (Payments.id eq paymentId) and (Payments.userId eq userId) }
                .limit(1)
                .firstOrNull()
                ?: throw ApiException(404, ErrorCode.PAYMENT_FAILED, "Платёж не найден")
            row[Payments.providerPaymentId].takeIf { row[Payments.status] == PaymentStatus.PENDING }
        }
        if (providerRef != null && provider.paymentStatus(providerRef) == ProviderPaymentStatus.PAID) {
            runCatching { confirmPayment(paymentId, kaspiId = providerRef) }
                .onFailure { e -> log.warn("Не удалось закрыть оплаченный платёж {} при отмене: {}", paymentId, e.message) }
            return false
        }
        return cancelPaymentTx(userId, paymentId)
    }

    private fun cancelPaymentTx(userId: String, paymentId: String): Boolean = transaction {
        val payment = Payments.selectAll()
            .where { (Payments.id eq paymentId) and (Payments.userId eq userId) }
            .limit(1)
            .firstOrNull()
            ?: throw ApiException(404, ErrorCode.PAYMENT_FAILED, "Платёж не найден")

        // Оплаченный платёж отменять нечего: деньги уже списаны, заказ
        // создан, и возврат бокса тут отдал бы чужой оплаченный бокс
        // следующему покупателю. Отвечаем «уже поздно», а не ошибкой:
        // это обычный исход гонки «нажал отмену, пока шёл вебхук».
        val closed = Payments.update({
            (Payments.id eq paymentId) and (Payments.status eq PaymentStatus.PENDING)
        }) {
            it[status] = PaymentStatus.FAILED
        }
        if (closed == 0) return@transaction false

        releaseBag(payment[Payments.listingId])
        audit.record(PaymentEvent.FAILED, paymentId, "покупатель отказался от оплаты")
        true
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

    /**
     * Полный ответ о платеже для владельца: статус, сумма, валюта, заказ.
     *
     * Сумма берётся из базы, а не из запроса — клиенту нечего показывать
     * из своих данных, и подменять её на экране «проверяем оплату» нечем.
     */
    fun paymentView(userId: String, paymentId: String): PaymentStatusResponse {
        val pending = transaction {
            Payments.selectAll()
                .where { (Payments.id eq paymentId) and (Payments.userId eq userId) }
                .limit(1)
                .firstOrNull()
                ?.let { payment ->
                    if (payment[Payments.status] == PaymentStatus.PENDING) {
                        payment[Payments.providerPaymentId]
                    } else null
                }
                ?: run {
                    val exists = Payments.selectAll()
                        .where { (Payments.id eq paymentId) and (Payments.userId eq userId) }
                        .limit(1)
                        .any()
                    if (!exists) throw ApiException(404, ErrorCode.PAYMENT_FAILED, "Платёж не найден")
                    null
                }
        }

        // Вебхук — быстрый путь, но не единственный источник истины. Если
        // шлюз прислал новый/неожиданный формат либо исчерпал повторы во
        // время передеплоя, клиент всё равно опрашивает этот endpoint.
        // Сверяем PENDING напрямую с провайдером, чтобы оплаченные деньги
        // никогда не оставались без заказа.
        if (pending != null) {
            when (provider.paymentStatus(pending)) {
                ProviderPaymentStatus.PAID -> confirmPayment(paymentId, kaspiId = pending)
                ProviderPaymentStatus.LOST -> failPayment(paymentId)
                ProviderPaymentStatus.PENDING, null -> Unit
            }
        }

        return transaction {
            val payment = Payments.selectAll()
                .where { (Payments.id eq paymentId) and (Payments.userId eq userId) }
                .limit(1)
                .firstOrNull()
                ?: throw ApiException(404, ErrorCode.PAYMENT_FAILED, "Платёж не найден")

            PaymentStatusResponse(
                paymentId = paymentId,
                status = payment[Payments.status],
                order = payment[Payments.orderId]?.let { order(it) },
                amount = payment[Payments.amount],
                currency = payment[Payments.currency],
                provider = payment[Payments.provider],
            )
        }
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
        audit.record(PaymentEvent.REFUNDED, orderId, "отмена заказа покупателем")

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

}

/**
 * Оплата пришла по уже закрытому платежу.
 *
 * Внутреннее исключение [OrderService.confirmPayment]: наружу уходит
 * обычный 409, а это нужно, чтобы тревога о возврате денег пережила
 * откат транзакции подтверждения.
 */
private class LatePaymentException(
    val paymentId: String,
    val amount: Int,
    val providerRef: String?,
) : RuntimeException("оплата после снятия резерва")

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
