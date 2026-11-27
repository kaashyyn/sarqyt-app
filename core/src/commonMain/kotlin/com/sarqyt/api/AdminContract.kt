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
    val pushes: String = "$root/pushes"
    val overview: String = "$root/overview"
    val security: String = "$root/security"
    val bans: String = "$root/security/bans"
    val limitsReset: String = "$root/security/limits/reset"
    val revoke: String = "$root/security/revoke"
    val orders: String = "$root/orders"

    /**
     * Покупатели. Панель до сих пор знала о них только два числа на обзоре,
     * а поддержке нужен конкретный человек: кто он, сколько заказывал
     * и когда был в приложении в последний раз.
     */
    val users: String = "$root/users"
    val merchants: String = "$root/merchants"
    val listings: String = "$root/listings"
    val reviews: String = "$root/reviews"

    /**
     * Переписки с покупателями. Ждущие ответа идут первыми — очередь
     * поддержки и есть весь этот экран.
     */
    val support: String = "$root/support"

    fun supportTicket(id: String) = "$support/$id"
    fun supportReply(id: String) = "$support/$id/reply"
    fun supportStatus(id: String) = "$support/$id/status"

    /**
     * «Скоро в Sarqyt»: заведения, с которыми договорились, но боксов
     * у них ещё нет. Правится здесь, а не в коде, — договорённость
     * отменяется чаще, чем выходит релиз в App Store.
     */
    val comingSoon: String = "$root/coming-soon"

    fun comingSoonItem(id: String) = "$comingSoon/$id"

    /** «Новости Sarqyt»: посты ленты на главной приложения. */
    val news: String = "$root/news"

    fun newsItem(id: String) = "$news/$id"
    fun reviewVisibility(id: String) = "$reviews/$id/visibility"
    /** Заявки заведений на подключение: их рассматривает человек. */
    val applications: String = "$root/applications"
    /**
     * Оплаты, ждущие подтверждения. Нужны в ручном режиме (PAYMENTS_MANUAL):
     * счёт выставляется из Kaspi Pay руками, и о состоявшейся оплате
     * серверу сообщает человек, а не вебхук.
     */
    val payments: String = "$root/payments"

    /**
     * Переводы заведениям: сколько кому должны прямо сейчас и кнопка
     * «перечислил». Деньги покупателей приходят целиком к нам, поэтому
     * долю заведения отправляем мы — вечером, платёжкой на счёт его ИП.
     */
    val payouts: String = "$root/payouts"

    fun payMerchant(merchantId: String) = "$payouts/$merchantId/pay"

    /** Перевод заведению по одному заказу — в том числе за давно оплаченный. */
    fun payOrder(orderId: String) = "$payouts/order/$orderId/pay"

    /**
     * Собрать перевод сразу всем, кому должны, — один реестр вместо
     * десятка платежей руками.
     */
    val payoutBatch: String = "$payouts/batch"

    /**
     * Реестр платежей для банка: файл, который загружают в кабинет и
     * подписывают одной ЭЦП.
     */
    fun payoutRegistry(batchId: String) = "$payouts/batch/$batchId/registry.csv"

    /** Куда переехал перевод: отдан банку, сошёлся с выпиской, вернулся. */
    fun payoutStatus(payoutId: String) = "$payouts/$payoutId/status"

    /**
     * Возвраты покупателям: заказ отменён, деньги ещё у нас.
     *
     * Отдельно от [payments] — те про оплату, которая не дошла, а эти про
     * деньги, которые уже пришли и должны уйти обратно.
     */
    val refunds: String = "$root/refunds"

    /** «Вернул»: отметка, что деньги ушли покупателю. */
    fun refundDone(paymentId: String) = "$refunds/$paymentId/done"

    fun approveApplication(id: String) = "$applications/$id/approve"
    fun rejectApplication(id: String) = "$applications/$id/reject"

    /** Адрес заявки → точка на карте: координаты руками больше не ищут. */
    val geocode: String = "$root/geocode"

    /**
     * Ссылки блогеров: выдать код, посмотреть, что он принёс, выключить.
     *
     * Живут в панели, а не в отдельном кабинете с собственным входом:
     * блогеров единицы, заводит их человек руками, и заводить ради этого
     * четвёртый тип сессии рядом с покупателем, заведением и админом
     * дороже, чем скопировать блогеру цифры раз в месяц.
     */
    val referrals: String = "$root/referrals"

    fun referral(code: String) = "$referrals/$code"
    fun referralActive(code: String) = "$referrals/$code/active"

    fun confirmPayment(id: String) = "$payments/$id/confirm"
    fun cancelPayment(id: String) = "$payments/$id/cancel"

    fun unban(ip: String) = "$bans/$ip"
    fun cancelOrder(id: String) = "$orders/$id/cancel"
    /**
     * Удаление заведения целиком. Только для тех, у кого не было ни
     * одного заказа: там, где деньги уже ходили, заведение выключают,
     * а не стирают, — иначе из базы пропадут основания под выплатами.
     */
    fun merchant(id: String) = "$merchants/$id"
    fun merchantActive(id: String) = "$merchants/$id/active"
    fun merchantCode(id: String) = "$merchants/$id/code"
    fun merchantOwnerPhone(id: String) = "$merchants/$id/owner-phone"
    fun merchantOwnerEmail(id: String) = "$merchants/$id/owner-email"
    fun merchantPayoutAccount(id: String) = "$merchants/$id/payout-account"

    /**
     * Договор заведения: GET — что с ним, POST — собрать.
     *
     * Собирать руками нужно редко: договор появляется сам, как только
     * у заведения есть БИН и счёт. Кнопка нужна для случая «реквизиты
     * поправили, договор пересобрать» — и чтобы было видно, что договора
     * до сих пор нет.
     */
    fun merchantContract(id: String) = "$merchants/$id/contract"
    fun listing(id: Long) = "$listings/$id"

    /**
     * Трекшн: как растёт всё разом — люди, деньги, заведения и соцсети.
     *
     * Отдельно от [overview] намеренно. Обзор отвечает на вопрос «живо ли
     * всё прямо сейчас» и обновляется каждые пятнадцать секунд; трекшн
     * отвечает на вопрос «растём ли мы» и считается по всей истории,
     * поэтому его и смотрят раз в неделю, а не раз в минуту.
     */
    val traction: String = "$root/traction"

    /** Замер соцсетей: одна строка на сеть и дату, вводится руками. */
    val social: String = "$traction/social"

    fun socialSnapshot(network: String, date: String) = "$social/$network/$date"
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
data class AdminLoginRequest(val password: String, val code: String = "")


/**
 * Строка «Скоро в Sarqyt» из админки.
 *
 * Координаты обязательны: по ним обещание снимается само, когда
 * заведение появляется в каталоге, и по ним же карточка открывает точку
 * на карте. Панель берёт их тем же геокодером, что и при заведении
 * заведения, — руками широту и долготу никто не набирает.
 */
@Serializable
data class ComingSoonUpsertRequest(
    val id: String,
    val name: String,
    val city: String,
    val address: String,
    val lat: Double,
    val lng: Double,
    val category: Category = Category.COFFEE,
    val logo: String? = null,
    /** Снятая галочка прячет строку от покупателей, но не удаляет её. */
    val published: Boolean = true,
    val sortOrder: Int = 0,
)

/** Все строки «Скоро», включая скрытые: админке нужно видеть и их. */
@Serializable
data class AdminComingSoonResponse(val items: List<AdminComingSoonItem> = emptyList())

@Serializable
data class AdminComingSoonItem(
    val venue: com.sarqyt.model.ComingSoonVenue,
    val published: Boolean,
    val sortOrder: Int,
    /**
     * Заведение уже в каталоге, и покупателям обещание не показывается,
     * даже пока строка здесь. Панель помечает такие, чтобы было понятно,
     * почему строка есть, а в приложении её нет.
     */
    val liveInCatalog: Boolean = false,
)

/** Каким вторым фактором подтверждается вход в панель. */
@Serializable
enum class AdminMfaMethod {
    /** Код из письма на ADMIN_MFA_EMAIL. */
    EMAIL,

    /** Код из приложения-аутентификатора (Google Authenticator и т. п.). */
    TOTP,
}

@Serializable
data class AdminAuthResponse(
    val token: String = "",
    val mfaRequired: Boolean = false,
    /** null — старый сервер без поля: значит, почта. */
    val mfaMethod: AdminMfaMethod? = null,
)

@Serializable
data class ReviewVisibilityRequest(val hidden: Boolean)

@Serializable
data class AdminReviewsResponse(val reviews: List<com.sarqyt.model.Review>)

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
    /** Отказы по HTTP-коду; 499 — соединение закрыто при отправке ответа. */
    val errorStatuses: Map<Int, Int> = emptyMap(),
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
    /** Оплаченные сегодня заказы, без отменённых. */
    val ordersToday: Int,
    /** Сколько за них заплатили покупатели — вместе со сбором. */
    val revenueToday: Int,
    /** Наш сервисный сбор из [revenueToday]; остальное — доля заведений. */
    val feeToday: Int = 0,
    val ordersActive: Int,
    val ordersTotal: Int,
    val listingsActive: Int,
    val bagsLeft: Int,
    val merchantsActive: Int,
    val merchantsTotal: Int,
    val usersTotal: Int,
    val usersToday: Int,
    /**
     * Сколько покупателей заходило в приложение за последние
     * [ONLINE_WINDOW_MINUTES] минут. Считается по последней активности,
     * а не по открытым сессиям: постоянного соединения у нас нет,
     * и «онлайн» здесь означает «только что пользовался», а не «держит
     * вкладку открытой».
     */
    val usersOnline: Int = 0,
    /** Платежи, зависшие в PENDING дольше получаса, — деньги в воздухе. */
    val paymentsStuck: Int,
    /** null when served by an older backend. Excludes deleted accounts. */
    val ageStats: AdminAgeStats? = null,
)

@Serializable
data class AdminAgeStats(
    val usersTotal: Int,
    val usersWithAge: Int,
    val averageAge: Double?,
    val groups: List<AdminAgeGroup>,
)

@Serializable
data class AdminAgeGroup(val minAge: Int, val maxAge: Int?, val users: Int)

/**
 * Уровни: `info`, `warn`, `crit`. Сортируются по убыванию тяжести.
 *
 * [code] и [value] нужны панели, чтобы написать тревогу на своём языке:
 * сервер один на всех и не знает, кто смотрит. [title] и [detail] при этом
 * остаются — они и запасной вариант для незнакомого кода, и то, что видно
 * в сыром ответе API, когда панель под рукой не открыть.
 */
@Serializable
data class AdminAlert(
    val level: String,
    val title: String,
    val detail: String,
    val code: String = AlertCode.UNKNOWN,
    /** Число из тревоги: сколько ошибок, попыток, мегабайт. */
    val value: Int = 0,
    /** Второе число — пока только «сколько из скольких» у памяти. */
    val limit: Int = 0,
)

object AlertCode {
    const val DB_DOWN = "DB_DOWN"
    const val SERVER_ERRORS = "SERVER_ERRORS"
    const val ADMIN_BRUTEFORCE = "ADMIN_BRUTEFORCE"
    const val RATE_LIMITED = "RATE_LIMITED"
    const val PAYMENTS_STUCK = "PAYMENTS_STUCK"
    const val HEAP_HIGH = "HEAP_HIGH"
    const val DB_SLOW = "DB_SLOW"
    const val DEMO_MODE = "DEMO_MODE"
    const val UNKNOWN = "UNKNOWN"
}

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

    /**
     * Вход с устройства, сообщившего о признаках root/jailbreak.
     *
     * Отметка, а не отказ: сигнал приходит от самого клиента и потому
     * подделывается тривиально — ровно тем, кто и злоупотребляет. Ценность
     * в другом: когда с аккаунтом что-то не так, эта строка показывает,
     * с чего начинать разбор.
     */
    const val DEVICE_INTEGRITY = "DEVICE_INTEGRITY"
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

/**
 * Платёж, ждущий подтверждения человеком.
 *
 * Здесь всё, что нужно, чтобы выставить счёт в Kaspi Pay и не ошибиться:
 * на какой номер, на какую сумму и за что. Телефон показывается целиком,
 * а не маской, — по нему и выставляют счёт.
 */
@Serializable
data class PendingPaymentDto(
    val paymentId: String,
    val amount: Int,
    val customerPhone: String,
    val customerName: String,
    val merchant: String,
    val listingTitle: String,
    val createdAt: String,
    /** Сколько минут осталось до возврата бокса на витрину. */
    val expiresInMinutes: Int,
)

@Serializable
data class PendingPaymentsResponse(val payments: List<PendingPaymentDto>)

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
    /**
     * Контакты покупателя целиком — для сверки с Kaspi Pay.
     *
     * Kaspi через I-Pay не отдаёт ни имени, ни телефона плательщика: только
     * номер операции, сумму и время. Платёж в истории Kaspi Pay ищут по ним,
     * а кто платил — видно по аккаунту Sarqyt. Маска в [customer] сделала бы
     * это бесполезным, как и в очереди ручных счетов.
     */
    val customerPhone: String = "",
    val customerEmail: String = "",
    /** Когда пришла оплата: по этому времени операция находится в Kaspi Pay. */
    val paidAt: String? = null,
)

// ── Заведения ────────────────────────────────────────────────

@Serializable
data class AdminMerchantsResponse(val merchants: List<AdminMerchantDto>)

/**
 * Завести заведение руками, без заявки.
 *
 * Штатный путь — заявка с сайта: заведение само оставляет контакты,
 * и одобрение превращает её в кабинет. Но договариваться начинают
 * не с формы, а с людьми: витрина в новом районе должна быть не
 * пустой к тому дню, когда кофейня придёт подключаться, а телефон
 * владельца до подписания договора нередко ещё не тот, который
 * останется в базе.
 *
 * Поэтому заведение можно создать и с этой стороны. Кабинет ему
 * заводится тот же самый: код входа выдаётся сразу, почту и телефон
 * владельца можно оставить пустыми и вписать позже.
 */
@Serializable
data class CreateMerchantRequest(
    val name: String,
    /** Идентификатор города из `City.ALL`. */
    val city: String,
    val address: String,
    val category: Category,
    val lat: Double,
    val lng: Double,
    val imageUrl: String = "",
    val serviceFee: Int = DEFAULT_SERVICE_FEE,
    /** Телефон владельца; пусто — вход только по коду заведения. */
    val ownerPhone: String = "",
    /** Почта владельца; пусто — вход только по коду заведения. */
    val ownerEmail: String = "",
    /**
     * Показывать ли заведение покупателям сразу.
     *
     * false — заведение заведено, но витрина его не видит: так можно
     * подготовить карточку заранее и включить в день запуска.
     */
    val active: Boolean = true,
)

@Serializable
data class CreateMerchantResponse(
    val merchantId: String,
    /** Код входа в кабинет: показывается один раз, в базе только хеш. */
    val loginCode: String,
)

@Serializable
data class AdminMerchantDto(
    val id: String,
    val name: String,
    val city: String,
    val address: String,
    val category: Category,
    val active: Boolean,
    /**
     * Телефон владельца: по нему он входит в кабинет кодом из Telegram.
     * Пусто — вход только по коду заведения.
     */
    val ownerPhone: String = "",
    /**
     * Почта владельца — то, чем он входит в кабинет.
     *
     * Показывается целиком: телефон в панели маскируется, но по почте
     * приходит код входа, и опечатку в ней нужно увидеть глазами.
     * Пусто — владелец войти не может, остаётся только код кабинета.
     */
    val ownerEmail: String = "",
    /**
     * Куда переводить долю заведения.
     *
     * Лежит в карточке, а не только в очереди выплат: там заведение
     * появляется, лишь когда ему уже что-то должны, — и до первого заказа
     * проверить реквизиты было негде, хотя нужны они именно заранее.
     */
    val payoutAccount: PayoutAccountDto = PayoutAccountDto(),
    /** Сервисный сбор с покупателя за бокс, ₸. */
    val serviceFee: Int,
    val listingsActive: Int,
    val bagsLeft: Int,
    val ordersTotal: Int,
    /** Выручка по закрытым заказам, до вычета комиссии. */
    val revenue: Int,
    val lastOrderAt: String? = null,
    /**
     * Договор заведения: подписан ли и кем. null — договора ещё нет,
     * то есть заведение работает без документа. Стоит в списке рядом
     * с выручкой намеренно: деньги ходят, а основания под ними нет.
     */
    val contract: ContractDto? = null,
)

@Serializable
data class MerchantActiveRequest(val active: Boolean)

// ── Покупатели ───────────────────────────────────────────────

/**
 * Сколько минут после последнего запроса человек считается онлайн.
 *
 * Пятнадцать, а не пять: приложение не держит соединения, и между
 * «открыл витрину» и «оформил заказ» легко проходит десять минут
 * тишины. Слишком узкое окно показывало бы ноль почти всегда.
 */
const val ONLINE_WINDOW_MINUTES = 15

@Serializable
data class AdminUsersResponse(
    val users: List<AdminUserDto>,
    /** Сколько всего подошло под фильтр — список обрезан лимитом. */
    val total: Int,
    /** Из них онлайн прямо сейчас. */
    val online: Int,
)

/**
 * Покупатель в том виде, в каком его читает поддержка.
 *
 * Почта и телефон маскированы, как и везде в панели: искать человека
 * это не мешает — поиск идёт по полному значению на сервере, — а вот
 * показывать чужие контакты целиком на экране, открытом в зале, незачем.
 */
@Serializable
data class AdminUserDto(
    val id: String,
    val email: String,
    val phone: String = "",
    val name: String = "",
    val city: String = "",
    val createdAt: String,
    val lastSeenAt: String? = null,
    val online: Boolean = false,
    val ordersTotal: Int = 0,
    /** Заказы, которые человек забрал: по ним видно живого покупателя. */
    val ordersPicked: Int = 0,
    /** Сколько он заплатил всего, включая цену за сервис. */
    val spent: Int = 0,
    /** Аккаунт удалён: данные стёрты, строка осталась ради заказов. */
    val deleted: Boolean = false,
)

// ── Переводы заведениям ──────────────────────────────────────

/**
 * Экран вечернего перевода.
 *
 * Покупатель платит один раз и целиком нам: и цену бокса, и цену за
 * сервис. Из этого следует, что доля заведения лежит у нас до тех пор,
 * пока мы её не отправим, — и что где-то должен быть список «кому
 * сколько сегодня». Это он.
 */
@Serializable
data class AdminPayoutsResponse(
    /** Кому есть что переводить, самый крупный долг первым. */
    val merchants: List<MerchantPayoutDto>,
    /** Последние переводы — по ним сверяются с банковской выпиской. */
    val recent: List<PayoutDto>,
    /** Сколько всего предстоит отправить прямо сейчас. */
    val pendingTotal: Int,
    /** Наша доля по тем же заказам: она уже на счету и никуда не уйдёт. */
    val commissionTotal: Int,
    /** Тот же долг по заказам, старые первыми, — чтобы отмечать перевод поштучно. */
    val owedOrders: List<OwedOrderDto> = emptyList()
)

/** Заказ, за который заведению ещё не переведено. */
@Serializable
data class OwedOrderDto(
    val orderId: String,
    val merchant: String,
    /** Когда оплачен (ISO). */
    val createdAt: String,
    val status: OrderStatus,
    /** Сколько заплатил покупатель, вместе со сбором. */
    val paid: Int,
    /** Сколько перевести заведению: цена бокса. */
    val amount: Int,
)

@Serializable
data class MerchantPayoutDto(
    val merchantId: String,
    val name: String,
    val city: String,
    /**
     * Счёт получателя — целиком, как и телефон покупателя в очереди
     * оплат: с этого экрана реквизиты копируют в банк, маска сделала бы
     * его бесполезным. Пусто — реквизитов нет, перевести нельзя.
     */
    val payoutAccount: PayoutAccountDto = PayoutAccountDto(),
    /** Сколько должны заведению прямо сейчас. */
    val pending: Int,
    /** По скольким закрытым заказам. */
    val orders: Int,
    /** Наша доля по этим же заказам. */
    val commission: Int,
    /** Когда закрылся самый ранний неоплаченный заказ. */
    val since: String? = null,
    val lastPaidAt: String? = null
)

/**
 * Отметка о переводе. Сумму не передаём: её считает сервер по тем
 * заказам, которые не закрыты деньгами на этот момент. Присланная
 * с экрана сумма означала бы, что перевод можно отметить на любое
 * число, — и отчётность разошлась бы с заказами в первый же вечер.
 */
@Serializable
data class PayMerchantRequest(val note: String = "")

/**
 * Реестр: один перевод каждому, кому сегодня должны.
 *
 * Сумма не передаётся и здесь — её считает сервер. Передаётся только
 * пометка, общая на весь вечер: номер реестра в банке или дата, по
 * которой потом ищут строки в выписке.
 */
@Serializable
data class PayoutBatchRequest(val note: String = "")

/**
 * Что получилось собрать.
 *
 * Пропущенные в ответе не молчат: заведение без реквизитов не попадает
 * в реестр, но остаётся должником, и узнать об этом надо в тот же вечер,
 * а не через неделю от самого заведения.
 */
@Serializable
data class PayoutBatchResponse(
    val batchId: String,
    /** Переводы реестра — в том же порядке, в каком они в файле. */
    val payouts: List<PayoutDto>,
    /** Сколько денег в реестре. */
    val total: Int,
    /** Кому переводить не стали и почему. */
    val skipped: List<PayoutSkipDto> = emptyList()
)

@Serializable
data class PayoutSkipDto(
    val merchantId: String,
    val name: String,
    /** Сколько остаётся за этим заведением до следующего реестра. */
    val pending: Int,
    val reason: String
)

/**
 * Возврат, который ещё должен сделать человек.
 *
 * Заказ отменён, платёж помечен к возврату — но деньги по QR-оплате
 * Kaspi возвращает человек руками, шлюз этого не умеет. Пока он этого
 * не сделал, покупатель заплатил за еду, которую не получит, и знает
 * об этом лучше нас.
 */
@Serializable
data class RefundDto(
    val paymentId: String,
    val orderId: String,
    /** Сколько вернуть — вся сумма платежа, вместе с ценой за сервис. */
    val amount: Int,
    val provider: PaymentProvider,
    /** Номер платежа у провайдера: по нему возврат и делают. */
    val providerPaymentId: String = "",
    val guestName: String = "",
    val guestPhone: String = "",
    val guestEmail: String = "",
    val merchant: String = "",
    /** Когда заказ отменили. По нему видно, сколько человек уже ждёт. */
    val cancelledAt: String = "",
    val note: String = "",
    /**
     * Перевод заведению, которым заказ уже закрыт. Непусто — деньги
     * ушли и заведению, и покупателю: долю заведения надо вернуть.
     */
    val merchantPayoutId: String = ""
)

@Serializable
data class AdminRefundsResponse(
    val refunds: List<RefundDto>,
    /** Сколько денег мы держим у себя сверх положенного. */
    val total: Int
)

/** Отметка о возврате: номер операции, если он вписан. */
@Serializable
data class MarkRefundedRequest(val note: String = "")

/** Новое состояние перевода: отдан банку, сошёлся с выпиской, вернулся. */
@Serializable
data class PayoutStatusRequest(
    val status: PayoutStatus,
    /** Номер операции в выписке — по нему перевод и узнают. */
    val note: String = ""
)

/** Счёт заведения для переводов. Пустые поля стирают реквизиты. */
@Serializable
data class MerchantPayoutAccountRequest(val account: PayoutAccountDto)

/**
 * Привязка телефона владельца. Пустая строка отвязывает: тогда в кабинет
 * пускает только код заведения.
 */
@Serializable
data class MerchantOwnerPhoneRequest(val phone: String)

/** Привязка почты владельца: по ней приходит код входа в кабинет. */
@Serializable
data class MerchantOwnerEmailRequest(val email: String)

/**
 * Новый код входа в кабинет. Показывается ровно один раз: в базе лежит
 * только HMAC, восстановить код потом неоткуда.
 */
@Serializable
data class MerchantCodeResponse(val code: String)

// ── Заявки на подключение ────────────────────────────────────

@Serializable
data class AdminApplicationsResponse(val applications: List<AdminApplicationDto>)

/**
 * Заявка кафе в том виде, в каком её читает менеджер.
 *
 * Телефон маскирован, как и везде в панели: она открыта на телефоне
 * посреди зала, а полный номер нужен только серверу — это он привяжет
 * его к заведению при одобрении.
 */
@Serializable
data class AdminApplicationDto(
    val id: String,
    val name: String,
    val categories: List<Category>,
    val city: String,
    val address: String,
    val contactName: String,
    val phone: String,
    /**
     * Почта владельца — целиком, в отличие от телефона.
     *
     * По ней он войдёт в кабинет, и опечатка в ней означает заведение
     * без доступа: письмо уйдёт в никуда, а понять это можно будет
     * только со слов владельца. Маскированный адрес такую опечатку
     * прячет, а именно её здесь и надо увидеть до одобрения.
     */
    val email: String = "",
    val bin: String,
    val comment: String,
    val status: ApplicationStatus,
    val createdAt: String,
    /** Заведение, созданное по этой заявке. Пусто — ещё не одобрена. */
    val merchantId: String = "",
)

/**
 * Одобрение заявки: из неё создаётся заведение.
 *
 * Координаты приходят от менеджера, а не из заявки: кафе указывает адрес
 * словами, а на карте бокс должен стоять там, где он есть. Без точки на
 * карте заведение не найдут ни в приложении, ни ногами.
 */
/**
 * Запрос точки по адресу. Город — идентификатор из справочника,
 * адрес — как его написало заведение в заявке.
 */
@Serializable
data class GeocodeRequest(val city: String, val address: String)

/**
 * Найденная точка. [found] = false — геокодер ничего не дал, и координаты
 * придётся поставить руками; это не ошибка, а обычный исход для нового
 * адреса, которого ещё нет в OpenStreetMap.
 */
@Serializable
data class GeocodeResponse(
    val found: Boolean,
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    /** Как адрес понял геокодер — человеку надо это увидеть до одобрения. */
    val displayName: String = "",
)

@Serializable
data class ApproveApplicationRequest(
    val lat: Double,
    val lng: Double,
    /**
     * Адрес, каким его увидит покупатель. Пусто — берётся из заявки.
     *
     * Правится при одобрении, потому что в заявке он бывает любым:
     * заведение пишет «ТРЦ Мега, 2 этаж» или вовсе путает поле формы.
     * Витрина показывает эту строку словами, и чинить её после
     * одобрения уже некому.
     */
    val address: String = "",
    /** Основная категория. Пусто — берётся первая из заявки. */
    val category: Category? = null,
    val imageUrl: String = "",
    val serviceFee: Int = DEFAULT_SERVICE_FEE,
)

/**
 * Результат одобрения.
 *
 * [loginCode] показывается один раз — это код планшета на кассе. Владельцу
 * его диктовать не обязательно: телефон из заявки уже привязан, и он
 * входит на партнёрский сайт по коду, который приходит ему сам.
 */
@Serializable
data class ApproveApplicationResponse(
    val merchantId: String,
    val loginCode: String,
    val ownerPhone: String,
    /**
     * Есть ли канал доставки кода владельцу. false — Telegram не подключён,
     * и код входа придётся продиктовать самим.
     */
    val ownerCanSignInHimself: Boolean,
    /** Письмо с кодом кабинета ушло владельцу само — диктовать код не нужно. */
    val codeEmailed: Boolean = false,
)

// ── Трекшн ───────────────────────────────────────────────────

/**
 * Всё, что показывают инвестору и себе раз в неделю.
 *
 * Считается по всей истории, а не за сегодня: цифры этого экрана
 * отвечают на вопрос «растём ли мы», и день здесь — слишком мелкая
 * единица, чтобы что-то по ней решать.
 */
@Serializable
data class TractionResponse(
    val product: ProductTraction,
    /**
     * Последние 30 дней, старое слева, без пропусков: день без единой
     * регистрации — это тоже результат, и дырка в графике его прячет.
     */
    val daily: List<TractionDay> = emptyList(),
    val funnel: TractionFunnel = TractionFunnel(),
    /** По одной строке на сеть, включая те, по которым замеров ещё нет. */
    val social: List<SocialTraction> = emptyList(),
)

@Serializable
data class ProductTraction(
    // Люди
    val usersTotal: Int = 0,
    val usersToday: Int = 0,
    val usersWeek: Int = 0,
    val usersMonth: Int = 0,
    /** Заходили в приложение за сутки / 7 / 30 дней — по последней активности. */
    val dau: Int = 0,
    val wau: Int = 0,
    val mau: Int = 0,

    // Деньги
    val ordersTotal: Int = 0,
    val ordersWeek: Int = 0,
    val ordersMonth: Int = 0,
    /** Сколько заплатили покупатели за всё время — вместе со сбором. */
    val gmvTotal: Int = 0,
    val gmvMonth: Int = 0,
    /** Наша доля из GMV: сервисный сбор, снятый в заказах. */
    val feeTotal: Int = 0,
    val feeMonth: Int = 0,
    val avgCheck: Int = 0,
    /** Сколько еды спасено — счёт боксов, а не денег. */
    val savedMoney: Int = 0,
    val savedCo2Kg: Int = 0,

    // Повторные покупки
    /** Сколько человек сделали хотя бы один заказ. */
    val buyers: Int = 0,
    /** Из них — сделавшие два и больше: это и есть retention. */
    val repeatBuyers: Int = 0,

    // Заведения
    val merchantsTotal: Int = 0,
    val merchantsActive: Int = 0,
    /** Заведения, у которых хотя бы раз что-то купили. */
    val merchantsSelling: Int = 0,
    val applicationsPending: Int = 0,
    val listingsActive: Int = 0,
    val bagsLeft: Int = 0,
)

/** Один день истории. Дата — YYYY-MM-DD по Астане. */
@Serializable
data class TractionDay(
    val date: String,
    /** Зарегистрировались в этот день. */
    val users: Int = 0,
    val orders: Int = 0,
    val gmv: Int = 0,
)

/**
 * Путь от чужой аудитории до второго заказа.
 *
 * Установок здесь нет: сторы их отдают только в своих кабинетах, и
 * подставлять сюда цифру из App Store Connect руками значило бы
 * смешивать измеренное с переписанным. Воронка начинается с того,
 * что мы видим сами, — с перехода по ссылке блогера.
 */
@Serializable
data class TractionFunnel(
    val referralClicks: Int = 0,
    /** Пришли по коду блогера и завели аккаунт. */
    val referredUsers: Int = 0,
    /** Из них сделали заказ. */
    val referredBuyers: Int = 0,
    val users: Int = 0,
    val firstOrder: Int = 0,
    val secondOrder: Int = 0,
)

/**
 * Сети, по которым ведём счёт. Список закрытый: под каждую нарисована
 * плитка, и у каждой в панели подписан наш аккаунт — числа переносят
 * руками, и промахнуться чужой статистикой не должно быть возможности.
 */
@Serializable
enum class SocialNetwork { INSTAGRAM, TIKTOK, TELEGRAM, YOUTUBE, THREADS }

/**
 * Замер одной сети на дату.
 *
 * Цифры вводятся руками. Официальные API дали бы их сами, но каждый из
 * трёх требует бизнес-аккаунта, приложения у платформы и ревью, а число
 * подписчиков меняется раз в день — переписать его из приложения дешевле,
 * чем поддерживать три интеграции ради одного числа.
 */
@Serializable
data class SocialSnapshotDto(
    val network: SocialNetwork,
    /** YYYY-MM-DD: день замера, а не момент — точнее всё равно не нужно. */
    val date: String,
    val followers: Int = 0,
    /** Охват за период между замерами — сколько человек увидели нас. */
    val reach: Int = 0,
    val views: Int = 0,
    val posts: Int = 0,
    val note: String = "",
)

/**
 * Сеть целиком: последний замер, предыдущий и история.
 *
 * Предыдущий нужен ради стрелки «+340 за неделю»: без него панель
 * показывала бы абсолютное число, по которому роста не видно.
 */
@Serializable
data class SocialTraction(
    val network: SocialNetwork,
    val latest: SocialSnapshotDto? = null,
    val previous: SocialSnapshotDto? = null,
    /** Старое слева: по ней рисуется график подписчиков. */
    val history: List<SocialSnapshotDto> = emptyList(),
)

/** Ввод замера. Повторный ввод за ту же дату переписывает строку. */
@Serializable
data class SocialSnapshotRequest(
    val network: SocialNetwork,
    val date: String,
    val followers: Int = 0,
    val reach: Int = 0,
    val views: Int = 0,
    val posts: Int = 0,
    val note: String = "",
)

/** Пост ленты: новый (id ещё нет в базе) или правка существующего. */
@Serializable
data class NewsUpsertRequest(
    val id: String,
    val title: String,
    val body: String,
    val imageUrl: String = "",
    /** Снятая галочка прячет пост от покупателей, но не удаляет его. */
    val published: Boolean = true,
)

/** Все посты, включая скрытые, свежие первыми. */
@Serializable
data class AdminNewsResponse(val items: List<AdminNewsItem> = emptyList())

@Serializable
data class AdminNewsItem(
    val post: com.sarqyt.model.NewsPost,
    val published: Boolean,
)
