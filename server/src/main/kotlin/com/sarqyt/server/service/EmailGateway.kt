package com.sarqyt.server.service

import com.sarqyt.server.Config
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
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

private val log = LoggerFactory.getLogger("Email")

/**
 * Доставка кода входа письмом через Resend.
 *
 * Пришёл на смену Telegram Gateway: тот берёт деньги вперёд и пополняется
 * только через Fragment, который в Казахстане режется провайдером. Почта
 * ничего не стоит, доходит везде и не зависит от того, есть ли у человека
 * Telegram.
 *
 * Как и с Telegram, код придумывает и проверяет [AuthService] — здесь
 * только канал. Клиент — тот же JDK HttpClient, что и у [TelegramGateway]:
 * двум запросам в минуту не нужна ни новая зависимость, ни SMTP-стек.
 */
open class EmailGateway(
    private val apiKey: String,
    /** Адрес отправителя, например `Sarqyt App <noreply@sarqytapp.com>`. */
    private val from: String,
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build(),
) {

    /** Что вышло из попытки доставить письмо. */
    sealed interface Outcome {
        data object Sent : Outcome

        /** Адреса не существует — человеку про это надо сказать прямо. */
        data class BadAddress(val reason: String) : Outcome

        /** Сломался провайдер или сеть: вина не пользователя. */
        data class Failed(val reason: String) : Outcome
    }

    open fun send(email: String, code: String, ttl: Duration): Outcome {
        val body = buildJsonObject {
            put("from", JsonPrimitive(from))
            put("to", buildJsonArray { add(JsonPrimitive(email)) })
            put("subject", JsonPrimitive("$code — код входа в Sarqyt App"))
            put("text", JsonPrimitive(plainText(code, ttl)))
            put("html", JsonPrimitive(html(code, ttl)))
        }

        val request = HttpRequest.newBuilder(URI.create(ENDPOINT))
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .timeout(Duration.ofSeconds(10))
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build()

        val response = runCatching { http.send(request, HttpResponse.BodyHandlers.ofString()) }
            .getOrElse {
                log.warn("Почтовый провайдер недоступен: {}", it.toString())
                return Outcome.Failed("NETWORK_ERROR")
            }

        if (response.statusCode() in 200..299) return Outcome.Sent

        val reason = runCatching {
            Json { ignoreUnknownKeys = true }
                .parseToJsonElement(response.body())
                .jsonObject["message"]
                ?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: "HTTP_${response.statusCode()}"

        log.warn("Письмо не принято ({}): {}", response.statusCode(), reason)
        // 422 у Resend — это разбор адреса: он кривой, и повтор не поможет.
        // Остальное (401 с ключом, 429 с квотой, 5xx) — наша сторона.
        return if (response.statusCode() == 422) Outcome.BadAddress(reason) else Outcome.Failed(reason)
    }

    /**
     * Текстовая версия обязательна, а не «на всякий случай»: письмо только
     * с HTML заметно чаще признаётся спамом, а код входа в спаме — это
     * ровно тот отказ входа, ради ухода от которого затевался переезд.
     */
    private fun plainText(code: String, ttl: Duration): String = """
        Код входа в Sarqyt App: $code

        Он действует ${ttl.toMinutes()} минут и нужен только один раз.
        Если вход запрашивали не вы — просто удалите это письмо,
        без кода в аккаунт никто не попадёт.
    """.trimIndent()

    private fun html(code: String, ttl: Duration): String = """
        <div style="font-family:-apple-system,Segoe UI,Roboto,sans-serif;max-width:420px">
          <p style="font-size:15px;color:#111">Код входа в <b>Sarqyt App</b>:</p>
          <p style="font-size:32px;font-weight:700;letter-spacing:6px;margin:16px 0">$code</p>
          <p style="font-size:14px;color:#555">
            Действует ${ttl.toMinutes()} минут и нужен один раз.
          </p>
          <p style="font-size:13px;color:#888">
            Если вход запрашивали не вы — удалите это письмо.
            Без кода в аккаунт никто не попадёт.
          </p>
        </div>
    """.trimIndent()

    companion object {
        private const val ENDPOINT = "https://api.resend.com/emails"

        /** null — ключ не задан, почта не подключена. */
        fun fromConfig(config: Config): EmailGateway? =
            if (config.emailEnabled) EmailGateway(config.emailApiKey, config.emailFrom) else null
    }
}
