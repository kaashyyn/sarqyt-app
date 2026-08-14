package com.sarqyt.api

import com.sarqyt.model.Category
import com.sarqyt.model.OrderStatus
import kotlinx.serialization.Serializable

/**
 * Контракт админ-панели (/admin на сайте).
 *
 * Вынесен из [ApiContract] отдельным файлом: типов много, а витрине и
 * мобильному приложению они не нужны вовсе. Сериализуются те же классы,
 * что читает фронт, — рассинхрон ловится компилятором.
 *
 * Времена везде ISO-8601 в UTC: форматирует их фронт, у него есть часовой
 * пояс смотрящего. Телефоны и адреса наружу отдаются маскированными —
 * панель открывают с телефона в кафе, через плечо видно многое.
 */

// ── Секретный адрес панели ───────────────────────────────────

/**
 * Пути админки строятся от секретного сегмента, а не от слова «admin».
 *
 * Сегмент задаётся на сервере в `ADMIN_PATH` и нигде больше не хранится:
 * ни в репозитории, ни в собранном JS. Панель открывается по адресу
 * `https://sarqytapp.com/<сегмент>`, а её API живёт на
 * `/api/v1/<сегмент>/…` — иначе прятать страницу было бы бессмысленно,
 * эндпоинты и есть то, что ищут сканеры.
 *
 * Это не замена паролю, а способ не отвечать на чужой стук: по `/admin`
 * ежедневно ходят тысячи ботов, по случайной строке — никто.
 */
class AdminPaths(slug: String) {
    val root: String = "${Api.BASE_PATH}/$slug"

    /**
     * Единственный публичный путь панели.
     *
     * Сайт открыт по неизвестному адресу и должен понять, показывать ли
     * вход в панель или обычную витрину. Спросить у сервера — единственный
     * способ: сегмент не может лежать в бандле, бандл читают все.
     */
    val ping: String = "$root/ping"

    val login: String = "$root/login"
    val logout: String = "$root/logout"
    val overview: String = "$root/overview"
    val security: String = "$root/security"
    val bans: String = "$root/security/bans"
    val limitsReset: String = "$root/security/limits/reset"
    val revoke: String = "$root/security/revoke"
    val orders: String = "$root/orders"
    val merchants: String = "$root/merchants"
    val listings: String = "$root/listings"

    fun unban(ip: String) = "$bans/$ip"
    fun cancelOrder(id: String) = "$orders/$id/cancel"
    fun merchantActive(id: String) = "$merchants/$id/active"
    fun merchantCode(id: String) = "$merchants/$id/code"
    fun listing(id: Long) = "$listings/$id"
}

/**
 * Годится ли строка на роль секретного сегмента.
 *
 * Двенадцать символов минимум: короткий сегмент подбирается перебором
 * так же, как короткий пароль. Только строчные латинские буквы и цифры —
 * адрес диктуют голосом и набирают на телефоне, регистр и дефисы тут
 * только мешают. Заодно этот алфавит не пересекается с реальными
 * сегментами API (`auth`, `orders`, `merchant`), так что перепутать
 * секретный путь с настоящим маршрутом нельзя.
 */
fun isValidAdminSlug(value: String): Boolean =
    value.length in 12..64 && value.all { it in 'a'..'z' || it in '0'..'9' }

// ── Вход ─────────────────────────────────────────────────────

@Serializable
data class AdminLoginRequest(val password: String)

@Serializable
data class AdminAuthResponse(val token: String)

// ── Обзор ────────────────────────────────────────────────────

@Serializable
data class AdminOverview(
    val server: ServerHealth,
    val traffic: TrafficStats,
    val business: BusinessStats,
    /** Последний час поминутно, старое слева. Для спарклайна. */
    val minutes: List<TrafficMinute>,
    val alerts: List<AdminAlert>,
)

@Serializable
data class ServerHealth(
    val startedAt: String,
    val uptimeSeconds: Long,
    val heapUsedMb: Int,
    val heapMaxMb: Int,
    /** Загрузка CPU процессом, %. -1 — JVM не смогла измерить. */
    val cpuLoadPct: Int,
    val dbOk: Boolean,
    val dbLatencyMs: Int,
    val paymentsSimulated: Boolean,
    val smsSimulated: Boolean,
    val production: Boolean,
)

@Serializable
data class TrafficStats(
    /** Запросов за последнюю полную минуту. */
    val rpm: Int,
    val requestsHour: Int,
    val errors4xxHour: Int,
    val errors5xxHour: Int,
    val rejected429Hour: Int,
    val unauthorizedHour: Int,
    val blockedHour: Int,
    val p95Ms: Int,
    val avgMs: Int,
    val topEndpoints: List<EndpointStat>,
)

@Serializable
data class EndpointStat(
    /** Путь с подставленными плейсхолдерами: /api/v1/orders/{id}/cancel. */
    val path: String,
    val count: Int,
    val errors: Int,
    val avgMs: Int,
)

@Serializable
data class TrafficMinute(
    /** HH:mm в UTC. */
    val minute: String,
    val total: Int,
    val errors: Int,
    /** 429 и отказы блок-листа — то, что похоже на атаку. */
    val blocked: Int,
)

@Serializable
data class BusinessStats(
    val ordersToday: Int,
    val revenueToday: Int,
    val ordersActive: Int,
    val ordersTotal: Int,
    val listingsActive: Int,
    val bagsLeft: Int,
    val merchantsActive: Int,
    val merchantsTotal: Int,
    val usersTotal: Int,
    val usersToday: Int,
    /** Платежи, зависшие в PENDING дольше получаса, — деньги в воздухе. */
    val paymentsStuck: Int,
)

/** Уровни: `info`, `warn`, `crit`. Сортируются по убыванию тяжести. */
@Serializable
data class AdminAlert(val level: String, val title: String, val detail: String)

// ── Безопасность ─────────────────────────────────────────────

/** Виды событий журнала. Строки, а не enum: журнал переживает обновления. */
object SecurityKind {
    const val RATE_LIMIT = "RATE_LIMIT"
    const val BAD_CODE = "BAD_CODE"
    const val UNAUTHORIZED = "UNAUTHORIZED"
    const val MERCHANT_LOGIN = "MERCHANT_LOGIN"
    const val ADMIN_LOGIN = "ADMIN_LOGIN"
    const val BANNED = "BANNED"
    const val SERVER_ERROR = "SERVER_ERROR"
}

@Serializable
data class SecuritySnapshot(
    val events: List<SecurityEventDto>,
    val offenders: List<OffenderDto>,
    val bans: List<BanDto>,
)

@Serializable
data class SecurityEventDto(
    val at: String,
    val kind: String,
    val ip: String,
    val path: String,
    val detail: String,
)

/** Сводка по IP за последний час — с неё начинается разбор атаки. */
@Serializable
data class OffenderDto(
    val ip: String,
    val events: Int,
    val lastAt: String,
    /** Виды событий через запятую, самый частый первым. */
    val kinds: String,
    val banned: Boolean,
)

@Serializable
data class BanDto(
    val ip: String,
    val reason: String,
    val bannedAt: String,
    /** null — бессрочно. */
    val until: String?,
)

@Serializable
data class BanRequest(
    val ip: String,
    val reason: String = "",
    /** 0 — бессрочно. */
    val hours: Int = 24,
)

@Serializable
data class RevokeRequest(
    /** `user` или `merchant`. */
    val type: String,
    val id: String,
)

// ── Заказы ───────────────────────────────────────────────────

@Serializable
data class AdminOrdersResponse(
    val orders: List<AdminOrderDto>,
    /** Сколько всего подошло под фильтр — список обрезан лимитом. */
    val total: Int,
)

@Serializable
data class AdminOrderDto(
    val id: String,
    val status: OrderStatus,
    val createdAt: String,
    val closedAt: String? = null,
    val customer: String,
    val userId: String,
    val merchant: String,
    val merchantId: String,
    val city: String,
    val listingId: Int,
    val window: String,
    val pricePaid: Int,
    val savedMoney: Int,
    val pickupCode: String,
    val paymentStatus: PaymentStatus? = null,
    val kaspiPaymentId: String? = null,
)

// ── Заведения ────────────────────────────────────────────────

@Serializable
data class AdminMerchantsResponse(val merchants: List<AdminMerchantDto>)

@Serializable
data class AdminMerchantDto(
    val id: String,
    val name: String,
    val city: String,
    val address: String,
    val category: Category,
    val active: Boolean,
    val commissionPct: Int,
    val listingsActive: Int,
    val bagsLeft: Int,
    val ordersTotal: Int,
    /** Выручка по закрытым заказам, до вычета комиссии. */
    val revenue: Int,
    val lastOrderAt: String? = null,
)

@Serializable
data class MerchantActiveRequest(val active: Boolean)

/**
 * Новый код входа в кабинет. Показывается ровно один раз: в базе лежит
 * только HMAC, восстановить код потом неоткуда.
 */
@Serializable
data class MerchantCodeResponse(val code: String)
