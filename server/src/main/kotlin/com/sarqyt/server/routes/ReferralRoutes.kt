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
 * Плитка фонового орнамента: розетка из четырёх бараньих рогов
 * (қошқар мүйіз) в центре и по углам, ромбы-тұмарша на серединах сторон.
 *
 * Копия рисунка из `webApp/.../partner/PartnerSiteStyles.kt`, а не общий
 * код: сайт собирается в JS-модуле, который серверу не виден, а ради
 * двадцати строк геометрии заводить общий модуль дороже, чем повторить
 * их здесь. Меняется рисунок — меняется в обоих местах, иначе страница
 * ссылки перестанет совпадать с сайтом.
 *
 * SVG лежит прямо в CSS как data-URI: отдельный файл — это ещё один
 * сетевой запрос ради картинки, которую и так почти не видно.
 */
private val ORNAMENT_TILE: String = buildOrnamentTile()

private fun buildOrnamentTile(): String {
    // Половина мотива: рог растёт от основания вверх-вбок и заворачивается
    // внутрь. Начинается ровно на оси x=0, поэтому зеркальная копия
    // стыкуется с ним без шва — получается пара рогов, а не два завитка.
    val horn = "M0,16C1,0 18,-11 31,-2C42,6 41,23 29,26C21,28 15,22 18,15C21,9 28,10 30,15"
    val diamond = "M0,-9L9,0L0,9L-9,0Z"

    fun hornPair(cx: Int, cy: Int, turn: Int) =
        "<g transform='translate($cx,$cy) rotate($turn)'>" +
            "<path d='$horn'/><path d='$horn' transform='scale(-1,1)'/>" +
            "</g>"

    // Одна и та же пара во всех четырёх углах — плитка сходится по краям.
    val corners = listOf(0 to 0, 220 to 0, 0 to 220, 220 to 220)
    val edges = listOf(110 to 0, 0 to 110, 220 to 110, 110 to 220)

    val svg = "<svg xmlns='http://www.w3.org/2000/svg' width='220' height='220' viewBox='0 0 220 220'>" +
        "<g fill='none' stroke='#000' stroke-width='2.2' stroke-linecap='round' stroke-linejoin='round'>" +
        hornPair(110, 110, 180) +
        corners.joinToString("") { (x, y) -> hornPair(x, y, 0) } +
        edges.joinToString("") { (x, y) -> "<path d='$diamond' transform='translate($x,$y)'/>" } +
        "</g></svg>"

    return "data:image/svg+xml," + svg
        .replace("#", "%23")
        .replace("<", "%3C")
        .replace(">", "%3E")
        .replace(" ", "%20")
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
 * Вёрстка целиком в одном ответе, без внешних стилей: страницу открывают
 * по ссылке из сторис на плохой мобильной сети, и лишний запрос за CSS
 * здесь дороже, чем несколько килобайт разметки. По той же причине
 * комментарии в самой разметке короткие — всё объяснимое живёт здесь.
 *
 * Внешних запросов ровно два, и оба необязательные: знак бренда
 * (`favicon.svg`, он и так лежит в кэше у всех, кто был на сайте) и
 * шрифт Urbanist для заголовков. Оба со `swap`-поведением — не приедут,
 * страница останется целой на системном шрифте и без знака.
 *
 * Оформление повторяет главную сайта (`webApp/.../Styles.kt`): те же
 * токены `--sq-*`, тот же локап логотипа с точкой над «y», те же
 * плашки магазинов и тот же зелёный градиент в заголовке. Раньше здесь
 * была плоская карточка с QR посреди пустого фона — верные цвета, но
 * ничего фирменного, из-за чего страница читалась как техническая
 * заглушка, а не как первый экран приложения.
 *
 * Фон — тот же слой, что на сайте (`Ambience()` и стили `PSS`): два
 * зелёных пятна света и орнамент қошқар мүйіз, растворяющийся книзу.
 * Раньше здесь была ровная заливка нужного цвета — и этого хватало,
 * чтобы страница читалась как чужая: у сайта фон живой, у неё нет.
 * Пятна дышат медленной анимацией, которую отключает
 * `prefers-reduced-motion`.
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

    // Имя блогера — не заголовок, а плашка над ним: заголовок на всех
    // ссылках один и говорит про еду, а не про того, кто её посоветовал.
    val badge = if (!hasCode) "" else
        """<div class="badge">${escapeHtml(target.blogger)} рекомендует</div>"""

    val stores = buildString {
        if (config.playStoreUrl.isNotBlank()) {
            append(storeButton(config.playStoreUrl, "Google Play", "для Android"))
        }
        if (config.appStoreUrl.isNotBlank()) {
            append(storeButton(config.appStoreUrl, "App Store", "для iPhone"))
        }
    }
    val storesBlock = if (stores.isBlank()) "" else """<div class="stores">$stores</div>"""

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
<meta name="theme-color" content="#07100D">
<link rel="icon" type="image/svg+xml" href="$site/favicon.svg">
<link rel="preconnect" href="https://fonts.googleapis.com">
<link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Urbanist:wght@700;800;900&display=swap">
<style>
  /* Палитра сайта, см. комментарий к fallbackPage. */
  :root {
    color-scheme: light dark;
    --bg: #F6F9F7;
    --surface: #FFFFFF;
    --surface-2: #ECFDF5;
    --line: rgba(6,78,59,.10);
    --line-strong: rgba(6,78,59,.22);
    --text: #0B1F18;
    --muted: #5B7268;
    --dim: #8AA096;
    --accent: #059669;
    --shadow: 0 18px 40px -22px rgba(6,78,59,.35);
    --aura-1: rgba(16,185,129,.26);
    --aura-2: rgba(45,212,191,.20);
    --badge-bg: #ECFDF5;
  }
  @media (prefers-color-scheme: dark) {
    :root {
      --bg: #07100D;
      --surface: #12211C;
      --surface-2: #182C25;
      --line: rgba(255,255,255,.09);
      --line-strong: rgba(255,255,255,.18);
      --text: #ECF6F1;
      --muted: #8FA69C;
      --dim: #63776E;
      --accent: #34D399;
      --shadow: 0 18px 40px -18px rgba(0,0,0,.85);
      --aura-1: rgba(16,185,129,.42);
      --aura-2: rgba(45,212,191,.30);
      --badge-bg: rgba(52,211,153,.12);
    }
  }

  * { box-sizing: border-box; }
  body {
    margin: 0; min-height: 100vh; display: flex; align-items: center; justify-content: center;
    padding: 44px 20px; background: var(--bg); color: var(--text);
    font: 16px/1.5 Inter, system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    -webkit-font-smoothing: antialiased;
  }
  /* Живой фон сайта: пятна света и орнамент. Слой фиксированный —
     на длинной странице он не должен уезжать вместе с текстом. */
  .aura { position: fixed; inset: 0; z-index: -1; pointer-events: none; overflow: hidden; }
  .blob { position: absolute; border-radius: 50%; filter: blur(90px); will-change: transform; }
  .blob-a {
    width: clamp(340px,44vw,720px); height: clamp(340px,44vw,720px); top: -18vh; right: -8vw;
    background: radial-gradient(circle,var(--aura-1),rgba(16,185,129,0) 68%);
    animation: drift 19s cubic-bezier(.4,0,.2,1) infinite alternate;
  }
  .blob-b {
    width: clamp(300px,38vw,620px); height: clamp(300px,38vw,620px); bottom: -22vh; left: -10vw;
    background: radial-gradient(circle,var(--aura-2),rgba(45,212,191,0) 70%);
    animation: drift-back 24s cubic-bezier(.4,0,.2,1) infinite alternate;
  }
  @keyframes drift {
    from { transform: translate3d(0,0,0) scale(1); }
    to { transform: translate3d(4vw,-3vh,0) scale(1.18); }
  }
  @keyframes drift-back {
    from { transform: translate3d(0,0,0) scale(1.12); }
    to { transform: translate3d(-5vw,4vh,0) scale(1); }
  }
  @media (prefers-reduced-motion: reduce) { .blob { animation: none; } }

  /* Два слоя вместо одного: плитке нужна своя маска, растворению
     к краям — своя, а складывать их в одном элементе умеет только
     mask-composite, который в вебките ведёт себя иначе. */
  .ornament-fade {
    position: absolute; inset: 0;
    -webkit-mask-image: radial-gradient(ellipse 100% 78% at 50% 0%,#000 22%,transparent 82%);
    mask-image: radial-gradient(ellipse 100% 78% at 50% 0%,#000 22%,transparent 82%);
  }
  /* Цвет берётся из токена темы, а рисунок работает маской: так
     орнамент сам перекрашивается в светлой теме. */
  .ornament {
    position: absolute; inset: 0; opacity: .75; background-color: var(--line-strong);
    -webkit-mask-image: url("$ORNAMENT_TILE"); mask-image: url("$ORNAMENT_TILE");
    -webkit-mask-size: 215px 215px; mask-size: 215px 215px;
    -webkit-mask-repeat: repeat; mask-repeat: repeat;
  }

  .wrap { width: 100%; max-width: 420px; text-align: center; }

  /* Локап логотипа: знак работает буквой «s». Пропорции в em от кегля
     слова — те же, что в шапке сайта. */
  a { text-decoration: none; }
  /* Локап — блочный флекс, а не строчный: рядом с ним стоит плашка
     блогера, и в строке она вставала бы сбоку от логотипа. */
  .brand { display: flex; flex-direction: column; align-items: center; margin-bottom: 22px; }
  .logo { display: inline-flex; align-items: baseline; font-size: 27px; white-space: nowrap; }
  .logo-mark {
    width: 1.744em; height: 1.744em; flex: none; display: block;
    filter: drop-shadow(0 3px 8px rgba(0,0,0,.35));
  }
  .logo-word {
    position: relative; margin-left: -.131em; line-height: 1;
    font-family: Urbanist, Inter, system-ui, sans-serif; font-weight: 900;
    letter-spacing: -.055em;
    background: linear-gradient(96deg,#6EE7B7,#10B981 55%,#059669);
    -webkit-background-clip: text; background-clip: text; color: transparent;
  }
  .logo-dot {
    position: absolute; right: .407em; top: -.111em; width: .222em; height: .222em;
    border-radius: 50%; background: #34D399; box-shadow: 0 0 10px #34D399;
  }
  /* Видно только скринридеру: на экране написано «arqyt App» — первую
     букву рисует знак, — и вслух это прочиталось бы как «аркыт». */
  .sr-only {
    position: absolute; width: 1px; height: 1px; padding: 0; margin: -1px;
    overflow: hidden; clip-path: inset(50%); white-space: nowrap; border: 0;
  }
  .logo-sub {
    font-family: Urbanist, Inter, system-ui, sans-serif; font-weight: 700; font-size: 9.5px;
    letter-spacing: .26em; text-transform: uppercase; color: var(--dim); margin-top: 3px;
  }

  .badge {
    display: inline-block; margin-bottom: 14px; padding: 7px 14px; border-radius: 999px;
    background: var(--badge-bg); border: 1px solid var(--line);
    font-size: 11.5px; font-weight: 800; letter-spacing: .1em; text-transform: uppercase;
    color: var(--accent);
  }

  h1 {
    font-family: Urbanist, Inter, system-ui, sans-serif; font-weight: 900;
    font-size: 30px; line-height: 1.12; letter-spacing: -.02em; margin: 0 0 12px;
  }
  h1 em { font-style: normal; color: var(--accent); }
  .sub { color: var(--muted); margin: 0 0 26px; font-size: 15px; }

  /* Панель с QR — карточка сайта: та же поверхность, рамка и тень. */
  .panel {
    background: var(--surface); border: 1px solid var(--line); border-radius: 24px;
    padding: 22px 22px 18px; box-shadow: var(--shadow);
  }
  /* Поле QR всегда белое: код читается камерой по контрасту. */
  /* Рамка нужна светлой теме: белое поле кода на белой панели иначе
     не видно вовсе. */
  .qr { background: #fff; border: 1px solid var(--line); border-radius: 16px; padding: 12px; display: inline-block; }
  .qr svg { width: 186px; height: 186px; display: block; }
  .qr-hint { color: var(--dim); font-size: 13.5px; margin: 14px 0 0; }

  .stores { display: grid; gap: 10px; margin-top: 14px; }
  @media (min-width: 380px) { .stores { grid-template-columns: 1fr 1fr; } }
  .btn {
    display: block; text-decoration: none; padding: 12px 14px;
    border-radius: 14px; background: var(--surface); border: 1px solid var(--line);
    color: var(--text); font-weight: 700; font-size: 14.5px;
    transition: border-color .2s cubic-bezier(.4,0,.2,1), transform .15s cubic-bezier(.4,0,.2,1);
  }
  .btn:hover { border-color: var(--line-strong); transform: translateY(-1px); }
  .btn span {
    display: block; margin-top: 2px; font-size: 9.5px; font-weight: 600;
    letter-spacing: .08em; text-transform: uppercase; color: var(--dim);
  }

  .code {
    margin-top: 14px; padding: 18px; border-radius: 18px;
    background: var(--surface-2); border: 1px dashed var(--line-strong);
  }
  .code-label { font-size: 11px; letter-spacing: .12em; text-transform: uppercase; color: var(--dim); }
  .code-value {
    font-family: Urbanist, Inter, system-ui, sans-serif;
    font-size: 32px; font-weight: 900; letter-spacing: .08em;
    margin: 4px 0 10px; color: var(--accent);
  }
  .code-hint, .note { color: var(--muted); font-size: 13.5px; margin: 0; }
  .note { margin-top: 16px; }
  footer { margin-top: 26px; color: var(--dim); font-size: 13px; }
  footer a { color: var(--dim); text-decoration: none; }
  footer a:hover { color: var(--accent); }

  @media (max-width: 380px) {
    .logo { font-size: 24px; }
    h1 { font-size: 26px; }
  }
</style>
</head>
<body>
  <div class="aura" aria-hidden="true">
    <div class="blob blob-a"></div>
    <div class="blob blob-b"></div>
    <div class="ornament-fade"><div class="ornament"></div></div>
  </div>
  <main class="wrap">
    <a class="brand" href="$site">
      <span class="logo">
        <img class="logo-mark" src="$site/favicon.svg" alt="" aria-hidden="true">
        <span class="logo-word" aria-hidden="true">arqyt App<i class="logo-dot"></i></span>
        <span class="sr-only">Sarqyt App</span>
      </span>
      <span class="logo-sub">спаси еду · Qazaqstan</span>
    </a>
    $badge
    <h1>Еда из кафе рядом — <em>до&nbsp;70% дешевле</em></h1>
    <p class="sub">Сюрприз-боксы из пекарен, кафе и ресторанов: то, что не успели продать сегодня, вы забираете за треть цены.</p>
    <div class="panel">
      <div class="qr">$qr</div>
      <p class="qr-hint">Наведите камеру телефона — откроется установка.</p>
    </div>
    $storesBlock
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
