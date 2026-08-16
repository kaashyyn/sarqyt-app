package com.sarqyt.server.service

import com.sarqyt.server.Config
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.slf4j.LoggerFactory
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

private val log = LoggerFactory.getLogger("Telegram")

/**
 * Доставка кода входа через Telegram Gateway API.
 *
 * Код по-прежнему придумывает и проверяет [AuthService] — Telegram здесь
 * только канал доставки. Так вход не зависит от того, доживёт ли чужой
 * сервис до момента проверки, и хэш кода остаётся у нас.
 *
 * Почему не HTTP-клиент Ktor: серверу он не нужен больше нигде, а JDK
 * умеет ровно то же самое двумя запросами в минуту без новой зависимости.
 */
open class TelegramGateway(
    private val token: String,
    private val senderUsername: String,
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build(),
) {

    /** Что вышло из попытки доставить код. */
    sealed interface Outcome {
        /** Ушло. [requestId] нужен, чтобы отозвать сообщение после входа. */
        data class Sent(val requestId: String) : Outcome

        /** У номера нет Telegram — человеку про это надо сказать прямо. */
        data class NoTelegram(val reason: String) : Outcome

        /** Сломался Telegram или сеть: вина не пользователя. */
        data class Failed(val reason: String) : Outcome
    }

    /**
     * Сначала [checkSendAbility] — он бесплатен и отвечает, есть ли у номера
     * Telegram. Без него мы бы платили за каждую отправку в пустоту и не
     * могли отличить «нет Telegram» от «сервис лежит».
     */
    open fun send(phone: String, code: String, ttl: Duration): Outcome {
        val check = call(
            "checkSendAbility",
            buildJsonObject { put("phone_number", JsonPrimitive(phone)) },
        )
        val requestId = when (check) {
            is Reply.Error -> return check.toOutcome()
            is Reply.Ok -> check.result["request_id"]?.jsonPrimitive?.contentOrNull
        }

        val send = call(
            "sendVerificationMessage",
            buildJsonObject {
                put("phone_number", JsonPrimitive(phone))
                if (requestId != null) put("request_id", JsonPrimitive(requestId))
                put("code", JsonPrimitive(code))
                put("ttl", JsonPrimitive(ttl.seconds))
                if (senderUsername.isNotBlank()) put("sender_username", JsonPrimitive(senderUsername))
            },
        )
        return when (send) {
            is Reply.Error -> send.toOutcome()
            is Reply.Ok -> Outcome.Sent(
                send.result["request_id"]?.jsonPrimitive?.contentOrNull ?: requestId.orEmpty(),
            )
        }
    }

    /**
     * Отзыв сообщения после успешного входа: код уже не нужен, а в чате
     * он остаётся лежать. Ошибки глотаем — вход к этому моменту состоялся.
     */
    open fun revoke(requestId: String) {
        if (requestId.isBlank()) return
        runCatching {
            call("revokeVerificationMessage", buildJsonObject { put("request_id", JsonPrimitive(requestId)) })
        }
    }

    // ── Транспорт ────────────────────────────────────────────

    private sealed interface Reply {
        data class Ok(val result: JsonObject) : Reply
        data class Error(val code: String) : Reply
    }

    private fun call(method: String, body: JsonObject): Reply {
        val request = HttpRequest.newBuilder(URI.create("$BASE_URL/$method"))
            .header("Authorization", "Bearer $token")
            .header("Content-Type", "application/json")
            .timeout(Duration.ofSeconds(10))
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build()

        val raw = runCatching { http.send(request, HttpResponse.BodyHandlers.ofString()) }
            .getOrElse {
                log.warn("Telegram Gateway недоступен ({}): {}", method, it.toString())
                return Reply.Error("NETWORK_ERROR")
            }

        val json = runCatching { JSON.parseToJsonElement(raw.body()).jsonObject }
            .getOrElse { return Reply.Error("BAD_RESPONSE_${raw.statusCode()}") }

        if (json["ok"]?.jsonPrimitive?.booleanOrNull == true) {
            return Reply.Ok(json["result"]?.jsonObject ?: JsonObject(emptyMap()))
        }
        val error = json["error"]?.jsonPrimitive?.contentOrNull ?: "HTTP_${raw.statusCode()}"
        log.warn("Telegram Gateway отказал ({}): {}", method, error)
        return Reply.Error(error)
    }

    private fun Reply.Error.toOutcome(): Outcome =
        if (UNREACHABLE_ERRORS.any { code.startsWith(it) }) Outcome.NoTelegram(code) else Outcome.Failed(code)

    companion object {
        private const val BASE_URL = "https://gatewayapi.telegram.org"

        private val JSON = Json { ignoreUnknownKeys = true }

        /**
         * Ошибки про сам номер, а не про наш аккаунт: их видит человек,
         * и текст ему нужен человеческий, а не код Telegram.
         */
        private val UNREACHABLE_ERRORS = listOf(
            "PHONE_NUMBER_INVALID",
            "PHONE_NUMBER_NOT_FOUND",
            "PHONE_NUMBER_BANNED",
            "USER_NOT_FOUND",
        )

        /** null — токен не задан, доставки через Telegram нет. */
        fun fromConfig(config: Config): TelegramGateway? =
            if (config.telegramEnabled) TelegramGateway(config.telegramToken, config.telegramSender) else null
    }
}
