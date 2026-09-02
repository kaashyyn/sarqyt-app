package com.sarqyt.server.routes

import com.sarqyt.api.AttachReferralRequest
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.ReferralApi
import com.sarqyt.api.ReferralPlatform
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.security.RateLimiter
import com.sarqyt.server.security.clientIp
import com.sarqyt.server.security.qrSvg
import com.sarqyt.server.service.ReferralService
import com.sarqyt.server.service.ReferralTarget
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.head
import io.ktor.server.routing.post
import java.time.Duration

/**
 * Ссылки блогеров.
 *
 * Живут в корне домена (`/go/aizhan`), а не под `/api/`: адрес называют
 * голосом в видео и печатают на визитках, и `/api/v1/referral/go/aizhan`
 * там не поместится. Хостовый nginx отдаёт `/go/` на этот сервер, а не
 * в контейнер витрины, потому что решение принимается по базе — см.
 * deploy/nginx/sarqytapp.conf.
 *
 * Важная деталь про кэш: редирект здесь **302**, а не 301. Постоянный
 * редирект браузер запоминает навсегда, и выключенная или перевыпущенная
 * ссылка продолжала бы вести в старое место у всех, кто по ней уже
 * ходил. Заголовок `Cache-Control: no-store` ставит DefaultHeaders
 * глобально, и для этого маршрута он ровно то, что нужно.
 */
fun Route.referralRoutes(referrals: ReferralService, config: Config, monitor: Monitoring) {

    /**
     * Лимит не на доступ, а на счётчик.
     *
     * Тридцать переходов в минуту с одного адреса — это уже не люди,
     * а перезагрузка страницы в цикле; такие клики не должны попадать
     * в отчёт блогеру. Ссылка при этом продолжает работать: отказать
     * человеку в переходе из-за чужой накрутки было бы хуже накрутки.
     */
    val clicksByIp = monitor.register(
        RateLimiter(30, Duration.ofMinutes(1), "Слишком много переходов"),
    )

    /**
     * Лимит на привязку кода. Строгий: одному аккаунту код нужен один
     * раз, а перебор чужих кодов ничего не даёт — привязка одноразовая,
     * — но и складывать в базу тысячу попыток незачем.
     */
    val attachByIp = monitor.register(
        RateLimiter(20, Duration.ofHours(1), "Слишком много попыток, попробуйте позже"),
    )

    // Ссылка без кода: «просто скачать приложение». Нужна, чтобы одна
    // и та же кнопка на сайте вела туда же, куда ссылки блогеров.
    get(ReferralApi.GO) { call.serveGo(referrals, config, clicksByIp, code = "") }

    get("${ReferralApi.GO}/{code}") {
        call.serveGo(referrals, config, clicksByIp, code = call.parameters["code"].orEmpty())
    }

    // HEAD отвечаем тем же редиректом.
    //
    // Ktor на `get` метод HEAD не обслуживает, и запрос получал 404 —
    // то есть аптайм-мониторы и часть превью-краулеров видели ссылку
    // блогера как битую. Проверять живую ссылку через `curl -I` — первое,
    // что делает человек, и ответ должен быть честным.
    //
    // Клик при этом не засчитывается никогда: HEAD не отправляет
    // ни один браузер по нажатию, за ним всегда машина. Это надёжнее
    // отсечки по User-Agent, которой краулер может и не выдать себя.
    head(ReferralApi.GO) { call.serveGo(referrals, config, clicksByIp, code = "", countClick = false) }

    head("${ReferralApi.GO}/{code}") {
        call.serveGo(
            referrals, config, clicksByIp,
            code = call.parameters["code"].orEmpty(),
            countClick = false,
        )
    }

    authenticate("user") {
        /**
         * Приложение сообщает код, который узнало.
         *
         * Вызывается после входа и молчит на любой неудаче: покупателю
         * реферальная программа не видна вовсе, и сообщение «код не
         * найден» на экране витрины объяснило бы ему только то, что
         * у нас что-то сломалось.
         */
        post(ReferralApi.ATTACH) {
            val body = call.receive<AttachReferralRequest>()
            attachByIp.check(call.clientIp())
            val userId = call.principal<JWTPrincipal>()?.payload?.getClaim("sub")?.asString()
                ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Сессия недействительна")
            call.respond(referrals.attach(userId, body.code, body.source))
        }
    }
}

private suspend fun ApplicationCall.serveGo(
    referrals: ReferralService,
    config: Config,
    clicksByIp: RateLimiter,
    code: String,
    /** false — переход не человеческий (HEAD) и в статистику не идёт. */
    countClick: Boolean = true,
) {
    val userAgent = request.header(HttpHeaders.UserAgent).orEmpty()
    val ip = clientIp()
    val target = referrals.target(
        code, userAgent, ip,
        countClick = countClick && clicksByIp.tryAcquire(ip),
    )

    // Стор для этой платформы есть — уводим туда сразу. Промежуточная
    // страница «сейчас откроется» здесь только теряет людей.
    if (target.storeUrl.isNotBlank()) {
        respondRedirect(target.storeUrl, permanent = false)
        return
    }

    respondText(
        text = fallbackPage(config, target),
        contentType = ContentType.Text.Html,
        status = HttpStatusCode.OK,
    )
}

/**
 * Страница для тех, кого некуда отправить редиректом: компьютер, а также
 * айфон, пока приложения нет в App Store.
 *
 * Здесь же решается вторая задача — атрибуция на iOS. Apple не отдаёт
 * приложению источник установки ни в каком виде, поэтому единственный
 * честный способ узнать блогера — показать код крупно и попросить ввести
 * его в приложении. Страница делает ровно это, а не притворяется, что
 * измерила переход.
 *
 * Вёрстка целиком в одном ответе, без внешних файлов: страницу открывают
 * по ссылке из сторис на плохой мобильной сети, и лишний запрос за CSS
 * здесь дороже, чем несколько килобайт разметки. По той же причине
 * комментарии в самой разметке короткие — всё объяснимое живёт здесь.
 *
 * Палитра — та же, что на сайте (`webApp/.../Styles.kt`, токены `--sq-*`).
 * Сначала здесь стоял сине-чёрный `#0B1120` из шаблона, и страница
 * выглядела чужой: у сайта фон зелёно-чёрный `#07100D`, а не синий.
 * Светлой темы не было вовсе, поэтому днём страница была тёмным пятном
 * посреди белого браузера.
 *
 * Тема берётся из системной настройки, а не из `data-theme`, как на
 * сайте: переключателя здесь нет и быть не должно — страницу открывают
 * на секунду, чтобы навести камеру.
 *
 * Магазины оформлены одинаково и без заливки: два залитых блока подряд
 * читались бы как «главное действие» дважды, а выбор между ними делает
 * не дизайн, а телефон в руках у человека. Тот же приём, что у бейджей
 * в подвале сайта.
 */
private fun fallbackPage(config: Config, target: ReferralTarget): String {
    val site = config.publicSiteUrl
    val hasCode = target.code.isNotBlank()
    val link = if (hasCode) ReferralApi.goUrl(site, target.code) else site
    val qr = qrSvg(link)

    val heading = if (hasCode) {
        "${escapeHtml(target.blogger)} рекомендует Sarqyt App"
    } else {
        "Sarqyt App"
    }

    val stores = buildString {
        if (config.playStoreUrl.isNotBlank()) {
            append(storeButton(config.playStoreUrl, "Google Play", "для Android"))
        }
        if (config.appStoreUrl.isNotBlank()) {
            append(storeButton(config.appStoreUrl, "App Store", "для iPhone"))
        }
    }

    // Про код говорим только айфону и компьютеру: на Android код доедет
    // сам через Install Referrer, и просить человека что-то запоминать
    // там значит создавать работу на ровном месте.
    val codeBlock = if (!hasCode) "" else """
        <div class="code">
          <div class="code-label">Промокод</div>
          <div class="code-value">${escapeHtml(target.code.uppercase())}</div>
          <div class="code-hint">
            ${if (target.platform == ReferralPlatform.IOS)
        "Введите его в приложении при первом заказе — так мы поймём, что вы пришли от ${escapeHtml(target.blogger)}."
    else
        "Введите его в приложении при первом заказе."}
          </div>
        </div>
    """.trimIndent()

    val storesNote = if (stores.isBlank()) {
        """<p class="note">Приложение вот-вот появится в сторах. Сохраните эту ссылку — она заработает сама.</p>"""
    } else {
        ""
    }

    return """
<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Sarqyt App</title>
<meta name="robots" content="noindex">
<style>
  /* Палитра сайта, см. комментарий к fallbackPage. */
  :root {
    color-scheme: light dark;
    --bg: #F6F9F7;
    --surface: #FFFFFF;
    --line: rgba(6,78,59,.10);
    --line-strong: rgba(6,78,59,.22);
    --text: #0B1F18;
    --muted: #5B7268;
    --dim: #8AA096;
    --accent: #059669;
    --on-accent: #FFFFFF;
    --shadow: 0 18px 40px -22px rgba(6,78,59,.35);
  }
  @media (prefers-color-scheme: dark) {
    :root {
      --bg: #07100D;
      --surface: #12211C;
      --line: rgba(255,255,255,.09);
      --line-strong: rgba(255,255,255,.18);
      --text: #ECF6F1;
      --muted: #8FA69C;
      --dim: #63776E;
      --accent: #34D399;
      --on-accent: #04140F;
      --shadow: 0 18px 40px -18px rgba(0,0,0,.85);
    }
  }

  * { box-sizing: border-box; }
  body {
    margin: 0; min-height: 100vh; display: flex; align-items: center; justify-content: center;
    padding: 40px 24px; background: var(--bg); color: var(--text);
    font: 16px/1.5 Inter, system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    -webkit-font-smoothing: antialiased;
  }
  .card { width: 100%; max-width: 400px; text-align: center; }
  h1 { font-size: 25px; line-height: 1.25; margin: 0 0 10px; font-weight: 800; letter-spacing: -.01em; }
  .sub { color: var(--muted); margin: 0 0 30px; font-size: 15px; }

  /* Поле QR всегда белое: код читается камерой по контрасту. */
  .qr {
    background: #fff; border: 1px solid var(--line); border-radius: 20px;
    padding: 16px; display: inline-block; box-shadow: var(--shadow);
  }
  .qr svg { width: 190px; height: 190px; display: block; }
  .qr-hint { color: var(--dim); font-size: 13.5px; margin: 14px 0 26px; }

  .btn {
    display: block; text-decoration: none; margin: 10px 0; padding: 13px 18px;
    border-radius: 14px; background: var(--surface); border: 1px solid var(--line);
    color: var(--text); font-weight: 700; font-size: 15px;
    transition: border-color .2s cubic-bezier(.4,0,.2,1);
  }
  .btn:hover { border-color: var(--line-strong); }
  .btn span { display: block; font-weight: 500; font-size: 12px; color: var(--dim); margin-top: 2px; }

  .code {
    margin: 26px 0 0; padding: 18px; border-radius: 18px;
    background: var(--surface); border: 1px dashed var(--line-strong);
  }
  .code-label { font-size: 11px; letter-spacing: .12em; text-transform: uppercase; color: var(--dim); }
  .code-value {
    font-size: 30px; font-weight: 800; letter-spacing: .08em;
    margin: 6px 0 10px; color: var(--accent);
  }
  .code-hint, .note { color: var(--muted); font-size: 13.5px; margin: 0; }
  .note { margin-top: 22px; }
  footer { margin-top: 30px; color: var(--dim); font-size: 13px; }
  footer a { color: var(--dim); }
</style>
</head>
<body>
  <main class="card">
    <h1>$heading</h1>
    <p class="sub">Еда из кафе и пекарен рядом — до&nbsp;70% дешевле, потому что её не успели продать.</p>
    <div class="qr">$qr</div>
    <p class="qr-hint">Наведите камеру телефона — откроется установка.</p>
    $stores
    $storesNote
    $codeBlock
    <footer><a href="$site">sarqytapp.com</a></footer>
  </main>
</body>
</html>
""".trimIndent()
}

private fun storeButton(url: String, title: String, sub: String): String =
    """<a class="btn" href="${escapeHtml(url)}">$title<span>$sub</span></a>"""

/**
 * Экранирование для вставки в HTML.
 *
 * Имя блогера приходит из панели, то есть от своего же человека, но
 * попадает в страницу, открытую тысячами: одна кавычка в имени не должна
 * иметь возможности сломать разметку, а тем более внести в неё скрипт.
 */
private fun escapeHtml(value: String): String = value
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("'", "&#39;")
