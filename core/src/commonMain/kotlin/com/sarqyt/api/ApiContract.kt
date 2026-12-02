package com.sarqyt.api

import com.sarqyt.model.Category
import com.sarqyt.model.Gender
import com.sarqyt.model.Listing
import com.sarqyt.model.ListingKind
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.Review
import com.sarqyt.model.UserProfile
import kotlinx.serialization.Serializable

/**
 * Контракт HTTP API Sarqyt App (BACKEND_TZ.md §4).
 *
 * Классы общие для сервера и клиентов: сервер сериализует ровно эти типы,
 * клиенты десериализуют их же. Рассинхрон полей становится ошибкой
 * компиляции, а не багом в рантайме.
 */
object Api {
    const val BASE_PATH = "/api/v1"

    /**
     * Название устройства для списка сессий: «iPhone 14», «Chrome на macOS».
     *
     * Заголовком, а не полем тела, потому что нужен на выдаче токена и при
     * его продлении, а тела у этих запросов разной формы. Значение
     * непроверяемое — показывается человеку, ни на что не влияет.
     */
    const val HEADER_DEVICE_NAME = "X-Device-Name"

    /** `android` / `ios` / `web`. Тоже подсказка для человека, не проверка. */
    const val HEADER_DEVICE_PLATFORM = "X-Device-Platform"

    /**
     * Признаки root/jailbreak на устройстве: `suspect` или ничего.
     *
     * Значение приходит от клиента, то есть подделывается тривиально —
     * ровно тем, кто и так злоупотребляет. Поэтому оно ничего не блокирует
     * и служит одному: пометке в журнале безопасности, по которой человек
     * в панели решает, смотреть ли на этот аккаунт внимательнее.
     */
    const val HEADER_DEVICE_INTEGRITY = "X-Device-Integrity"

    /** Значение [HEADER_DEVICE_INTEGRITY], означающее «есть признаки». */
    const val DEVICE_SUSPECT = "suspect"

    /**
     * Токен устройства для push-уведомлений (FCM). POST — сохранить за
     * вошедшим пользователем, DELETE — забыть при выходе на этом устройстве.
     */
    object Push {
        const val TOKEN = "$BASE_PATH/me/push-token"
    }

    object Auth {
        const val REQUEST_CODE = "$BASE_PATH/auth/request-code"
        const val VERIFY = "$BASE_PATH/auth/verify"
        /** POST — вход по ID-токену Google или Apple, см. [SocialLoginRequest]. */
        const val SOCIAL = "$BASE_PATH/auth/social"
        const val ONBOARDING = "$BASE_PATH/auth/onboarding"
        /** POST — отзывает все токены пользователя, не только текущий. */
        const val LOGOUT = "$BASE_PATH/auth/logout"
        /** POST — revoke this authenticated session; safe to retry after another login. */
        const val LOGOUT_SESSION = "$BASE_PATH/auth/logout-session"
        /** GET — профиль, DELETE — удаление аккаунта (требование Google Play). */
        const val ME = "$BASE_PATH/me"

        /**
         * GET — устройства, на которых выполнен вход.
         *
         * Отдельно от [LOGOUT], который гасит вообще всё: потерянный телефон
         * не повод выкидывать человека из кабинета на рабочем планшете.
         */
        const val SESSIONS = "$BASE_PATH/me/sessions"

        /** DELETE — погасить одну сессию по её идентификатору. */
        fun session(id: String) = "$SESSIONS/$id"
    }

    object Catalog {
        const val VENUES = "$BASE_PATH/venues"
        const val LISTINGS = "$BASE_PATH/listings"
        const val CITIES = "$BASE_PATH/cities"
    }

    /**
     * «Скоро в Sarqyt» — заведения, с которыми договорились.
     *
     * Отдаётся уже отсеянным по городу: обещание снимается сервером,
     * как только заведение появилось в каталоге, — клиенту незачем
     * знать про тех, кто уже подключился.
     */
    object ComingSoon {
        const val ROOT = "$BASE_PATH/coming-soon"
    }

    /** «Новости Sarqyt» на главной: опубликованные посты, свежие первыми. */
    object News {
        const val ROOT = "$BASE_PATH/news"
    }

    /**
     * Чат с поддержкой.
     *
     * Всё под авторизацией: переписка привязана к аккаунту, и отвечать
     * гостю, которого нельзя опознать между запусками, некому и некуда.
     */
    object Support {
        const val ROOT = "$BASE_PATH/support"

        /** Отметить ответы поддержки прочитанными — гасит счётчик в профиле. */
        const val READ = "$ROOT/read"
    }

    /**
     * Отзывы о заведениях.
     *
     * Список открыт всем: витрину смотрят и без входа, а оценка без
     * возможности прочитать, за что она поставлена, ничего не значит.
     * Писать может только тот, у кого есть закрытый заказ, — поэтому
     * [ROOT] под авторизацией, а [forMerchant] нет.
     */
    object Reviews {
        const val ROOT = "$BASE_PATH/reviews"

        /** GET — отзывы одного заведения вместе со средней оценкой. */
        fun forMerchant(merchantId: String) = "$BASE_PATH/merchants/$merchantId/reviews"

        /**
         * GET — отзывы, написанные самим пользователем.
         *
         * Клиенту нужен не столько их текст, сколько список заказов, за
         * которые оценка уже стоит: иначе кнопка «Оценить» предлагается
         * на заказ, оценённый вчера с другого устройства.
         */
        const val MINE = "$BASE_PATH/reviews/mine"
        const val PHOTO = "$ROOT/photo"
        fun report(id: String) = "$ROOT/$id/report"
    }

    object Orders {
        const val ROOT = "$BASE_PATH/orders"
        fun cancel(id: String) = "$ROOT/$id/cancel"

        /** Гость подтверждает получение, отсканировав QR заведения. */
        const val PICKUP_QR = "$ROOT/pickup-qr"
    }

    object Payments {
        const val INIT = "$BASE_PATH/payments/kaspi/init"
        const val WEBHOOK = "$BASE_PATH/payments/kaspi/webhook"

        /**
         * Вебхук I-Pay — отдельным адресом от [WEBHOOK].
         *
         * Не переиспользуем один эндпоинт: у провайдеров разные схемы
         * подписи (у Kaspi в неё входит метка времени, у I-Pay нет) и
         * разные тела. Разбирать «чей это запрос» по форме тела значит
         * выбирать проверку подписи по данным, которые ещё не проверены.
         */
        const val IPAY_WEBHOOK = "$BASE_PATH/payments/ipay/webhook"

        fun status(id: String) = "$BASE_PATH/payments/$id/status"

        /**
         * Отказ покупателя от оплаты: бокс возвращается на витрину сразу,
         * не дожидаясь истечения резерва.
         *
         * Нужен потому, что закрытое окно оплаты никак не отличимо от
         * оплаты, которая ещё идёт: провайдер об уходе покупателя не
         * сообщает, и без явного отказа бокс лежит снятым с витрины все
         * пятнадцать минут резерва.
         */
        fun cancel(id: String) = "$BASE_PATH/payments/$id/cancel"
    }

    /** Мерчант-сторона: кабинет заведения (BACKEND_TZ.md §4.7). */
    object Merchant {
        const val PUSH_TOKEN = "$BASE_PATH/merchant/push/token"
        const val LOGIN = "$BASE_PATH/merchant/login"
        const val LOGOUT = "$BASE_PATH/merchant/logout"
        const val LOGOUT_SESSION = "$BASE_PATH/merchant/logout-session"
        /** GET — состояние кабинета, DELETE — удаление кабинета владельцем (App Store 5.1.1(v)). */
        const val ME = "$BASE_PATH/merchant/me"
        const val LISTINGS = "$BASE_PATH/merchant/listings"
        const val POSITIONS = "$BASE_PATH/merchant/positions"
        const val PUBLICATION_HISTORY = "$BASE_PATH/merchant/publication-history"
        fun listing(id: Int) = "$LISTINGS/$id"
        const val ORDERS = "$BASE_PATH/merchant/orders"
        const val PICKUP = "$BASE_PATH/merchant/orders/pickup"
        fun noShow(id: String) = "$BASE_PATH/merchant/orders/$id/no-show"
        const val PAYOUTS = "$BASE_PATH/merchant/payouts"

        /**
         * GET — отзывы о самом заведении.
         *
         * Отдельно от публичного [Api.Reviews.forMerchant]: кабинету не
         * нужно знать свой идентификатор и подставлять его в адрес — он
         * и так вошёл по токену. А заведение, читающее оценки о себе,
         * не должно для этого ходить по адресу, открытому всему свету.
         */
        const val REVIEWS = "$BASE_PATH/merchant/reviews"
        fun reviewReply(id: String) = "$REVIEWS/$id/reply"
        /**
         * PATCH — заведение правит свою карточку само.
         *
         * До этого название, адрес, фото и номер для выплат заводились
         * при одобрении заявки и менялись только через нас. Партнёры уже
         * работают, у них уже переехала точка и сменился номер Kaspi —
         * писать нам ради каждой такой правки они не будут, они просто
         * останутся с неверными данными на витрине.
         */
        const val PROFILE = "$BASE_PATH/merchant/profile"

        /** GET — QR заведения для выдачи, POST — перевыпуск при утечке. */
        const val PICKUP_QR = "$BASE_PATH/merchant/pickup-qr"
        const val PICKUP_QR_ROTATE = "$PICKUP_QR/rotate"

        /**
         * Загрузка фотографии позиции: multipart, поле `file`.
         *
         * Нужна потому, что ссылку на картинку взять неоткуда: у пекарни
         * фотография блюда лежит в галерее телефона, а не на хостинге,
         * и требовать от неё «вставьте URL» значило требовать сначала
         * завести себе хостинг.
         */
        const val PHOTO = "$BASE_PATH/merchant/photo"

        /**
         * Договор присоединения: сам документ, его состояние и подпись.
         *
         * Без подписанного договора мы возим чужую еду и держим чужие
         * деньги на честном слове: у заведения нет обязательства выдать
         * бокс, у нас — основания удерживать цену за сервис, а спор
         * решать нечем. Поэтому договор — не бумажка «для порядка»,
         * а условие работы.
         *
         * GET  — состояние: номер, редакция, хеш, кто и когда подписал.
         * GET  DOCUMENT — сам PDF, ровно те байты, которые подписываются.
         * POST SIGN — CMS-подпись из NCALayer; проверяет её сервер.
         * GET  SIGNATURE — файл .p7s: его отдают в суд вместе с PDF.
         */
        const val CONTRACT = "$BASE_PATH/merchant/contract"
        const val CONTRACT_DOCUMENT = "$CONTRACT/document"
        const val CONTRACT_SIGN = "$CONTRACT/sign"
        const val CONTRACT_SIGNATURE = "$CONTRACT/signature"

        /**
         * Подписание с телефона через eGov mobile.
         *
         * NCALayer живёт только на компьютере, а половина заведений — это
         * планшет на кассе и телефон владельца. POST заводит одноразовую
         * процедуру подписания и отдаёт QR со ссылкой, GET по токену
         * говорит, чем она кончилась.
         */
        const val CONTRACT_MOBILE_SIGN = "$CONTRACT/mobile-sign"
        fun contractMobileSign(token: String) = "$CONTRACT_MOBILE_SIGN/$token"
    }

    /**
     * Точка, в которую ходит само приложение eGov mobile.
     *
     * Открыта без нашего токена — у чужого приложения его взять негде.
     * Защита в другом: адрес одноразовый, случайный и живёт минуты.
     * Слово `mgovSign` в пути обязательно: eGov mobile открывает по
     * диплинку только такие ссылки.
     */
    const val MGOV_SIGN = "$BASE_PATH/mgovSign"
    fun mgovSign(token: String) = "$MGOV_SIGN/$token"

    /** Раздача загруженных фотографий. Публичная: картинки в карточках. */
    const val MEDIA = "$BASE_PATH/media"

    /**
     * Партнёрский сайт: подключение заведения и всё, чего нет у кабинета
     * со входом по коду, — меню, акции, статистика, команда
     * (см. PartnerContract.kt).
     */
    object Partner {
        const val ROOT = "$BASE_PATH/partner"

        /** Заявка на подключение. Единственный путь без авторизации. */
        const val APPLY = "$ROOT/apply"
        const val REQUEST_CODE = "$ROOT/auth/request-code"
        const val VERIFY = "$ROOT/auth/verify"

        const val TEMPLATES = "$ROOT/templates"
        fun template(id: Long) = "$TEMPLATES/$id"
        fun publishTemplate(id: Long) = "$TEMPLATES/$id/publish"

        const val PROMOTIONS = "$ROOT/promotions"
        fun promotion(id: Long) = "$PROMOTIONS/$id"

        const val STATS = "$ROOT/stats"

        const val STAFF = "$ROOT/staff"
        fun staff(phone: String) = "$STAFF/$phone"
    }

    const val HEALTH = "/health"
    const val INFO = "$BASE_PATH/info"
}

/**
 * Обещанные заведения для одного города, уже без тех, кто подключился.
 * Пустой список — блок «Скоро в Sarqyt» просто не показывается.
 */
@Serializable
data class ComingSoonResponse(val venues: List<com.sarqyt.model.ComingSoonVenue> = emptyList())

/** Лента «Новости Sarqyt». Пустой список — блок на главной не показывается. */
@Serializable
data class NewsResponse(val posts: List<com.sarqyt.model.NewsPost> = emptyList())

/**
 * Режим работы сервера. Клиент спрашивает его на старте, чтобы честно
 * подписать экран оплаты, а не догадываться по своей сборке.
 */
@Serializable
data class ServerInfo(
    val paymentsSimulated: Boolean,
    val smsSimulated: Boolean,
    /**
     * Последняя выложенная в магазины версия клиента, `1.2.0`.
     *
     * Пусто — проверка выключена (или отвечает старый сервер), и приложение
     * ничего про обновление не говорит. Значение сравнивается с версией
     * сборки через [com.sarqyt.model.isOlderVersion], а не по строке.
     */
    val latestAppVersion: String = "",
    /** null — старый общий параметр; пусто — проверка платформы выключена. */
    val latestIosAppVersion: String? = null,
    val minIosAppVersion: String? = null,
    val latestAndroidAppVersion: String? = null,
    val minAndroidAppVersion: String? = null,
    /** Минимумы кабинета Sarqyt Partner: у него свои номера версий. Пусто — не требуем. */
    val minPartnerIosAppVersion: String? = null,
    val minPartnerAndroidAppVersion: String? = null,
    /** Последняя версия Partner в Play: у Google нет публичного lookup, как у Apple. */
    val latestPartnerAndroidAppVersion: String? = null,
    /**
     * Версия, ниже которой клиент дальше не пускают.
     *
     * Нужна не для рекламы новой сборки, а для случая, когда старая
     * физически не работает: сменился формат ответа, отвалился провайдер
     * оплаты. Пусто — обязательных обновлений нет, и это нормальное
     * состояние: блокировать экран стоит только по настоящей причине.
     */
    val minAppVersion: String = "",
    /** Куда вести за обновлением. Клиент выбирает по своей платформе. */
    val appStoreUrl: String = "",
    val playStoreUrl: String = "",
    /**
     * Что нового — по строке на пункт, на трёх языках интерфейса.
     *
     * Текст живёт на сервере, а не в сборке: приложение узнаёт о версии,
     * которой у него ещё нет, и рассказать о её содержимом само не может.
     * Пустой список — покажем общую фразу вместо перечня.
     */
    val appUpdateNotesRu: List<String> = emptyList(),
    val appUpdateNotesKz: List<String> = emptyList(),
    val appUpdateNotesEn: List<String> = emptyList(),
)

// ── Общий формат ошибки ──────────────────────────────────────

@Serializable
data class ApiError(val error: String, val message: String)

/** Коды ошибок, на которые клиент реагирует по-разному. */
object ErrorCode {
    const val INVALID_CODE = "INVALID_CODE"
    const val CODE_EXPIRED = "CODE_EXPIRED"
    const val TOO_MANY_REQUESTS = "TOO_MANY_REQUESTS"
    const val UNAUTHORIZED = "UNAUTHORIZED"
    const val LISTING_NOT_FOUND = "LISTING_NOT_FOUND"
    const val SOLD_OUT = "SOLD_OUT"
    const val PICKUP_WINDOW_PASSED = "PICKUP_WINDOW_PASSED"
    const val ORDER_NOT_FOUND = "ORDER_NOT_FOUND"
    const val ORDER_ALREADY_CLOSED = "ORDER_ALREADY_CLOSED"
    const val PAYMENT_FAILED = "PAYMENT_FAILED"
    const val VALIDATION = "VALIDATION"
    const val INTERNAL = "INTERNAL"

    /**
     * Объекта нет — или он есть, но не принадлежит спрашивающему.
     *
     * Один код на оба случая намеренно: раздельные ответы подтверждали бы
     * чужому, что такая сессия существует.
     */
    const val NOT_FOUND = "NOT_FOUND"

    /**
     * Код не ушёл к человеку: отказал канал доставки, а не мы.
     *
     * Отдельно от [INTERNAL], потому что клиент показывает INTERNAL общей
     * фразой «что-то пошло не так на сервере» — и человек, у которого просто
     * кончился баланс шлюза, читал её вместо «попробуйте через минуту».
     */
    const val DELIVERY_FAILED = "DELIVERY_FAILED"

    /**
     * Для заказа нужен телефон, а его в профиле нет.
     *
     * Отдельно от [VALIDATION], потому что клиент реагирует действием —
     * открывает поле ввода номера и повторяет заказ, — а не просто
     * показывает текст ошибки.
     */
    const val PHONE_REQUIRED = "PHONE_REQUIRED"
    /** IP в блок-листе админки: отличается от 401 — входить бесполезно. */
    const val FORBIDDEN = "FORBIDDEN"

    /**
     * Отзыв за этот заказ уже написан.
     *
     * Отдельно от [VALIDATION]: клиент на него не показывает ошибку, а
     * убирает кнопку «Оценить» — оценка есть, просто список отзывов
     * на устройстве устарел.
     */
    const val ALREADY_REVIEWED = "ALREADY_REVIEWED"

    /**
     * Заказ не даёт права на отзыв: он отменён или ещё не выдан.
     *
     * Оценку ставят за еду, которую забрали. Отменённый заказ — это
     * ничего не случившееся, и оценивать в нём нечего.
     */
    const val REVIEW_NOT_ALLOWED = "REVIEW_NOT_ALLOWED"

    /**
     * Такой код блогера уже заведён.
     *
     * Отдельно от [VALIDATION]: панель на него не показывает «проверьте
     * поля», а говорит, кому код уже принадлежит, — иначе второй менеджер
     * молча перевыпустил бы чужую ссылку на себя.
     */
    const val REFERRAL_CODE_TAKEN = "REFERRAL_CODE_TAKEN"
}

// ── Auth ─────────────────────────────────────────────────────

/**
 * Push-токен устройства.
 *
 * @param platform `ios` или `android`: сервер шлёт через FCM на обе, но
 * формат уведомления у платформ разный.
 * @param marketing согласие на рекламные пуши (новые боксы, рассылки).
 * По умолчанию `false`: закон о рекламе требует предварительного согласия,
 * и старые версии приложения, не знающие о поле, рекламы не получают.
 */
@Serializable
data class PushTokenRequest(val token: String, val platform: String = "", val marketing: Boolean = false)

/** Optional token only identifies a legacy push registration, never the session to revoke. */
@Serializable
data class LogoutSessionRequest(val pushToken: String? = null)

@Serializable
data class RequestCodeRequest(val email: String)

/**
 * [devCode] приходит только когда сервер явно запущен с
 * SMS_CODE_IN_RESPONSE=true — это режим локальной разработки.
 *
 * Раньше поле заполнялось при SMS_SIMULATED=true, то есть и на проде без
 * SMS-провайдера: кто угодно получал код входа на чужой номер тем же
 * запросом, которым его заказывал. Теперь без провайдера код уходит
 * в лог сервера, а не вызывающему.
 */
@Serializable
data class RequestCodeResponse(val ok: Boolean = true, val devCode: String? = null)

@Serializable
data class VerifyRequest(val email: String, val code: String)

/**
 * Вход через Google или Apple.
 *
 * @param provider `google` или `apple`.
 * @param idToken ID-токен, который выдал провайдер на устройстве.
 * Ответ — тот же [AuthResponse], что и у входа по коду.
 */
@Serializable
data class SocialLoginRequest(val provider: String, val idToken: String)

@Serializable
data class AuthResponse(
    val token: String,
    val user: UserProfile,
    /** true — пользователь только что создан, надо показать онбординг. */
    val isNew: Boolean = false
)

/**
 * Сессия на одном устройстве.
 *
 * Отдаётся только своему владельцу и намеренно не содержит ни токена,
 * ни IP: список нужен, чтобы человек узнал своё устройство и погасил
 * чужое, а не чтобы показать ему журнал доступа.
 */
@Serializable
data class SessionDto(
    val id: String,
    /** Непроверяемая строка от клиента: «iPhone 14», «Chrome на macOS». */
    val deviceName: String = "",
    val platform: String = "",
    /** ISO-8601. */
    val issuedAt: String,
    val lastSeenAt: String,
    /** true — та сессия, из которой пришёл этот запрос. Её не гасят случайно. */
    val current: Boolean = false,
    /** Устройство сообщило о признаках root/jailbreak при входе. */
    val suspect: Boolean = false,
)

@Serializable
data class SessionsResponse(val sessions: List<SessionDto> = emptyList())

@Serializable
data class OnboardingRequest(
    val firstName: String,
    val lastName: String = "",
    val gender: Gender? = null,
    val age: Int? = null,
    val city: String? = null,
    /**
     * Телефон для связи. Необязателен и кодом не подтверждается: выдачу
     * опознаёт код заказа и QR, а номер нужен заведению, только чтобы
     * позвонить, если с заказом что-то не так.
     */
    val phone: String? = null
)

@Serializable
data class MeResponse(
    val user: UserProfile,
    val totalSavedMoney: Int = 0,
    val totalSavedCo2: Float = 0f
)

// ── Каталог ──────────────────────────────────────────────────

@Serializable
data class ListingsResponse(val listings: List<Listing>)

@Serializable
data class CityDto(
    val id: String,
    val name: String,
    val subtitle: String,
    val lat: Double,
    val lng: Double,
    /** Сколько заведений сейчас с боксами — сайту нужно для подписи. */
    val activeListings: Int = 0
)

@Serializable
data class CitiesResponse(val cities: List<CityDto>)

// ── Заказы и оплата ──────────────────────────────────────────

@Serializable
data class CreateOrderRequest(val listingId: Int)

/**
 * Заказ ещё не создан: сервер зарезервировал бокс и ждёт оплату.
 * Заказ появляется только после подтверждения платежа — так требует
 * BACKEND_TZ.md §4.3 и так закрывается дыра, при которой заказ
 * создавался в момент открытия Kaspi.
 */
@Serializable
data class PaymentIntent(
    val paymentId: String,
    val amount: Int,
    /** Диплинк в Kaspi. В симулированном и ручном режимах пустой. */
    val kaspiUrl: String = "",
    val simulated: Boolean = false,
    /**
     * Счёт выставит человек через Kaspi Pay, автоматической оплаты нет.
     *
     * Клиент по этому флагу показывает «ждите счёт на свой номер» вместо
     * кнопки «Оплатить»: ссылки, по которой можно заплатить самому,
     * в этом режиме не существует, и рисовать её значит врать.
     */
    val manual: Boolean = false,
    /** На какой номер придёт счёт — чтобы человек знал, куда смотреть. */
    val invoicePhone: String = "",
    /**
     * Сколько минут ещё живёт резерв бокса под этим платежом.
     *
     * Нужно клиенту: до этого и приложение, и сайт опрашивали статус
     * фиксированные три минуты и говорили «оплата не подтвердилась»,
     * пока платёж был жив ещё час с лишним. Сколько именно ждать, знает
     * сервер (ручному режиму нужно время человека у Kaspi Pay), поэтому
     * срок приходит оттуда, а не зашивается в каждый клиент.
     *
     * Ноль означает «сервер не сообщил срок» (старый ответ), а не
     * «истёк»: клиент в этом случае опрашивает статус по своему умолчанию.
     */
    val expiresInMinutes: Int = 0,
    /** Платёжный провайдер, которым закрывается этот платёж. */
    val provider: PaymentProvider = PaymentProvider.KASPI,
    /**
     * Валюта суммы. Поле есть в ответе, чтобы клиент не подставлял «₸»
     * из вёрстки: при появлении второй валюты молчаливый дефолт стал бы
     * ошибкой в чеке, а не в коде.
     */
    val currency: String = KZT
)

@Serializable
data class PaymentStatusResponse(
    val paymentId: String,
    val status: PaymentStatus,
    /** Появляется, когда статус стал SUCCESS. */
    val order: Order? = null,
    /**
     * Сумма платежа по данным сервера — источник истины.
     *
     * Ноль означает «сервер не сообщил сумму» (старый клиент, старый ответ),
     * а не бесплатный заказ: сумму для показа берут отсюда, только если
     * она больше нуля.
     */
    val amount: Int = 0,
    val currency: String = KZT,
    val provider: PaymentProvider = PaymentProvider.KASPI
)

/**
 * Статус платежа. Отдельно от статуса заказа: платёж живёт своей
 * жизнью — может быть возвращён при уже выданном заказе.
 *
 * `SUCCESS`, а не `SUCCEEDED` из общепринятого набора: это значение
 * лежит строкой в колонке `payments.status` у боевой базы и в уже
 * выпущенных клиентах. Переименование ради красоты сломало бы оба.
 *
 * `PROCESSING` — провайдер принял платёж, но ещё не подтвердил его
 * окончательно. Бокс в этот момент уже зарезервирован.
 */
@Serializable
enum class PaymentStatus { PENDING, PROCESSING, SUCCESS, FAILED, REFUNDED }

/**
 * Кто проводит платёж. Хранится в самом платеже: провайдера меняют
 * реже, чем ходят деньги, но по старым платежам должно быть видно,
 * через кого они прошли.
 */
@Serializable
/**
 * Через кого прошли деньги.
 *
 * [IPAY] — QR-оплата Kaspi через шлюз I-Pay: покупатель платит сам
 * по ссылке. [MANUAL] — счёт выставляет человек в Kaspi Pay, и он же
 * отмечает оплату в админке; это запасной путь, когда QR не создался.
 */
enum class PaymentProvider { KASPI, MANUAL, IPAY }

/** Валюта расчётов. Отдельной константой, чтобы не разъезжалась по коду. */
const val KZT = "KZT"

@Serializable
data class OrdersResponse(val orders: List<Order>)

@Serializable
data class OkResponse(val ok: Boolean = true)

// ── Отзывы ───────────────────────────────────────────────────

/**
 * Оценка за конкретный заказ.
 *
 * Заведение в запросе не называется: сервер берёт его из заказа. Иначе
 * оценку можно было бы поставить одному заведению за заказ в другом.
 */
@Serializable
data class CreateReviewRequest(
    val orderId: String,
    /** 1..5; всё остальное сервер отклоняет. */
    val rating: Int,
    val text: String = "",
    val imageUrl: String = "",
)

@Serializable
data class ReviewReplyRequest(val text: String)

@Serializable
data class ReviewsResponse(val reviews: List<Review>)

// ── Мерчант ──────────────────────────────────────────────────

@Serializable
data class MerchantLoginRequest(val code: String)

@Serializable
data class MerchantDto(
    val id: String,
    val name: String,
    val category: Category,
    val city: String,
    val address: String,
    /**
     * Сервисный сбор Sarqyt App: фиксированная сумма, которую платит
     * покупатель сверх цены бокса. Заведение получает цену целиком —
     * из его выручки не удерживается ничего.
     *
     * Поле на заведении, а не одно на всю платформу: отдельным партнёрам
     * условия согласуют индивидуально.
     */
    val serviceFee: Int = DEFAULT_SERVICE_FEE,
    /** Фото заведения: его же видит покупатель в карточке без своего фото. */
    val imageUrl: String = "",
    /**
     * Банковский счёт, на который уходит доля заведения. Пусто — реквизитов
     * нет, и вечерний перевод сделать некуда: кабинет об этом говорит.
     */
    val payoutAccount: PayoutAccountDto = PayoutAccountDto(),
    /** Почта входа в кабинет. Только для показа — меняется через нас. */
    val ownerEmail: String = ""
)

/**
 * Правка карточки заведением.
 *
 * Меняется только то, за что отвечает само заведение: как оно называется,
 * где стоит, как выглядит и куда ему переводить деньги. Город, категория
 * и цена за сервис сюда не входят — первые два меняют место на витрине
 * и в поиске, третья согласована договором.
 *
 * Пустые строки означают «стереть», а не «не трогать»: форма присылает
 * все поля целиком, и молча сохранять половину — верный способ получить
 * заведение с адресом от прошлой точки.
 */
@Serializable
data class UpdateMerchantProfileRequest(
    val name: String,
    val address: String,
    val imageUrl: String = "",
    val payoutAccount: PayoutAccountDto = PayoutAccountDto()
)

/**
 * Куда уходит доля заведения — расчётный счёт его ИП или ТОО.
 *
 * Раньше здесь стоял номер Kaspi. Перевод физлицу по номеру телефона —
 * это перевод человеку, а не заведению: в выписке он не отличим от
 * личного, к договору не привязывается и в расходы у заведения не идёт.
 * Деньги за проданную еду получает юридическое лицо, поэтому и реквизиты
 * тут юридические.
 *
 * Четыре поля, а не один IBAN: банк проводит платёж по паре «счёт + БИН»,
 * а расходятся они чаще, чем кажется — счёт ИП, а БИН чужого ТОО. Кбе не
 * спрашиваем: у ИП и ТОО он всегда 17.
 *
 * Заполняется целиком или никак: половина реквизитов — это платёж,
 * который вернётся через два дня.
 */
@Serializable
data class PayoutAccountDto(
    /** IBAN: KZ и 18 знаков после. Пробелы съедаются при сохранении. */
    val iban: String = "",
    /** БИК банка получателя: CASPKZKA, HSBKKZKX и подобные. */
    val bic: String = "",
    /** БИН ТОО или ИИН предпринимателя — 12 цифр. */
    val bin: String = "",
    /** Получатель, как он записан в банке: «ИП Асанов А.» или «ТОО Тандыр». */
    val name: String = ""
) {
    /** Реквизиты годны к переводу только целиком. */
    val filled: Boolean get() = iban.isNotBlank() && bic.isNotBlank() && bin.isNotBlank() && name.isNotBlank()
}

/**
 * Код назначения платежа для выплаты заведению: «платежи за товары, кроме
 * недвижимости и товаров с КНП 711, 712 и 713».
 *
 * Заведение продаёт еду, мы перечисляем ему выручку за проданное — это
 * платёж за товар, а не за услугу. Услуги (КНП 851–859) не подходят:
 * услугу в этой сделке оказываем мы, и платит за неё покупатель
 * сервисным сбором, а не заведение нам.
 *
 * Здесь, а не на сервере: тот же код показывают бот, панель и файл
 * реестра, и человек, переводящий руками, должен видеть ровно то, что
 * ушло бы в банк файлом.
 */
const val PAYOUT_KNP = "710"

/**
 * Код бенефициара по номеру, на который идёт платёж.
 *
 * Пятый знак двенадцатизначного номера говорит, кто перед нами: у ИИН
 * там день рождения (не больше тройки), у БИН — тип: 4 — юрлицо-резидент,
 * 5 — юрлицо-нерезидент, 6 — ИП или крестьянское хозяйство. ИП банк
 * считает домашним хозяйством: у него тот же КБе, что у физлица.
 */
fun payoutKbe(bin: String): String {
    val digits = bin.filter(Char::isDigit)
    if (digits.length != 12) return "19"
    return when (digits[4]) {
        '4' -> "17"
        '5' -> "27"
        else -> "19"
    }
}

/**
 * Назначение платежа при выплате заведению.
 *
 * @param payoutId номер перевода, если он уже заведён: по нему строку
 *   находят в истории, когда заведение через месяц спрашивает, за что
 *   эти деньги. До отметки перевода номера ещё нет.
 */
fun payoutPurpose(orders: Int, payoutId: String? = null): String = buildString {
    append("Оплата за реализованные товары через сервис Sarqyt, заказов: ").append(orders)
    if (!payoutId.isNullOrBlank()) append(", перевод ").append(payoutId)
    append(". Без НДС")
}

/** Legacy fixed-fee field retained for API compatibility; no longer charged. */
const val DEFAULT_SERVICE_FEE = 0

/** Buyer service fee as a percentage of the box price. */
const val SERVICE_FEE_PERCENT = 15

/** Round the fee for each box to the nearest tenge, with halves rounded up.
 * Legacy merchant base fees are ignored, including for existing merchants.
 */
@Suppress("UNUSED_PARAMETER")
fun serviceFeeFor(price: Int, baseFee: Int = DEFAULT_SERVICE_FEE): Int =
    ((price.coerceAtLeast(0).toLong() * SERVICE_FEE_PERCENT + 50) / 100).toInt()

@Serializable
data class MerchantAuthResponse(val token: String, val merchant: MerchantDto)

@Serializable
data class CreateListingRequest(
    val description: String,
    val price: Int,
    val oldPrice: Int,
    val bags: Int,
    /** YYYY-MM-DD. */
    val date: String,
    /** HH:mm. */
    val from: String,
    val to: String,
    val kind: ListingKind = ListingKind.SURPRISE_BOX,
    /** Название позиции. Обязательно при [ListingKind.ITEM], иначе игнорируется. */
    val title: String = "",
    /**
     * Фото позиции, http(s). Пусто — берётся фото заведения: своего
     * файлового хранилища у нас нет, ссылку партнёр вставляет сам.
     */
    val photoUrl: String = "",
    /** Stable for retries of one publication; empty for older clients. */
    val requestId: String = "",
    /** Второе окно на следующее утро, HH:mm; пусто — его нет. См. [com.sarqyt.api.SavedPosition.morningFrom]. */
    val morningFrom: String = "",
    val morningTo: String = "",
)

/**
 * Правка выставленной позиции.
 *
 * Даты здесь нет: у живой позиции меняются часы внутри её дня, а перенос
 * на другой день — это снять и выставить заново (см. MerchantService.updateListing).
 * Вида (бокс или позиция) тоже нет: он задаётся при публикации и определяет,
 * как карточка называется у гостя.
 */
@Serializable
data class UpdateListingRequest(
    val description: String,
    val price: Int,
    val oldPrice: Int,
    val bags: Int,
    /** HH:mm. */
    val from: String,
    val to: String,
    val title: String = "",
    val photoUrl: String = ""
)

/**
 * QR заведения для выдачи. Гость сканирует его любой камерой и попадает
 * на [url], где подтверждает получение — своего сканера в приложении не
 * нужно, а код остаётся запасным путём.
 *
 * [svg] отдаётся сервером готовым: кабинет — веб-страница, а тащить в неё
 * JS-кодировщик QR ради одной картинки не за что.
 */
@Serializable
data class MerchantPickupQrResponse(
    val token: String,
    val url: String,
    val svg: String
)

/**
 * Загруженная фотография.
 *
 * [url] абсолютный, а не путь: одну и ту же карточку показывают сайт
 * и приложение, и относительная ссылка в приложении никуда бы не вела.
 */
@Serializable
data class PhotoUploadResponse(val url: String)

/** Подтверждение выдачи гостем по QR заведения. */
@Serializable
data class PickupByQrRequest(val token: String)

@Serializable
data class PickupByQrResponse(
    val order: Order,
    /** Название заведения — гостю после сканирования надо увидеть, где он. */
    val merchantName: String
)

@Serializable
data class MerchantOrderDto(
    val id: String,
    val listingId: Int,
    val pickupCode: String,
    val customer: String,
    val pricePaid: Int,
    val status: OrderStatus,
    val window: String,
    val createdAt: String,
    val serviceFee: Int = 0,
    /**
     * Что купили: название позиции, у сюрприз-бокса пустое. Без него
     * заведение видело только имя и сумму и не знало, что выдавать.
     */
    val itemTitle: String = "",
) {
    /**
     * Сколько стоит заказ для заведения — цена позиции без нашего
     * сервисного сбора. [pricePaid] включает сбор, и заведение принимало
     * его за свою цену.
     */
    val itemPrice: Int get() = pricePaid - serviceFee
}

@Serializable
data class MerchantStateResponse(
    val merchant: MerchantDto,
    val listings: List<Listing>,
    val orders: List<MerchantOrderDto>,
    val positions: List<SavedPosition> = emptyList(),
)

@Serializable
data class PickupRequest(val code: String)

@Serializable
data class PayoutsResponse(
    val gross: Int,
    val commission: Int,
    val net: Int,
    val closedOrders: Int,
    /** Уже переведено на счёт заведения — сумма всех переводов. */
    val paid: Int = 0,
    /**
     * Ждёт ближайшего вечернего перевода.
     *
     * Отдельно от [net], потому что это разные вопросы: [net] — сколько
     * заработано всего, [pending] — сколько придёт сегодня. Заведение
     * спрашивает второе, а до появления переводов видело только первое
     * и считало, что деньги уже у него.
     */
    val pending: Int = 0,
    /** История переводов, свежие первыми. */
    val payouts: List<PayoutDto> = emptyList()
)

/**
 * Один перевод заведению.
 *
 * Общий тип для кабинета и панели: заведение смотрит на свои переводы,
 * мы — на все, и это одна и та же строка. Разъехаться двум описаниям
 * одного перевода было бы негде, кроме как в спорах о деньгах.
 */
@Serializable
data class PayoutDto(
    val id: String,
    val merchantId: String,
    val merchant: String,
    /** Сколько ушло заведению, ₸. */
    val amount: Int,
    val orders: Int,
    /** Наша доля по этим заказам: пришла сверх цены и осталась у нас. */
    val commission: Int,
    val paidAt: String,
    /** Счёт получателя на момент перевода — таким он тогда и был. */
    val destination: String = "",
    /** Имя получателя на тот же момент: по нему узнают строку в выписке. */
    val destinationName: String = "",
    val note: String = "",
    /** Где перевод сейчас: в реестре, в банке, на счету или вернулся. */
    val status: PayoutStatus = PayoutStatus.SETTLED,
    /**
     * Реестр, которым перевод ушёл в банк. Пусто — перевод сделан
     * поштучно, до появления реестров.
     */
    val batchId: String = ""
)

/**
 * Где сейчас перевод заведению.
 *
 * Раньше состояния не было вовсе: строка появлялась в момент, когда
 * человек уже отправил деньги из банка, и означала «ушло». Но платёж по
 * неверному счёту возвращается через день-два, а реестр из десятка
 * платежей может не подписаться целиком — и в обоих случаях запись
 * «ушло» становится неправдой, которую нечем исправить.
 *
 * Состояния ровно четыре, и каждое отвечает на вопрос «что сейчас
 * произойдёт, если ничего не делать».
 */
enum class PayoutStatus {
    /**
     * Перевод посчитан и попал в реестр, деньги ещё у нас. Заказы уже
     * закреплены за ним, чтобы не уехать во второй реестр следом.
     */
    PENDING,

    /** Реестр подписан и отдан банку: деньги в пути. */
    SENT,

    /** Нашёлся в выписке по счёту — расчёт закрыт. */
    SETTLED,

    /**
     * Банк вернул платёж. Заказы возвращаются в очередь и уедут
     * следующим реестром — обычно после правки реквизитов.
     */
    RETURNED
}

/**
 * Состояние договора заведения.
 *
 * Промежуточных состояний нет: договор либо ждёт подписи, либо подписан
 * криптографически. «Отправлен на подпись», «на согласовании» и прочие
 * оттенки — это переписка, а не свойство документа.
 */
enum class ContractStatus {
    /** Сформирован и ждёт ЭЦП заведения. */
    PREPARED,

    /** Подписан ЭЦП, подпись проверена сервером. */
    SIGNED
}

/**
 * Договор присоединения глазами кабинета.
 *
 * Самих байт документа здесь нет — они отдаются отдельным запросом:
 * PDF на полсотни килобайт в каждом ответе о состоянии кабинета никому
 * не нужен, а хеш позволяет убедиться, что скачанный файл — тот самый.
 */
@Serializable
data class ContractDto(
    /** Номер договора: он же в письме и в переписке с бухгалтерией. */
    val number: String,
    val status: ContractStatus,
    /** Редакция шаблона: правки юриста создают новую, старые остаются как есть. */
    val templateVersion: String,
    /** SHA-256 подписываемых байт — по нему сверяют скачанный файл. */
    val documentHash: String,
    val createdAt: String,
    val signedAt: String? = null,
    /** Кто подписал — из сертификата, а не из формы. */
    val signerName: String = "",
    /** ИИН или БИН подписавшего — тоже из сертификата. */
    val signerId: String = "",
    /**
     * Проверена ли цепочка до корня НУЦ РК.
     *
     * Доверие подтверждается SIGEX или локальной проверкой корней НУЦ.
     * Новые подписи без подтверждения доверия не принимаются.
     */
    val chainVerified: Boolean = false,
    val sigexDocumentUrl: String = ""
)

/**
 * Подпись из NCALayer: CMS в Base64.
 *
 * Больше ничего не присылается намеренно. Ни кто подписал, ни когда,
 * ни каким ключом — всё это сервер достаёт из самой подписи. Клиент,
 * который сообщает о себе «я подписал», не подписывает ничего.
 */
@Serializable
data class SignContractRequest(val cms: String)

/**
 * Начатое подписание с телефона.
 *
 * QR отдаём готовой картинкой, а не строкой: рисовать его на клиенте —
 * это ещё одна библиотека в бандле ради того, что сервер уже умеет для
 * кода выдачи.
 */
@Serializable
data class MobileSignStartResponse(
    /** По нему кабинет спрашивает, чем кончилось. */
    val token: String,
    /**
     * Ссылка для телефона: открывает eGov mobile сразу на подписании.
     * Кабинет, открытый на самом телефоне, ведёт по ней кнопкой —
     * тогда QR не нужен вовсе.
     */
    val deeplink: String,
    /** Тот же диплинк картинкой — для случая «кабинет на компьютере». */
    val qrSvg: String,
    /** Когда процедура протухнет, ISO. */
    val expiresAt: String,
    val qrPngBase64: String = "",
    val businessDeeplink: String = ""
)

/** Чем кончилось подписание с телефона. */
enum class MobileSignStatus {
    /** Ждём, пока человек подпишет в eGov mobile. */
    WAITING,

    /** Подпись пришла и проверена — договор подписан. */
    SIGNED,

    /** Подпись пришла, но не прошла проверку; причина в [MobileSignStatusResponse.error]. */
    REJECTED,

    /** Процедура протухла: за отведённые минуты никто не подписал. */
    EXPIRED
}

@Serializable
data class MobileSignStatusResponse(
    val status: MobileSignStatus,
    /** Человеческая причина отказа — её показывают в кабинете. */
    val error: String = "",
    /** Договор после подписания: кабинету не нужно ходить за ним отдельно. */
    val contract: ContractDto? = null
)
