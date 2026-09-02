package com.sarqyt.server.service

import com.sarqyt.api.CreateReferralRequest
import com.sarqyt.api.AttachReferralResponse
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.ReferralApi
import com.sarqyt.api.ReferralDto
import com.sarqyt.api.ReferralPlatform
import com.sarqyt.api.ReferralSource
import com.sarqyt.api.isValidReferralCode
import com.sarqyt.api.normalizeReferralCode
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.ReferralClicks
import com.sarqyt.server.db.ReferralCodes
import com.sarqyt.server.db.Users
import com.sarqyt.server.security.hmacSha256
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter

private val log = LoggerFactory.getLogger("ReferralService")
private val ISO: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT

/** Окно «свежих» кликов на экране панели. */
private val RECENT = Duration.ofDays(7)

/**
 * Куда отправить пришедшего по ссылке.
 *
 * [storeUrl] пустой — стора для этой платформы у нас пока нет (iOS до
 * релиза) или пришли с компьютера. Тогда роут отдаёт страницу с QR,
 * а не редирект в никуда.
 */
data class ReferralTarget(
    val platform: ReferralPlatform,
    val storeUrl: String,
    /** Известный и включённый код. Пусто — ссылка без кода или код чужой. */
    val code: String,
    val blogger: String,
)

/**
 * Ссылки блогеров: переход, атрибуция и отчёт.
 *
 * Разделение платформ здесь не косметическое, а принципиальное. Android
 * отдаёт код обратно сам через Play Install Referrer — это измерение.
 * У iOS такого механизма нет ни в каком виде, поэтому там код называют
 * голосом и вводят руками — это слова человека. Обе цифры лежат рядом,
 * но в отчёте разделены: считать их одним числом значит обещать
 * блогеру точность, которой на iOS не существует.
 *
 * Фингерпринт по IP и User-Agent, которым эту дыру закрывают AppsFlyer
 * и Branch, здесь сознательно не сделан: он даёт 70–85% на общем Wi-Fi
 * и NAT операторов, требует хранить сырые адреса и описывать это
 * в политике приватности. Хэш адреса в [ReferralClicks] лежит на случай,
 * если решим, что оно того стоит, — но сам матчинг не включён.
 */
class ReferralService(private val config: Config) {

    // ── Переход по ссылке ────────────────────────────────────

    /**
     * Разобрать `/go/<код>` и записать клик.
     *
     * Неизвестный или выключенный код не ошибка: ссылку могли раздать
     * до того, как её завели, или сотрудничество кончилось. Человек всё
     * равно доходит до стора — просто без атрибуции.
     */
    fun target(
        rawCode: String,
        userAgent: String,
        ip: String,
        /** false — лимитер счёл переходы накруткой: ведём в стор, но не считаем. */
        countClick: Boolean = true,
    ): ReferralTarget {
        val platform = platformOf(userAgent)
        val code = normalizeReferralCode(rawCode).takeIf(::isValidReferralCode)

        val blogger = if (code == null) null else transaction {
            ReferralCodes
                .selectAll()
                .where { (ReferralCodes.code eq code) and (ReferralCodes.active eq true) }
                .firstOrNull()
                ?.get(ReferralCodes.blogger)
        }

        // Клик засчитываем только известному коду и только человеку.
        // Превью ссылки в Telegram и WhatsApp дёргает адрес каждый раз,
        // когда её кто-то переслал: без этой отсечки блогер видел бы
        // сотни «переходов» с одного репоста.
        if (blogger != null && countClick && !isBot(userAgent)) {
            runCatching { recordClick(code!!, platform, ip, userAgent) }
                .onFailure { log.warn("Клик по ссылке {} не записался", code, it) }
        }

        return ReferralTarget(
            platform = platform,
            storeUrl = storeUrl(platform, code.takeIf { blogger != null }),
            code = code.takeIf { blogger != null }.orEmpty(),
            blogger = blogger.orEmpty(),
        )
    }

    private fun recordClick(code: String, platform: ReferralPlatform, ip: String, userAgent: String) = transaction {
        ReferralClicks.insert {
            it[ReferralClicks.code] = code
            it[ReferralClicks.platform] = platform.name.lowercase()
            // Сырой адрес в базу не кладём: считать по нему нечего,
            // а персональные данные это ровно те же.
            it[ipHash] = if (ip.isBlank()) "" else hmacSha256(config.codeHmacKey, ip)
            it[ReferralClicks.userAgent] = userAgent.take(200)
            it[createdAt] = Instant.now()
        }
    }

    /**
     * Адрес стора с меткой источника.
     *
     * `referrer` в ссылке на Play — не наша выдумка и не query-параметр
     * «на всякий случай»: именно его Play сохраняет при установке
     * и отдаёт приложению через Install Referrer API. Это единственный
     * поддерживаемый способ узнать источник установки на Android.
     */
    private fun storeUrl(platform: ReferralPlatform, code: String?): String = when (platform) {
        ReferralPlatform.ANDROID -> {
            val base = config.playStoreUrl
            when {
                base.isBlank() -> ""
                code == null -> base
                else -> base + (if ('?' in base) "&" else "?") + "referrer=" + code
            }
        }
        // На iOS передавать код некуда: Apple источник установки
        // не сохраняет и приложению не отдаёт. Код человек введёт сам —
        // страница-фолбэк и заведомо показывает его крупно.
        ReferralPlatform.IOS -> config.appStoreUrl
        ReferralPlatform.OTHER -> ""
    }

    // ── Атрибуция ────────────────────────────────────────────

    /**
     * Привязать код к аккаунту.
     *
     * Привязка одноразовая: если код уже стоит, второй не перезаписывает
     * первый. Иначе переустановка приложения по чужой ссылке переписывала
     * бы историю, и два блогера получили бы одного человека по очереди.
     *
     * Свой же код себе не засчитывается — но проверить это можно только
     * когда блогер и есть пользователь; пока такой связи нет, ограничение
     * держится на здравом смысле того, кто заводит коды.
     */
    fun attach(userId: String, rawCode: String, source: ReferralSource): AttachReferralResponse = transaction {
        val code = normalizeReferralCode(rawCode)
        if (!isValidReferralCode(code)) return@transaction AttachReferralResponse(attached = false)

        val blogger = ReferralCodes
            .selectAll()
            .where { (ReferralCodes.code eq code) and (ReferralCodes.active eq true) }
            .firstOrNull()
            ?.get(ReferralCodes.blogger)
            ?: return@transaction AttachReferralResponse(attached = false)

        val already = Users
            .selectAll()
            .where { Users.id eq userId }
            .firstOrNull()
            ?.get(Users.referredBy)
        if (already != null) {
            return@transaction AttachReferralResponse(attached = already == code, blogger = blogger)
        }

        Users.update({ Users.id eq userId }) {
            it[referredBy] = code
            it[referredAt] = Instant.now()
            it[referralSource] = source.name
        }
        log.info("Покупатель {} привязан к коду {} ({})", userId, code, source)
        AttachReferralResponse(attached = true, blogger = blogger)
    }

    // ── Панель ───────────────────────────────────────────────

    fun list(): List<ReferralDto> = transaction {
        val codes = ReferralCodes.selectAll().orderBy(ReferralCodes.createdAt to SortOrder.DESC).toList()
        if (codes.isEmpty()) return@transaction emptyList()

        val names = codes.map { it[ReferralCodes.code] }
        val since = Instant.now().minus(RECENT)

        // Три выборки вместо трёх GROUP BY на каждую строку: кодов
        // десятки, кликов тысячи — это дешевле любого запроса в цикле
        // и читается без разбора SQL.
        val clicks = ReferralClicks
            .selectAll()
            .where { ReferralClicks.code inList names }
            .toList()
            .groupBy { it[ReferralClicks.code] }

        val referred = Users
            .selectAll()
            .where { Users.referredBy inList names }
            .toList()

        val ordersByUser = referred.map { it[Users.id] }
            .takeIf { it.isNotEmpty() }
            ?.let { ids -> Orders.selectAll().where { Orders.userId inList ids }.toList() }
            .orEmpty()
            .groupBy { it[Orders.userId] }

        codes.map { row ->
            val code = row[ReferralCodes.code]
            val myClicks = clicks[code].orEmpty()
            val myUsers = referred.filter { it[Users.referredBy] == code }
            // «Заказ» здесь — оплаченный и не отменённый: за отменённый
            // блогеру платить не за что, деньги вернулись покупателю.
            val myOrders = myUsers.flatMap { ordersByUser[it[Users.id]].orEmpty() }
                .filter { it[Orders.status].countsTowardsSavings || it[Orders.status] == OrderStatus.NO_SHOW }
            val reward = row[ReferralCodes.rewardPerOrder]

            ReferralDto(
                code = code,
                blogger = row[ReferralCodes.blogger],
                note = row[ReferralCodes.note],
                rewardPerOrder = reward,
                active = row[ReferralCodes.active],
                createdAt = ISO.format(row[ReferralCodes.createdAt]),
                url = ReferralApi.goUrl(config.publicSiteUrl, code),
                clicks = myClicks.size,
                clicksAndroid = myClicks.count { it[ReferralClicks.platform] == "android" },
                clicksIos = myClicks.count { it[ReferralClicks.platform] == "ios" },
                clicksOther = myClicks.count { it[ReferralClicks.platform] == "other" },
                clicks7d = myClicks.count { it[ReferralClicks.createdAt].isAfter(since) },
                installs = myUsers.size,
                installsMeasured = myUsers.count {
                    it[Users.referralSource] == ReferralSource.INSTALL_REFERRER.name
                },
                orders = myOrders.size,
                revenue = myOrders.sumOf { it[Orders.pricePaid] },
                reward = myOrders.size * reward,
            )
        }
    }

    fun create(request: CreateReferralRequest): ReferralDto = transaction {
        val code = normalizeReferralCode(request.code)
        if (!isValidReferralCode(code)) {
            throw ApiException(
                400, ErrorCode.VALIDATION,
                "Код: от 3 до 32 символов, только латинские буквы, цифры, дефис и подчёркивание.",
            )
        }
        val blogger = request.blogger.trim()
        if (blogger.isBlank()) {
            throw ApiException(400, ErrorCode.VALIDATION, "Укажите, чей это код")
        }
        ReferralCodes.selectAll().where { ReferralCodes.code eq code }.firstOrNull()?.let { taken ->
            throw ApiException(
                409, ErrorCode.REFERRAL_CODE_TAKEN,
                "Код $code уже принадлежит: ${taken[ReferralCodes.blogger]}",
            )
        }

        ReferralCodes.insert {
            it[ReferralCodes.code] = code
            it[ReferralCodes.blogger] = blogger.take(120)
            it[note] = request.note.trim().take(200)
            it[rewardPerOrder] = request.rewardPerOrder.coerceAtLeast(0)
            it[active] = true
            it[createdAt] = Instant.now()
        }
        log.info("Заведён код блогера {} для {}", code, blogger)
        one(code)
    }

    fun setActive(rawCode: String, active: Boolean): ReferralDto {
        val code = normalizeReferralCode(rawCode)
        transaction {
            val changed = ReferralCodes.update({ ReferralCodes.code eq code }) { it[ReferralCodes.active] = active }
            if (changed == 0) throw ApiException(404, ErrorCode.VALIDATION, "Код не найден")
        }
        return one(code)
    }

    /** Один код со всей статистикой. Отдельного запроса не строим: кодов десятки. */
    private fun one(code: String): ReferralDto =
        list().firstOrNull { it.code == code }
            ?: throw ApiException(404, ErrorCode.VALIDATION, "Код не найден")
}

/**
 * Платформа по User-Agent.
 *
 * iPadOS с 13-й версии представляется макинтошем, и отличить его от
 * настоящего ноутбука по строке нельзя. Это осознанно не чинится:
 * такой iPad увидит страницу с QR и кнопками сторов — то есть ровно то,
 * что нужно, чтобы всё равно поставить приложение.
 */
internal fun platformOf(userAgent: String): ReferralPlatform {
    val ua = userAgent.lowercase()
    return when {
        // Порядок важен: Android-браузеры пишут в строке и "linux",
        // и "mobile", но "iphone" там не появится никогда.
        "android" in ua -> ReferralPlatform.ANDROID
        "iphone" in ua || "ipad" in ua || "ipod" in ua -> ReferralPlatform.IOS
        else -> ReferralPlatform.OTHER
    }
}

/**
 * Похоже ли это на разворачиватель превью, а не на человека.
 *
 * Список короткий и намеренно неполный: цель не «поймать всех ботов»,
 * а не показывать блогеру десятикратно завышенное число переходов из-за
 * того, что мессенджер дёргает ссылку на каждую пересылку.
 */
internal fun isBot(userAgent: String): Boolean {
    val ua = userAgent.lowercase()
    if (ua.isBlank()) return true
    return listOf(
        "bot", "crawler", "spider", "preview", "telegrambot", "whatsapp",
        "facebookexternalhit", "twitterbot", "slackbot", "discordbot",
        "vkshare", "curl", "wget", "python-requests", "headlesschrome",
    ).any { it in ua }
}
