package com.sarqyt.server.service

import com.sarqyt.api.PaymentStatus
import com.sarqyt.server.ApiException
import com.sarqyt.server.db.Payments
import com.sarqyt.server.db.Users
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.slf4j.LoggerFactory
import java.time.Instant
import java.time.temporal.ChronoUnit

private val log = LoggerFactory.getLogger("KaspiShopReconciler")

/**
 * Сколько последних цифр номера сравниваем.
 *
 * Kaspi отдаёт телефон покупателя без «+7» (`7xx0xxxxxx` в примере из
 * документации), а у нас он лежит как `+7707…`. Приводить оба к «последним
 * десяти» надёжнее, чем угадывать формат: короче десяти цифр казахстанских
 * номеров не бывает, а длиннее — это код страны, который у нас и так один.
 */
private const val PHONE_TAIL = 10

/**
 * Автоподтверждение оплаты по заказам Магазина на Kaspi.kz.
 *
 * Зачем. В ручном режиме оплату подтверждает человек кнопкой в админке:
 * он видит, что деньги пришли, и закрывает платёж. Если продажа прошла
 * через Магазин, о том же самом можно спросить сам Kaspi — заказ со
 * статусом `APPROVED_BY_BANK` означает, что банк оплату провёл. Тогда
 * заказ и код выдачи появляются у покупателя сами, без человека у кассы.
 *
 * Чего этот класс не делает. Он не создаёт заказы в Магазине и не берёт
 * денег: покупатель платит внутри Kaspi. Поэтому сверка — **дополнительный**
 * источник подтверждения, а не замена ручного режима: если заведение
 * выставило счёт из Kaspi Pay, заказа в Магазине не появится, и платёж
 * закроет человек из админки, как раньше. Ни один из двух путей не мешает
 * другому — [OrderService.confirmPayment] идемпотентен.
 *
 * Сопоставление намеренно строгое: телефон **и** сумма. Совпадение только
 * по сумме закрывало бы чужой платёж на ту же цену, а только по телефону —
 * закрывало бы оплатой за один бокс заказ на три.
 */
class KaspiShopReconciler(
    private val client: KaspiShopClient,
    private val orders: OrderService,
    private val audit: PaymentAudit = PaymentAudit.NONE,
) {

    /**
     * Один круг сверки.
     *
     * @return сколько платежей закрыто — по этому числу видно в логах,
     *   работает ли связка вообще
     */
    fun reconcileOnce(): Int {
        // Смотрим ровно то окно, в котором у нас может быть живой резерв:
        // заказ, оплаченный до него, к нашим ожидающим платежам отношения
        // не имеет, а лишние страницы истории — лишние запросы к Kaspi.
        val since = Instant.now().minus(orders.paymentTtlMinutes, ChronoUnit.MINUTES)
        val paid = client.paidOrdersSince(since)
        if (paid.isEmpty()) return 0

        val pending = pendingPayments()
        if (pending.isEmpty()) return 0

        var closed = 0
        // Один заказ Магазина закрывает один наш платёж: список уже
        // закрытых копим, иначе два платежа одного человека на одну сумму
        // оба закрылись бы одной оплатой.
        val used = mutableSetOf<String>()

        for (order in paid) {
            val tail = order.customerPhone.phoneTail() ?: continue
            val match = pending.firstOrNull { candidate ->
                candidate.paymentId !in used &&
                    candidate.amount == order.totalPrice &&
                    candidate.phoneTail == tail
            }
            if (match == null) {
                // Заказ мог быть оформлен в Магазине напрямую, без нашего
                // приложения — это нормально и не ошибка.
                continue
            }

            val result = runCatching {
                orders.confirmPayment(
                    paymentId = match.paymentId,
                    kaspiId = order.code,
                    paidAmount = order.totalPrice,
                )
            }
            result.onSuccess {
                used += match.paymentId
                closed++
                audit.record(
                    PaymentEvent.WEBHOOK_RECEIVED,
                    match.paymentId,
                    "сверка с Магазином Kaspi: заказ ${order.code}",
                )
                log.info("Платёж {} закрыт заказом Магазина {}", match.paymentId, order.code)
                // Принятие заказа — уже после того, как наш платёж закрыт:
                // если Kaspi не ответит, заказ у покупателя всё равно есть.
                client.acceptOrder(order.id, order.code)
            }.onFailure { e ->
                // Сюда попадает и «номер провайдера уже учтён» — то есть
                // повтор того же заказа на следующем круге. Это не сбой.
                val reason = (e as? ApiException)?.message ?: e.message
                log.warn("Заказ Магазина {} не закрыл платёж {}: {}", order.code, match.paymentId, reason)
            }
        }
        return closed
    }

    /** Ожидающие платежи с телефоном покупателя — то, с чем сверяемся. */
    private fun pendingPayments(): List<Candidate> = transaction {
        Payments
            .join(Users, JoinType.INNER, Payments.userId, Users.id)
            .selectAll()
            .where { (Payments.status eq PaymentStatus.PENDING) and Users.phone.isNotNull() }
            // Старые вперёд: у них меньше времени до снятия резерва.
            .orderBy(Payments.createdAt to SortOrder.ASC)
            .mapNotNull { row ->
                val tail = row[Users.phone]?.phoneTail() ?: return@mapNotNull null
                Candidate(
                    paymentId = row[Payments.id],
                    amount = row[Payments.amount],
                    phoneTail = tail,
                )
            }
    }

    private data class Candidate(
        val paymentId: String,
        val amount: Int,
        val phoneTail: String,
    )
}

/** Последние [PHONE_TAIL] цифр номера или null, если цифр меньше. */
internal fun String.phoneTail(): String? {
    val digits = filter(Char::isDigit)
    return if (digits.length < PHONE_TAIL) null else digits.takeLast(PHONE_TAIL)
}
