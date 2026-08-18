package com.sarqyt.server.service

import com.sarqyt.server.monitor.SecurityLog
import org.slf4j.LoggerFactory

/**
 * Что произошло с платежом. Имена совпадают с теми, что ищут в логах
 * при разборе спора «деньги ушли, а заказа нет».
 */
enum class PaymentEvent(val kind: String) {
    CREATED("payment_created"),
    REDIRECT_CREATED("payment_redirect_created"),
    WEBHOOK_RECEIVED("payment_webhook_received"),
    VERIFIED("payment_verified"),
    SUCCEEDED("payment_succeeded"),
    FAILED("payment_failed"),
    REFUNDED("payment_refunded"),
    WEBHOOK_REJECTED("payment_webhook_rejected"),
    AMOUNT_MISMATCH("payment_amount_mismatch"),
    DUPLICATE_EVENT("payment_duplicate_event"),

    /**
     * Основной провайдер не смог — платёж ушёл запасным путём.
     *
     * Отдельное событие, а не строчка в логе: пока QR создаётся, оно
     * не появляется вовсе, и его всплеск в админке означает, что весь
     * вечер идёт через ручные счета — то есть кончилась подписка,
     * исчерпан лимит или порвалась сессия кассы.
     */
    PROVIDER_FALLBACK("payment_provider_fallback"),
}

/**
 * Журнал платёжных событий.
 *
 * Пишет и в логи контейнера, и в кольцевой [SecurityLog] — тот виден
 * в админке с телефона, и по нему разбирают инцидент, не заходя на сервер.
 *
 * Чего здесь нет и быть не должно: токенов, заголовков авторизации,
 * секретов подписи, тел вебхуков целиком. В журнал идут только наш
 * идентификатор платежа и короткая причина — их достаточно, чтобы
 * поднять историю в базе, и недостаточно, чтобы что-то подделать.
 */
class PaymentAudit(private val security: SecurityLog?) {

    fun record(event: PaymentEvent, paymentId: String, detail: String = "", ip: String = "") {
        // Идентификатор платежа — UUID, сам по себе не секрет: по нему
        // ничего нельзя подтвердить без подписи провайдера.
        log.info("{} payment={} {}", event.kind, paymentId, detail)
        security?.record(event.kind, ip, PATH, "payment=$paymentId $detail".trim())
    }

    companion object {
        private val log = LoggerFactory.getLogger("PaymentAudit")

        /** Путь в журнале: конкретный адрес вебхука тут ничего не добавляет. */
        private const val PATH = "payments"

        /** Заглушка для тестов сервиса, где наблюдение не поднимается. */
        val NONE = PaymentAudit(null)
    }
}
