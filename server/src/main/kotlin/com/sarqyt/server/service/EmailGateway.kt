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
        return post(body)
    }

    /**
     * Обычное письмо: договор готов, договор подписан.
     *
     * Только текст, без вёрстки: к такому письму человек возвращается
     * через полгода, когда ищет, что и когда он подписал, — и читать он
     * будет содержание, а не оформление. Заодно текстовое письмо реже
     * попадает в спам, а спам здесь означает «партнёр не узнал, что
     * договор его ждёт».
     */
    open fun letter(to: String, subject: String, text: String): Outcome {
        val body = buildJsonObject {
            put("from", JsonPrimitive(from))
            put("to", buildJsonArray { add(JsonPrimitive(to)) })
            put("subject", JsonPrimitive(subject))
            put("text", JsonPrimitive(text))
        }
        return post(body)
    }

    private fun post(body: kotlinx.serialization.json.JsonObject): Outcome {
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

        Если вход запрашивали не вы — просто удалите это письмо.
        Без кода в аккаунт никто не попадёт, и делать больше ничего не нужно.

        —
        Sarqyt App · спаси еду рядом с тобой
        https://sarqytapp.com
        Это письмо отправлено автоматически, отвечать на него не нужно.
    """.trimIndent()

    /**
     * Вёрстка письма — таблицами и инлайн-стилями.
     *
     * Не потому что «так принято», а потому что Outlook рисует HTML движком
     * Word: флексбокс, grid и внешние стили он игнорирует, и красивая
     * вёрстка разъезжается в столбик именно там, где сидит половина
     * заведений. Ширина 480px — чтобы на телефоне не было горизонтальной
     * прокрутки без media-запросов, которые доходят тоже не везде.
     *
     * Картинок нет ни одной: почтовые клиенты по умолчанию их не грузят,
     * и логотипом-картинкой письмо с кодом превращается в пустой лист
     * с пометкой «показать изображения». Логотип набран текстом.
     */
    private fun html(code: String, ttl: Duration): String {
        val minutes = ttl.toMinutes()
        return """
<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="color-scheme" content="light dark">
<title>Код входа в Sarqyt App</title>
<style>
  /* Тёмная тема — Apple Mail, iOS, Outlook.com. Там, где не поддержана,
     письмо остаётся светлым: инлайн-стили ниже задают его целиком. */
  @media (prefers-color-scheme: dark) {
    .sq-page { background:#07100D !important; }
    .sq-card { background:#0E1A16 !important; border-color:#1E3A32 !important; }
    .sq-title { color:#F1F5F4 !important; }
    .sq-muted { color:#8FA69C !important; }
    .sq-code-panel { background:#0A2620 !important; border-color:#10B981 !important; }
    .sq-code { color:#6EE7B7 !important; }
    .sq-rule { background:#1E3A32 !important; }
    .sq-foot { background:#0A1512 !important; }
  }
  @media (max-width:520px) {
    .sq-pad { padding-left:22px !important; padding-right:22px !important; }
    .sq-code { font-size:30px !important; letter-spacing:7px !important; }
  }
</style>
</head>
<body class="sq-page" style="margin:0;padding:0;background:#F6F9F7;">
<!-- Текст превью в списке писем. Иначе туда попадает начало вёрстки
     или сам код — код в заголовке списка виден любому, кто заглянет
     через плечо в общественном транспорте. -->
<div style="display:none;max-height:0;overflow:hidden;opacity:0;">
  Код действует $minutes минут. Если вход запрашивали не вы — удалите письмо.
</div>

<table role="presentation" class="sq-page" width="100%" cellpadding="0" cellspacing="0" border="0" style="background:#F6F9F7;padding:32px 12px;">
  <tr>
    <td align="center">
      <table role="presentation" class="sq-card" width="480" cellpadding="0" cellspacing="0" border="0" style="width:100%;max-width:480px;background:#FFFFFF;border-radius:20px;overflow:hidden;border:1px solid #E3EBE7;">

        <tr>
          <td style="background:#064E3B;padding:22px 30px;">
            <!-- Логотип и надпись — в одной строке таблицей, а не flex:
                 Outlook рисует письма движком Word и flex игнорирует,
                 роняя картинку и текст в столбик.

                 Плитка под логотипом белая, потому что сам знак зелёный
                 на прозрачном фоне и на тёмной шапке был бы не виден.
                 alt заполнен и стилизован: картинки в почте по умолчанию
                 не грузятся, и на месте знака должна остаться читаемая
                 надпись, а не битый квадрат. -->
            <table role="presentation" cellpadding="0" cellspacing="0" border="0">
              <tr>
                <td width="46" bgcolor="#FFFFFF" style="width:46px;background:#FFFFFF;border-radius:12px;padding:6px;" align="center" valign="middle">
                  <img src="https://sarqytapp.com/email-logo.png" width="34" height="34" alt="Sarqyt"
                       style="display:block;width:34px;height:34px;border:0;outline:none;font-family:-apple-system,'Segoe UI',Roboto,Arial,sans-serif;font-size:11px;font-weight:700;color:#064E3B;">
                </td>
                <td style="padding-left:14px;" valign="middle">
                  <div style="font-family:-apple-system,'Segoe UI',Roboto,Arial,sans-serif;font-size:20px;font-weight:800;color:#FFFFFF;letter-spacing:-0.3px;line-height:24px;">Sarqyt App</div>
                  <div style="font-family:-apple-system,'Segoe UI',Roboto,Arial,sans-serif;font-size:11px;font-weight:500;color:#6EE7B7;letter-spacing:1.3px;text-transform:uppercase;padding-top:4px;">Спаси еду рядом с тобой</div>
                </td>
              </tr>
            </table>
          </td>
        </tr>

        <tr>
          <td class="sq-pad sq-title" style="padding:34px 30px 0 30px;font-family:-apple-system,'Segoe UI',Roboto,Arial,sans-serif;font-size:20px;font-weight:700;line-height:28px;color:#0B1F19;">
            Ваш код для входа
          </td>
        </tr>

        <tr>
          <td class="sq-pad sq-muted" style="padding:8px 30px 0 30px;font-family:-apple-system,'Segoe UI',Roboto,Arial,sans-serif;font-size:15px;line-height:22px;color:#5B7268;">
            Введите его на экране входа — пароль придумывать не нужно.
          </td>
        </tr>

        <tr>
          <td align="center" style="padding:24px 30px 0 30px;">
            <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" class="sq-code-panel" style="background:#ECFDF5;border:1px solid #A7F3D0;border-radius:14px;">
              <tr>
                <td align="center" class="sq-code" style="padding:22px 16px;font-family:'SF Mono',SFMono-Regular,Menlo,Consolas,monospace;font-size:36px;font-weight:700;letter-spacing:10px;text-indent:10px;color:#064E3B;">$code</td>
              </tr>
            </table>
          </td>
        </tr>

        <tr>
          <td align="center" class="sq-muted" style="padding:14px 30px 30px 30px;font-family:-apple-system,'Segoe UI',Roboto,Arial,sans-serif;font-size:13px;line-height:20px;color:#7D9189;">
            Действует $minutes минут и срабатывает один раз
          </td>
        </tr>

        <tr>
          <td class="sq-pad" style="padding:0 30px;">
            <div class="sq-rule" style="height:1px;background:#E3EBE7;font-size:0;line-height:0;">&nbsp;</div>
          </td>
        </tr>

        <tr>
          <td class="sq-pad sq-muted" style="padding:22px 30px 30px 30px;font-family:-apple-system,'Segoe UI',Roboto,Arial,sans-serif;font-size:13px;line-height:21px;color:#5B7268;">
            <b style="color:#0B1F19;" class="sq-title">Код никому не сообщайте.</b>
            Мы не звоним и не спрашиваем его — ни в поддержке, ни в переписке.
            <br><br>
            Если вход запрашивали не вы, просто удалите письмо: без кода
            в аккаунт никто не попадёт, и делать больше ничего не нужно.
          </td>
        </tr>

        <tr>
          <td class="sq-pad sq-foot" style="background:#F3F7F5;padding:18px 30px;font-family:-apple-system,'Segoe UI',Roboto,Arial,sans-serif;font-size:12px;line-height:19px;color:#8A9E95;">
            Письмо отправлено автоматически — отвечать на него не нужно.<br>
            <a href="https://sarqytapp.com" style="color:#059669;text-decoration:none;font-weight:600;">sarqytapp.com</a>
          </td>
        </tr>

      </table>
    </td>
  </tr>
</table>
</body>
</html>
        """.trimIndent()
    }

    companion object {
        private const val ENDPOINT = "https://api.resend.com/emails"

        /** null — ключ не задан, почта не подключена. */
        fun fromConfig(config: Config): EmailGateway? =
            if (config.emailEnabled) EmailGateway(config.emailApiKey, config.emailFrom) else null
    }
}
