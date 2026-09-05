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

    /**
     * Покупатели. Панель до сих пор знала о них только два числа на обзоре,
     * а поддержке нужен конкретный человек: кто он, сколько заказывал
     * и когда был в приложении в последний раз.
     */
    val users: String = "$root/users"
    val merchants: String = "$root/merchants"
    val listings: String = "$root/listings"
    val reviews: String = "$root/reviews"
    val news: String = "$root/news"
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
data class NewsUpsertRequest(
    val id: String,
    val badge: String,
    val title: String,
    val body: String,
    val icon: String = "info",
    val published: Boolean = true,
    val sortOrder: Int = 0,
)

@Serializable
data class AdminAuthResponse(val token: String)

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
)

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
    val commissionTotal: Int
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
)
