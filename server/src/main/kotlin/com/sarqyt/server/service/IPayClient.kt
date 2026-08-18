package com.sarqyt.server.service

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.slf4j.LoggerFactory
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

private val log = LoggerFactory.getLogger("IPay")

/** Чем закончилась попытка создать QR-оплату. */
sealed interface QrCreation {

    /**
     * QR создан. [payUrl] — ссылка `pay.kaspi.kz/pay/…`, по которой
     * покупатель платит сам; её и открывает клиент.
     */
    data class Created(
        val operationId: String,
        val payUrl: String,
        /** Когда QR перестанет действовать. null — шлюз срока не прислал. */
        val expiresAt: Instant?,
    ) : QrCreation

    /**
     * QR создать не удалось. Не ошибка приложения и не повод отменять
     * заказ: вызывающий переключается на ручной счёт.
     *
     * @param code стабильный код из ответа шлюза либо наш псевдокод
     *   для случаев, когда ответа не было вовсе
     */
    data class Unavailable(val code: String, val detail: String) : QrCreation
}

/** Чем закончился платёж на стороне шлюза. */
enum class ProviderPaymentStatus {
    /** Деньги прошли. */
    PAID,

    /** Финал не в нашу пользу: отмена, отказ, ошибка, истёкший срок. */
    LOST,

    /** Ещё не решилось — покупатель может заплатить. */
    PENDING,
}

/**
 * Клиент Integration API шлюза I-Pay (`api.ipayment.kz/int/v1`).
 *
 * ЧТО ЭТО ТАКОЕ. Не эквайринг и не партнёрство с Kaspi. Шлюз держит
 * сессию кассира Kaspi Pay и от его имени делает то же, что кассир
 * нажимал бы руками: создаёт QR на сумму и видит, что по нему заплатили.
 * Деньги идут на счёт ИП в Kaspi напрямую, шлюз их не касается.
 *
 * Отсюда — главное свойство, под которое написан весь класс: **этот
 * канал имеет право отвалиться в любой момент**, и это штатное событие,
 * а не сбой. Сессия рвётся от одного входа в Kaspi Pay с телефона кассы,
 * подписка кончается по календарю, лимит платежей — в самый занятой
 * вечер. Поэтому наружу не летят исключения: [createQr] возвращает
 * [QrCreation.Unavailable], а вызывающий переключается на ручной счёт.
 * Исключение здесь означало бы «покупатель не может оформить заказ»,
 * хотя оформить его прекрасно можно — просто другим способом.
 *
 * Клиент — тот же JDK HttpClient, что у [KaspiShopClient]: одному
 * запросу на заказ не нужна ни новая зависимость, ни отдельный пул.
 */
open class IPayClient(
    private val apiKey: String,
    /**
     * Касса проекта. Пусто — шлюз выберет единственную сам; как только
     * касс станет больше, он ответит `CASHIER_ID_REQUIRED`.
     */
    private val cashierId: String = "",
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(CONNECT_TIMEOUT_SECONDS))
        .build(),
) {

    companion object {
        const val DEFAULT_BASE_URL = "https://api.ipayment.kz/int/v1"

        /**
         * Потолок ожидания ответа.
         *
         * Короткий намеренно: за созданием QR стоит живой человек с
         * открытым экраном оплаты, а за таймаутом — рабочий запасной
         * путь. Ждать шлюз полминуты, чтобы всё равно уйти в ручной
         * режим, — значит просто заставить покупателя смотреть в спиннер.
         */
        private const val REQUEST_TIMEOUT_SECONDS = 6L
        private const val CONNECT_TIMEOUT_SECONDS = 4L

        /** Успешный `StatusCode` в ответе, проброшенном от Kaspi. */
        private const val KASPI_OK = 0

        /** Оплата прошла. */
        private const val STATUS_PROCESSED = "Processed"

        /** Промежуточные статусы: исход ещё не определён. */
        private val PENDING_STATUSES = setOf("QrTokenCreated", "Wait", "RemotePaymentCreated")

        // Псевдокоды для случаев, когда стабильного кода от шлюза нет.
        const val CODE_NETWORK = "IPAY_UNREACHABLE"
        const val CODE_MALFORMED = "IPAY_MALFORMED_RESPONSE"
        const val CODE_AMOUNT_MISMATCH = "IPAY_AMOUNT_MISMATCH"
    }

    /**
     * Создать QR на [amount] тенге.
     *
     * Координаты не передаём: они необязательны, а точка выдачи — это
     * заведение, а не сервер, и слать его координаты было бы неправдой.
     */
    open fun createQr(amount: Int): QrCreation {
        val body = buildJsonObject {
            put("amount", JsonPrimitive(amount))
            if (cashierId.isNotBlank()) put("cashier_id", JsonPrimitive(cashierId))
        }
        val request = post("$baseUrl/qr", body.toString())

        val response = runCatching { http.send(request, HttpResponse.BodyHandlers.ofString()) }
            .getOrElse { e ->
                log.warn("I-Pay недоступен при создании QR: {}", e.message)
                return QrCreation.Unavailable(CODE_NETWORK, e.message.orEmpty())
            }

        val root = parse(response.body())
            ?: return QrCreation.Unavailable(CODE_MALFORMED, "ответ не JSON, HTTP ${response.statusCode()}")

        errorCode(root)?.let { (code, message) ->
            log.warn("I-Pay отказал в создании QR: {} ({})", code, message)
            return QrCreation.Unavailable(code, message)
        }

        val data = root["Data"]?.jsonObject
        if (response.statusCode() != 200 || root["StatusCode"]?.jsonPrimitive?.intOrNull != KASPI_OK || data == null) {
            log.warn("I-Pay ответил HTTP {} без Data на создание QR", response.statusCode())
            return QrCreation.Unavailable(CODE_MALFORMED, "HTTP ${response.statusCode()}")
        }

        val operationId = data["QrOperationId"]?.jsonPrimitive?.contentOrNull
        val payUrl = data["QrToken"]?.jsonPrimitive?.contentOrNull
        if (operationId.isNullOrBlank() || payUrl.isNullOrBlank()) {
            log.warn("I-Pay вернул QR без QrOperationId/QrToken")
            return QrCreation.Unavailable(CODE_MALFORMED, "нет QrOperationId или QrToken")
        }

        // Сумма из ответа сверяется с запрошенной. Показать покупателю QR
        // на другую сумму — значит либо взять лишнее, либо закрыть заказ
        // дешевле: вебхук потом отобьёт платёж по несовпадению суммы,
        // но человек к тому моменту уже заплатит.
        val confirmed = data["Amount"]?.jsonPrimitive?.intOrNull
        if (confirmed != null && confirmed != amount) {
            log.warn("I-Pay создал QR на {} вместо {} — не показываем", confirmed, amount)
            return QrCreation.Unavailable(CODE_AMOUNT_MISMATCH, "шлюз вернул сумму $confirmed вместо $amount")
        }

        return QrCreation.Created(
            operationId = operationId,
            payUrl = payUrl,
            expiresAt = data["ExpireDate"]?.jsonPrimitive?.contentOrNull?.let(::parseExpiry),
        )
    }

    /**
     * Чем кончился платёж по [operationId].
     *
     * Нужен как страховка от потерянного вебхука. Шлюз повторяет доставку
     * трижды и сдаётся — а если все три попытки пришлись на передеплой,
     * покупатель заплатил, и заказа у него нет. Это худший из возможных
     * исходов, и одного запроса достаточно, чтобы его не допустить.
     *
     * null — спросить не удалось. Тогда решение принимается без нас;
     * выдумывать статус в этом месте нельзя, за ним стоят чужие деньги.
     */
    open fun paymentStatus(operationId: String): ProviderPaymentStatus? {
        val url = buildString {
            append("$baseUrl/qr/$operationId")
            if (cashierId.isNotBlank()) append("?cashier_id=$cashierId")
        }
        val request = HttpRequest.newBuilder()
            .uri(URI.create(url))
            .timeout(Duration.ofSeconds(REQUEST_TIMEOUT_SECONDS))
            .header("X-Api-Key", apiKey)
            .GET()
            .build()

        val response = runCatching { http.send(request, HttpResponse.BodyHandlers.ofString()) }
            .getOrElse { e ->
                log.warn("I-Pay недоступен при опросе статуса: {}", e.message)
                return null
            }

        val root = parse(response.body()) ?: return null
        if (errorCode(root) != null || response.statusCode() != 200) return null

        val status = root["Data"]?.jsonObject?.get("Status")?.jsonPrimitive?.contentOrNull ?: return null
        return when {
            status.equals(STATUS_PROCESSED, ignoreCase = true) -> ProviderPaymentStatus.PAID
            PENDING_STATUSES.any { it.equals(status, ignoreCase = true) } -> ProviderPaymentStatus.PENDING
            // Всё остальное по документации финально и не в нашу пользу:
            // CancelledByUser, NotConfirmedByUser, Error, Expired,
            // QrTokenDiscarded, RemotePaymentCanceled.
            else -> ProviderPaymentStatus.LOST
        }
    }

    private fun post(url: String, body: String): HttpRequest =
        HttpRequest.newBuilder()
            .uri(URI.create(url))
            .timeout(Duration.ofSeconds(REQUEST_TIMEOUT_SECONDS))
            .header("X-Api-Key", apiKey)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()

    private fun parse(raw: String) =
        runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()

    /**
     * Код ошибки из конверта `{"error":{"code","message"}}`.
     *
     * Ветвимся по `code`, а не по HTTP-статусу: так велит документация,
     * и так оно переживает смену статусов на их стороне.
     */
    private fun errorCode(root: kotlinx.serialization.json.JsonObject): Pair<String, String>? {
        val error = root["error"]?.jsonObject ?: return null
        val code = error["code"]?.jsonPrimitive?.contentOrNull ?: return null
        return code to (error["message"]?.jsonPrimitive?.contentOrNull.orEmpty())
    }

    /** `ExpireDate` приходит с зоной: «2026-06-11T12:00:00+05:00». */
    private fun parseExpiry(raw: String): Instant? =
        runCatching { OffsetDateTime.parse(raw).toInstant() }
            .getOrElse {
                log.warn("I-Pay прислал ExpireDate в неизвестном формате")
                null
            }

    private val json = Json { ignoreUnknownKeys = true }
}
