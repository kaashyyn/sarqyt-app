package com.sarqyt.viewmodel

import com.sarqyt.platform.DeviceLocation
import com.sarqyt.push.PushRegistration
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sarqyt.data.PersistedState
import com.sarqyt.data.SarqytStore
import com.sarqyt.api.ReferralSource
import com.sarqyt.api.ServerInfo
import com.sarqyt.api.SessionDto
import com.sarqyt.api.SupportThreadResponse
import com.sarqyt.referral.Referrals
import com.sarqyt.referral.readInstallReferrer
import com.sarqyt.model.Category
import com.sarqyt.model.City
import com.sarqyt.model.resolveAppUpdate
import com.sarqyt.model.PublishedIosRelease
import com.sarqyt.ui.i18n.Lang
import com.sarqyt.model.Gender
import com.sarqyt.model.Listing
import com.sarqyt.model.matchesQuery
import com.sarqyt.model.searchScore
import com.sarqyt.model.MerchantReviews
import com.sarqyt.model.Order
import com.sarqyt.model.Review
import com.sarqyt.model.REVIEW_RATINGS
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.UserProfile
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.KZT
import com.sarqyt.api.PaymentStatus
import com.sarqyt.network.CheckoutResult
import com.sarqyt.network.SarqytApi
import com.sarqyt.network.SarqytApiException
import com.sarqyt.ui.AppConfig
import com.sarqyt.platform.loadAvatar
import com.sarqyt.platform.saveAvatar
import com.sarqyt.platform.BiometricAuth
import com.sarqyt.platform.nowEpochSeconds
import com.sarqyt.platform.GeoPoint
import com.sarqyt.platform.currentLocation
import com.sarqyt.platform.locationPermissionGranted
import com.sarqyt.platform.cancelReminder
import com.sarqyt.platform.devicePlatform
import com.sarqyt.platform.ensureNotificationPermission
import com.sarqyt.platform.notificationPermissionGranted
import com.sarqyt.platform.openNotificationSettings
import com.sarqyt.platform.scheduleReminder
import com.sarqyt.platform.pickPhoto
import com.sarqyt.platform.scanQrCode
import com.sarqyt.ui.i18n.t
import com.sarqyt.data.SessionLogouts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

/** Как часто спрашивать сервер, оплачен ли платёж. */
private const val PAYMENT_POLL_INTERVAL_MS = 4_000L

/** Пока витрина открыта, новые боксы из кабинета появляются не позже этого интервала. */
private const val CATALOG_REFRESH_INTERVAL_MS = 15_000L

/**
 * Опрос заказов. Каждый опрос — три запроса (заказы, свои отзывы, ответы
 * поддержки), и это половина всей нагрузки открытого приложения. Часто
 * нужно, только пока есть заказ к выдаче: заведение вот-вот отметит его
 * выданным. Без такого заказа новость может быть одна — заказ с сайта
 * под тем же аккаунтом, и минута для неё не задержка.
 */
private const val ORDERS_REFRESH_INTERVAL_MS = 8_000L
private const val ORDERS_IDLE_REFRESH_INTERVAL_MS = 60_000L

/**
 * Как часто перечитывать переписку с поддержкой, пока чат открыт.
 *
 * Чаще каталога: в открытом чате ждут ответа прямо сейчас, и десять
 * секунд тишины после «сейчас посмотрю» — это уже долго. Опрос идёт
 * только с открытым экраном и только на переднем плане; закрыли чат —
 * запросы прекращаются.
 */
private const val SUPPORT_POLL_INTERVAL_MS = 5_000L

/**
 * Как часто сверять витрину с часами.
 *
 * Отдельно от запроса каталога: тот ходит в сеть, а этот только смотрит
 * на время. Без сети и в самолётном режиме бокс со вчерашним окном выдачи
 * всё равно исчезает с экрана, а не висит до следующего удачного ответа.
 */
private const val EXPIRY_TICK_MS = 30_000L

/** Сколько ждать оплату, если сервер не сообщил срок резерва. */
private const val DEFAULT_PAYMENT_WAIT_MINUTES = 15

/**
 * За сколько до закрытия окна выдачи напоминать о заказе.
 *
 * Сорок пять минут — это время дойти или доехать через полгорода, и при
 * этом ещё не «сразу после оплаты»: окна выдачи у заведений обычно
 * длиной в два-три часа.
 */
private const val REMINDER_BEFORE_SECONDS = 45L * 60

/** Больше одного бокса в одни руки корзина не даёт: их и так мало. */
internal const val MAX_QTY_PER_BOX = 5

data class SarqytUiState(
    val listings: List<Listing> = emptyList(),
    val venues: List<com.sarqyt.model.Venue> = emptyList(),
    /**
     * «Скоро в Sarqyt» для выбранного города. Приходит с сервера уже без
     * тех, кто успел подключиться, — приложение только рисует.
     */
    val comingSoon: List<com.sarqyt.model.ComingSoonVenue> = emptyList(),
    /** «Новости Sarqyt» на главной. */
    val news: List<com.sarqyt.model.NewsPost> = emptyList(),
    /** Сервер отказал в оплате без телефона — показать окно ввода номера. */
    val phoneRequired: Boolean = false,
    /** Платёж создан и ждёт денег, даже если окно оплаты свёрнуто. */
    val awaitingPayment: Boolean = false,
    val orders: List<Order> = emptyList(),
    val selectedCategory: Category = Category.ALL,
    /**
     * Что набрано в поиске сверху. Пустая строка — обычная витрина.
     *
     * Фильтрует уже загруженный каталог, а не ходит в сеть на каждую
     * букву: города небольшие, весь список города и так лежит в памяти,
     * и выдача успевает за набором даже там, где сети почти нет.
     */
    val query: String = "",
    val selectedListing: Listing? = null,
    val selectedCity: City = City.DEFAULT,
    val isLoading: Boolean = false,
    val isPaymentLoading: Boolean = false,
    val connectionStatus: ConnectionStatus = ConnectionStatus.LOADING,
    val errorMessage: String? = null,
    /** true, пока состояние поднимается из хранилища — на это время держим splash. */
    val isRestoring: Boolean = true,
    // Auth / onboarding / profile
    val appStage: AppStage = AppStage.GUEST,
    /**
     * Ненулевое значение — поверх приложения показан вход, и здесь лежит
     * причина. Не отдельный этап: под экраном входа остаётся витрина со
     * всем своим состоянием, и «назад» возвращает ровно туда, откуда пришли.
     */
    val authPrompt: AuthPrompt? = null,
    val isAuthLoading: Boolean = false,
    /** `apple` или `google` — чья кнопка входа ждёт ответа; null — ничья. */
    val socialProvider: String? = null,
    val user: UserProfile = UserProfile(),
    /** Фото профиля с устройства; `null` — не выбрано. */
    val avatar: ByteArray? = null,
    /** Заполняется, когда сервер работает с SMS_SIMULATED: код видно прямо в UI. */
    val devCode: String? = null,
    val codeSent: Boolean = false,
    /**
     * Устройства, на которых выполнен вход. Пусто, пока список не открывали:
     * грузится по открытию экрана, а не при каждом запуске — смотрят его
     * редко, а запрос стоит как любой другой.
     */
    val sessions: List<SessionDto> = emptyList(),
    val isSessionsLoading: Boolean = false,
    /** Сервер подтвердил, что оплата симулируется — экран оплаты скажет это честно. */
    val paymentsSimulated: Boolean = false,
    /**
     * Бокс зарезервирован, счёт выставляет человек через Kaspi Pay.
     *
     * Пока не null, экран оплаты показывает номер, на который придёт счёт,
     * вместо кнопки «Оплатить»: платить по ссылке в этом режиме негде.
     */
    val pendingInvoice: PendingInvoice? = null,
    /** Визуальный этап оплаты: единый для QR и ручного счёта. */
    val paymentFlow: PaymentFlow = PaymentFlow.IDLE,
    /**
     * Одноразовый сигнал «заказ оформлен» с его идентификатором.
     *
     * Экран оплаты закрывается по нему, а не сразу после нажатия: в ручном
     * режиме между нажатием и заказом проходит время человека у Kaspi Pay,
     * и закрывать шторку в этот момент значит терять номер для счёта
     * с единственного места, где он показан.
     */
    val orderPlacedEvent: String? = null,
    /**
     * Одноразовый сигнал «открой страницу оплаты».
     *
     * Ссылку выдаёт провайдер при создании платежа, а открывает её экран:
     * из модели браузер не позвать. Событие, а не поле состояния — иначе
     * поворот экрана открывал бы Kaspi заново.
     */
    val checkoutUrlEvent: String? = null,
    // Settings
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Язык интерфейса. Меняется в профиле и переживает перезапуск. */
    val language: Lang = Lang.RU,
    val notificationsEnabled: Boolean = true,
    /**
     * Рекламные пуши «Новые боксы рядом». Это реклама в смысле закона
     * о рекламе: только по предварительному согласию, поэтому по умолчанию
     * выключено и включается отдельным тумблером в профиле.
     */
    val newBoxPushEnabled: Boolean = false,
    /**
     * Разрешение системы. Без него включённый в приложении флаг ничего
     * не значит: телефон не покажет ни одного уведомления.
     */
    val notificationPermission: Boolean = false,
    val biometricEnabled: Boolean = false,
    val storageNoticeAccepted: Boolean = false,
    /** Карточку про геолокацию уже показывали — ответом или закрытием. */
    val locationPromptSeen: Boolean = false,
    /**
     * Приветствие с котом и кнопкой «Войти» уже видели. Показывается гостю
     * один раз: дальше витрина открывается сразу, а вход зовут действия.
     */
    val welcomeSeen: Boolean = false,
    // ── Где человек, что он любит и что набрал ──
    /**
     * Координаты человека. `null` — разрешения нет или точку не дали;
     * тогда расстояние считается от центра города, как раньше.
     */
    val userLocation: GeoPoint? = null,
    /** Улица и дом последней точки, если платформа умеет их назвать. */
    val userAddress: String? = null,
    /** Жалобы на отзывы в этой сессии: что отправлено, что идёт, что не ушло. */
    val reviewReports: ReviewReportState = ReviewReportState(),
    /** Идёт запрос геопозиции: кнопка «рядом со мной» показывает ожидание. */
    val locatingUser: Boolean = false,
    /** Избранные заведения — ключи `Listing.venueKey`. */
    val favourites: Set<String> = emptySet(),
    /** Показывать на витрине только избранные заведения. */
    val favouritesOnly: Boolean = false,
    val cart: List<CartLine> = emptyList(),
    /** Оформление корзины: сколько боксов уже оплачено из скольких. */
    val checkout: CheckoutProgress? = null,
    // ── Отзывы ──
    /**
     * Отзывы заведения, чья карточка открыта. Грузятся вместе с
     * открытием карточки; null — ещё не пришли или карточка закрыта.
     */
    val venueReviews: MerchantReviews? = null,
    val venueReviewsLoading: Boolean = false,
    /**
     * Свои отзывы. Нужны экрану заказов, чтобы не предлагать оценить
     * то, что уже оценено с другого устройства.
     */
    val myReviews: List<Review> = emptyList(),
    /** Заказ, который сейчас оценивают. null — окно отзыва закрыто. */
    val reviewTarget: Order? = null,
    val reviewSending: Boolean = false,
    val reviewPhotoUrl: String = "",
    val reviewPhotoUploading: Boolean = false,
    /** Отзыв только что опубликован: экран показывает благодарность. */
    val reviewSentEvent: Boolean = false,
    /** Гость отсканировал QR заведения и заказ закрылся: название заведения для подтверждения. */
    val pickupConfirmedAt: String? = null,
    /**
     * Заведения, о новых боксах которых просили сообщить — ключи `Listing.venueKey`.
     *
     * Не то же, что [favourites]: избранное прячет с витрины всё остальное,
     * а подписка ничего не прячет. Человек, следящий за одной пекарней,
     * не должен ради этого терять из виду остальной город.
     */
    val venueAlerts: Set<String> = emptySet(),
    val newBoxNotifications: List<Listing> = emptyList(),
    /**
     * Вышла версия новее той, что установлена. `null` — обновляться не с чего
     * или человек уже сказал «позже» про эту самую версию.
     */
    val appUpdate: AppUpdate? = null,
    /** Остаётся доступным по кнопке даже после «Позже». */
    val availableUpdate: AppUpdate? = null,
    /**
     * Заведение, чья страница открыта. `null` — страницы нет на экране.
     *
     * Хранится сам бокс, а не ключ: со страницы нужны название, адрес,
     * координаты и фото, а они лежат в любой карточке этого заведения.
     * Отдельно от [selectedListing]: карточка бокса и страница заведения
     * открываются друг из друга и какое-то время живут одновременно.
     */
    val selectedVenue: Listing? = null,
    /**
     * Переписка с поддержкой. null — ещё не загружали; пустой `ticketId`
     * внутри — человек открыл чат, но ничего не написал.
     */
    val supportThread: SupportThreadResponse? = null,
    val supportLoading: Boolean = false,
    val supportSending: Boolean = false,
    /**
     * Непрочитанные ответы поддержки — красная точка на строке в профиле.
     *
     * Считается сервером и обновляется вместе с заказами: пуш-уведомлений
     * у нас пока нет, и узнать об ответе человек иначе не может.
     */
    val supportUnread: Int = 0,
) {
    /**
     * Уведомления действительно будут приходить: включены в приложении
     * и разрешены системой. Кнопки показывают это, а не один флаг: флаг
     * включён по умолчанию, и главная писала «Уведомления включены»
     * человеку, у которого разрешения никто не спрашивал.
     */
    val notificationsOn: Boolean get() = notificationsEnabled && notificationPermission

    /** Свои отзывы по номеру заказа: экран заказов ищет в них по id. */
    val reviewsByOrder: Map<String, Review> get() = myReviews.associateBy { it.orderId }

    /**
     * Накопленная экономия считается по самим заказам, а не отдельным
     * счётчиком. Раньше счётчик рос при заказе и не уменьшался при отмене,
     * поэтому «сэкономлено» можно было накрутить отменами.
     */
    val totalSavedMoney: Int get() = orders.filter { it.status.countsTowardsSavings }.sumOf { it.savedMoney }
    val totalSavedCo2: Float get() = orders.filter { it.status.countsTowardsSavings }.map { it.savedCo2Kg }.sum()

    /** Бейдж на вкладке заказов: только те, что ещё ждут выдачи. */
    /** Человек смотрит приложение без входа. */
    val isGuest: Boolean get() = appStage == AppStage.GUEST

    val activeOrderCount: Int get() = orders.count { it.status == OrderStatus.ACTIVE }

    /** Идёт ли поиск: по этому признаку витрина уступает место выдаче. */
    val isSearching: Boolean get() = query.isNotBlank()

    /**
     * От какой точки считать расстояние до бокса.
     *
     * Своя геопозиция, а если её нет — центр города. Раньше центр города
     * был единственным вариантом, и «в 4 км» означало «в 4 км от площади».
     */
    val origin: GeoPoint get() = userLocation ?: GeoPoint(selectedCity.lat, selectedCity.lng)

    fun isFavourite(listing: Listing): Boolean = listing.venueKey in favourites

    /** Просили ли сообщать о новых боксах этого заведения. */
    fun isVenueAlerted(venueKey: String): Boolean = venueKey in venueAlerts

    /**
     * Всё, что заведение выставило сейчас, — для его страницы.
     *
     * Берётся из уже загруженного каталога, а не отдельным запросом:
     * страница открывается с карточки бокса, то есть каталог к этому
     * моменту заведомо в памяти, и лишний круг по сети только задержал бы
     * экран, который можно показать мгновенно.
     */
    fun venueListings(venueKey: String): List<Listing> =
        listings.filter { it.venueKey == venueKey }

    val cartCount: Int get() = cart.sumOf { it.qty }

    /** Сумма к оплате: цена бокса плюс сервисный сбор, как и на сервере. */
    val cartTotal: Int get() = cart.sumOf { it.listing.totalPrice * it.qty }

    /**
     * Что показывать на витрине и на карте.
     *
     * Без запроса — весь загруженный каталог. С запросом — совпавшее,
     * сначала самое осмысленное, а при равном весе выше те, у кого
     * больше осталось: их точно ещё можно забрать. Правило совпадения
     * общее с сайтом (`core/model/ListingSearch.kt`).
     */
    fun visibleListings(categoryTitle: (Category) -> String): List<Listing> {
        val categoryListings = listings.filter { selectedCategory == Category.ALL || it.category == selectedCategory }
        val base = if (favouritesOnly) categoryListings.filter(::isFavourite) else categoryListings
        if (!isSearching) return base
        return base
            .filter { it.matchesQuery(query, extra = categoryTitle(it.category)) }
            .sortedWith(
                compareByDescending<Listing> { it.searchScore(query, extra = categoryTitle(it.category)) }
                    .thenByDescending { it.bagsLeft }
            )
    }
}

/**
 * Строка корзины: бокс и сколько его берут.
 *
 * Хранится сам бокс, а не только номер: корзина показывает цену, остаток
 * и время выдачи, и ходить за ними в каталог на каждую перерисовку было
 * бы лишней работой. Свежесть поддерживает [SarqytViewModel.syncCart].
 */
data class CartLine(val listing: Listing, val qty: Int)

/**
 * Жалобы на отзывы, отправленные в этой сессии.
 *
 * @param reported отзывы, на которые жалоба уже принята сервером
 * @param sending отзыв, жалоба на который отправляется прямо сейчас
 * @param failedId отзыв, жалоба на который не ушла, и [failedMessage] — почему
 */
data class ReviewReportState(
    val reported: Set<String> = emptySet(),
    val sending: String? = null,
    val failedId: String? = null,
    val failedMessage: String? = null,
)

/**
 * Обновление, о котором стоит сказать.
 *
 * [required] — старая сборка объявлена неработоспособной, и экран не
 * закрывается: это не реклама новой версии, а признание, что эта уже
 * не работает. Обычное обновление всегда можно отложить.
 */
typealias AppUpdate = com.sarqyt.model.AppUpdate

/**
 * Ход оформления корзины.
 *
 * Боксы оплачиваются по одному — у каждого свой платёж и свой код выдачи,
 * — поэтому человеку показывается «2 из 3», а не безымянный спиннер.
 */
data class CheckoutProgress(val done: Int, val total: Int)

/**
 * Ожидание счёта в Kaspi Pay: бокс уже зарезервирован, денег ещё нет.
 *
 * @param phone номер, на который человек из заведения выставит счёт
 * @param expiresInMinutes сколько резерв бокса ещё продержится; приходит
 *   с сервера, потому что срок зависит от режима оплаты, а не от клиента
 */
data class PendingInvoice(
    val paymentId: String,
    val amount: Int,
    val currency: String,
    val phone: String,
    val expiresInMinutes: Int,
) {
    /**
     * Знак валюты для показа. Берётся из ответа сервера, а не из вёрстки:
     * при появлении второй валюты «₸» из разметки стал бы ошибкой в чеке.
     */
    val currencySymbol: String get() = if (currency == KZT) "₸" else currency
}

enum class ConnectionStatus { LOADING, ONLINE, OFFLINE }

enum class PaymentFlow { IDLE, WAITING, SUCCESS }

/**
 * Где сейчас находится человек.
 *
 * [GUEST] — приложение открыто без входа: витрина, карта, карточки боксов
 * и настройки доступны всем. Вход спрашивается только там, где без аккаунта
 * действие невозможно — заказ, билеты, личные данные. Так требует App Store
 * Review Guideline 5.1.1(v): регистрацию можно требовать только под то,
 * что действительно привязано к аккаунту.
 */
enum class AppStage { GUEST, ONBOARDING, MAIN }

/**
 * Зачем в этот раз просят войти. От причины зависит только подпись на
 * экране входа: человек должен понимать, какое его действие упёрлось в аккаунт.
 */
enum class AuthPrompt { ORDER, TICKETS, PROFILE }

enum class ThemeMode(val displayName: String) {
    LIGHT("Светлая"),
    DARK("Тёмная"),
    SYSTEM("Системная")
}

/** Суффикс id напоминания об открытии окна выдачи. */
private const val START_REMINDER_SUFFIX = "-start"

/** Точку перечитываем при возврате в приложение, если ей больше пяти минут. */
private const val RELOCATE_AFTER_SECONDS = 300L

class SarqytViewModel(private val store: SarqytStore) : ViewModel() {

    /**
     * Очередь на запись состояния. Сохраняем часто — после каждого
     * обновления заказов, — а писать нужно только последнее: старые снимки
     * конфлейтятся. Запись идёт одним потребителем вне главного потока,
     * так что JSON заказов и файл не отнимают кадры у прокрутки, а более
     * старый снимок не может лечь поверх нового.
     *
     * `null` — стереть всё при выходе. Очистка идёт той же очередью:
     * иначе снимок, записанный до выхода, мог бы лечь уже после неё
     * и вернуть на устройство токен и чужие заказы.
     *
     * Объявлена первой: `init` ниже уже читает её и зовёт [persist].
     */
    private val persistQueue = Channel<PersistedState?>(Channel.UNLIMITED)

    private var token: String? = null

    /** Когда последний раз брали точку — секунды эпохи. */
    private var locatedAt: Long = 0

    /** Какой push-токен уже записан на сервер за текущей сессией. */
    private var registeredPushToken: String? = null

    private val api = SarqytApi(
        baseUrl = AppConfig.apiBaseUrl,
        tokenProvider = { token },
    )

    private val _uiState = MutableStateFlow(SarqytUiState())
    val uiState: StateFlow<SarqytUiState> = _uiState.asStateFlow()

    /**
     * Видно ли приложение сейчас на экране. Ставит хост (см. `SarqytApp`).
     *
     * Нужен опросу платежа: пока человек ушёл платить в Kaspi или просто
     * свернул приложение, спрашивать сервер каждые четыре секунды незачем —
     * это радио, батарея и трафик впустую. Ожидание при этом не обрывается:
     * вернулся в приложение — сразу спрашиваем снова.
     */
    private val appActive = MutableStateFlow(true)

    /** Новый запрос каталога отменяет старый, чтобы медленный ответ не затёр свежий фильтр. */
    private var listingsLoadJob: Job? = null

    /** То же для отзывов: карточки листают быстрее, чем отвечает сеть. */
    private var venueReviewsJob: Job? = null

    /** Опрос переписки с поддержкой. Живёт ровно столько, сколько открыт чат. */
    private var supportPollJob: Job? = null
    private var ordersRefreshJob: Job? = null
    private var remindersReconciled = false
    private val reviewRefreshGate = com.sarqyt.network.RefreshGate(60_000)
    private val supportRefreshGate = com.sarqyt.network.RefreshGate(30_000)
    private val newListingTracker = com.sarqyt.model.NewListingTracker()

    /** Приложение вышло на передний план или ушло с него. */
    fun setAppActive(active: Boolean) {
        val resumed = active && !appActive.value
        appActive.value = active
        // Витрина обновляется и без входа: гость смотрит тот же каталог.
        // `refreshOrders` сам молчит, пока токена нет.
        if (resumed && _uiState.value.appStage != AppStage.ONBOARDING) {
            reviewRefreshGate.invalidate()
            supportRefreshGate.invalidate()
            loadListings(showLoading = false)
            refreshOrders()
        }
        if (resumed) {
            viewModelScope.launch { retryLogouts() }
            refreshAppUpdate()
            refreshNotificationPermission()
        }
        // Человек мог уйти на другую улицу, пока приложение было свёрнуто:
        // расстояния от старой точки врали бы. Не чаще раза в пять минут.
        if (resumed && _uiState.value.userLocation != null && nowEpochSeconds() - locatedAt > RELOCATE_AFTER_SECONDS) {
            locateSilentlyIfAllowed()
        }
    }

    private var lastServerInfo: ServerInfo? = null
    private var publishedIosRelease: PublishedIosRelease? = null
    private var updateCheckJob: Job? = null
    private var nextUpdateCheckAt = 0L
    private var updateOpenedVersion = ""

    init {
        viewModelScope.launch {
            while (true) {
                appActive.first { it }
                retryLogouts()
                delay(30_000)
            }
        }
        refreshNotificationPermission()
        viewModelScope.launch(Dispatchers.Default) {
            for (state in persistQueue) {
                try {
                    if (state == null) store.clear() else {
                        store.save(state)
                        // The completed form is removed only after its data is on disk.
                        if (state.onboardingDone && _uiState.value.appStage == AppStage.MAIN) {
                            com.sarqyt.platform.FormDraftStorage.remove("consumer.onboarding")
                        }
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    _uiState.update { it.copy(errorMessage = "Не удалось сохранить защищённые данные. Повторите запуск приложения.") }
                }
            }
        }
        viewModelScope.launch {
            try { restoreSession() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                token = null
                _uiState.update { it.copy(isRestoring = false, appStage = AppStage.GUEST,
                    errorMessage = "Не удалось открыть защищённые данные. Повторите запуск приложения.") }
            }
            // После restoreSession: код с прошлого запуска уже поднят
            // с диска, и подписка увидит его сразу.
            trackReferrals()
            // Проверка версии не задерживает каталог при медленном ответе Apple.
            refreshAppUpdate()
            if (_uiState.value.appStage == AppStage.MAIN) {
                refreshProfile()
                refreshOrders()
            }
            loadListings()
            loadComingSoon()
            loadNews()
            // Разрешение выдали в прошлый раз — спрашивать снова незачем,
            // и витрина сразу открывается отсортированной по расстоянию.
            locateSilentlyIfAllowed()
        }

        // Retry registration after network failures and honour both the app setting and OS permission.
        viewModelScope.launch {
            var synced: List<Any>? = null
            while (true) {
                appActive.first { it }
                val session = token
                val push = PushRegistration.token.value
                if (session != null && push != null && _uiState.value.appStage != AppStage.GUEST) {
                    val allowed = _uiState.value.notificationsEnabled && notificationPermissionGranted()
                    val marketing = allowed && _uiState.value.newBoxPushEnabled
                    val desired = listOf(session, push.value, allowed, marketing)
                    if (desired != synced) {
                        try {
                            if (allowed) api.registerPushToken(push.value, push.platform, session, marketing)
                            else api.unregisterPushToken(push.value, session)
                            synced = desired
                            registeredPushToken = if (allowed) push.value else null
                        } catch (e: CancellationException) { throw e } catch (_: Exception) { }
                    }
                } else synced = null
                delay(5_000)
            }
        }

        viewModelScope.launch {
            DeviceLocation.address.collect { address ->
                _uiState.update { it.copy(userAddress = if (it.userLocation != null) address else null) }
            }
        }

        // Нажали на пуш о новом боксе — показываем его. Если каталог ещё
        // не загружен или бокс уже сняли, открываем страницу заведения.
        viewModelScope.launch {
            PushRegistration.opened.collect { opened ->
                if (opened == null) return@collect
                var listing = _uiState.value.listings.firstOrNull { it.id == opened.listingId }
                if (listing == null) {
                    loadListings(showLoading = false)
                    listingsLoadJob?.join()
                    listing = _uiState.value.listings.firstOrNull { it.id == opened.listingId }
                }
                if (listing != null) {
                    selectListing(listing)
                } else {
                    _uiState.value.venues.firstOrNull { it.id == opened.merchantId }?.let { openVenue(it.asProfile()) }
                }
                PushRegistration.consumeOpened()
            }
        }

        // Публикация в кабинете записывается на сервер сразу. Пока покупатель
        // смотрит приложение, тихо перечитываем каталог: без спиннера и без
        // расхода батареи в фоне. WebSocket ради редких публикаций здесь был
        // бы сложнее и прожорливее, а задержка до 15 секунд для витрины мала.
        viewModelScope.launch {
            while (true) {
                appActive.first { it }
                delay(CATALOG_REFRESH_INTERVAL_MS)
                if (appActive.value && _uiState.value.appStage != AppStage.ONBOARDING) {
                    loadListings(showLoading = false)
                    refreshAppUpdate()
                }
            }
        }

        // Заказ может быть оформлен на сайте под тем же аккаунтом или его
        // статус может изменить заведение. Пока приложение на экране,
        // подхватываем это автоматически; в фоне сеть и батарею не тратим.
        viewModelScope.launch {
            while (true) {
                appActive.first { it }
                val waitingPickup = _uiState.value.orders.any { it.status == OrderStatus.ACTIVE }
                delay(if (waitingPickup) ORDERS_REFRESH_INTERVAL_MS else ORDERS_IDLE_REFRESH_INTERVAL_MS)
                if (appActive.value && _uiState.value.appStage == AppStage.MAIN) {
                    refreshOrders()
                }
            }
        }

        // Срок службы карточки. Витрину фильтрует сервер, но список живёт
        // в памяти приложения: телефон пролежал ночь в кармане — и человек
        // открывает вчерашние боксы, которые заведение выдавало в девять.
        viewModelScope.launch {
            while (true) {
                appActive.first { it }
                dropExpired()
                delay(EXPIRY_TICK_MS)
            }
        }
    }

    /**
     * Убрать со всех экранов боксы с закрывшимся окном выдачи.
     *
     * Открытая карточка закрывается вместе со списком: остаться на экране
     * бокса, которого больше нет, значит нажать «Забрать» и получить отказ
     * сервера вместо покупки. Исключение — начатая оплата: там бокс уже
     * забронирован, и закрыть шторку под человеком, который ждёт счёт,
     * хуже, чем показать ему просроченное окно.
     */
    private fun dropExpired() {
        val now = nowEpochSeconds()
        _uiState.update { state ->
            val alive = state.listings.filterNot { it.isExpiredAt(now) }
            val paying = state.pendingInvoice != null || state.isPaymentLoading
            val selected = state.selectedListing?.takeUnless { !paying && it.isExpiredAt(now) }
            if (alive.size == state.listings.size && selected === state.selectedListing) {
                state
            } else {
                state.copy(listings = alive, selectedListing = selected)
            }
        }
    }

    // ── Персистентность ───────────────────────────────────

    /** Refill a missing/damaged private cache, preserving the offline copy on network failure. */
    private fun refreshProfile() {
        val session = token ?: return
        viewModelScope.launch {
            try {
                val me = api.me()
                if (token != session) return@launch
                _uiState.update { it.copy(user = me.user) }
                persist()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Orders handle expired sessions; keep cached data while offline. */ }
        }
    }

    private suspend fun restoreSession() {
        val (saved, avatar) = withContext(Dispatchers.Default) {
            store.load() to runCatching { loadAvatar() }.getOrNull()
        }
        newListingTracker.restore(saved.seenListings)
        token = saved.token.ifBlank { null }
        _uiState.update {
            it.copy(
                isRestoring = false,
                appStage = when {
                    // Нет токена — не экран входа, а гостевая витрина.
                    !saved.signedIn || saved.token.isBlank() -> AppStage.GUEST
                    !saved.onboardingDone -> AppStage.ONBOARDING
                    else -> AppStage.MAIN
                },
                user = saved.user,
                avatar = if (saved.token.isNotBlank()) avatar else null,
                selectedCity = City.ALL.find { c -> c.id == saved.cityId } ?: City.DEFAULT,
                themeMode = runCatching { ThemeMode.valueOf(saved.themeMode) }.getOrDefault(ThemeMode.SYSTEM),
                language = runCatching { Lang.valueOf(saved.language) }.getOrDefault(Lang.RU),
                notificationsEnabled = saved.notificationsEnabled,
                newBoxPushEnabled = saved.newBoxPushEnabled,
                biometricEnabled = saved.biometricEnabled,
                storageNoticeAccepted = saved.storageNoticeAccepted,
                // Разрешение уже есть — спрашивать не о чем, карточка не нужна.
                locationPromptSeen = saved.locationPromptSeen || locationPermissionGranted(),
                // Приветствие гость видит при каждом запуске, пока не вошёл:
                // сохранённая отметка «уже видел» прятала его навсегда после
                // первого «Посмотреть без входа».
                welcomeSeen = false,
                orders = saved.orders,
                favourites = saved.favourites,
                venueAlerts = saved.venueAlerts,
                newBoxNotifications = saved.newBoxNotifications.filterNot { box -> box.isExpiredAt(nowEpochSeconds()) },
            )
        }
        // Сами боксы подставит первый же ответ каталога: в файле лежат
        // только номера и количества.
        restoredCart = saved.cart

        installReferrerChecked = saved.installReferrerChecked
        if (saved.pendingReferral.isNotBlank()) {
            Referrals.restore(
                saved.pendingReferral,
                runCatching { ReferralSource.valueOf(saved.pendingReferralSource) }
                    .getOrDefault(ReferralSource.MANUAL),
            )
        }
    }

    // ── Реферальные ссылки ────────────────────────────────

    /** Play Install Referrer уже спрашивали в этой установке. */
    private var installReferrerChecked = false

    /**
     * Узнать код блогера и привязать его, когда будет к чему.
     *
     * Три источника сходятся в [Referrals]; здесь — только доставка кода
     * на сервер. Привязка требует аккаунта, а по ссылке человек приходит
     * до него, поэтому попытка повторяется на каждое появление токена,
     * пока сервер не ответит — успехом или отказом, разницы нет:
     * реферальная программа покупателю не видна, и объяснять ему тут
     * нечего.
     */
    private fun trackReferrals() {
        viewModelScope.launch {
            if (!installReferrerChecked) {
                // Значение у Play неизменное — спрашиваем один раз
                // за установку и запоминаем это на диске.
                installReferrerChecked = true
                runCatching { readInstallReferrer() }
                    .onSuccess { Referrals.handleInstallReferrer(it) }
                persist()
            }
        }
        viewModelScope.launch {
            Referrals.pending.collect { hit ->
                // Код появился до входа — просто лежит на диске и ждёт.
                if (hit == null || token == null) return@collect
                runCatching { api.attachReferral(hit.code, hit.source) }
                    .onSuccess { Referrals.consumed(); persist() }
                // Сеть отказала — код остаётся в pending и уедет
                // при следующем запуске.
            }
        }
    }

    /**
     * Код, введённый человеком.
     *
     * Единственный работающий путь атрибуции на iOS: источник установки
     * Apple приложению не отдаёт, поэтому код называет блогер, а вводит
     * его гость. На Android поле тоже есть — как запасной путь, если
     * человек пришёл не по ссылке, а услышал код в видео.
     */
    fun submitReferralCode(code: String) {
        Referrals.submit(code)
        persist()
        val hit = Referrals.pending.value ?: return
        if (token == null) return
        viewModelScope.launch {
            runCatching { api.attachReferral(hit.code, hit.source) }
                .onSuccess { Referrals.consumed(); persist() }
        }
    }

    /** Корзина, поднятая из файла и ещё не сопоставленная с каталогом. */
    private var restoredCart: Map<Int, Int> = emptyMap()

    /** Версия, про которую уже сказали «позже». Второй раз не спрашиваем. */
    private var dismissedUpdateVersion: String = ""

    private fun persist() {
        val s = _uiState.value
        persistQueue.trySend(
                PersistedState(
                    signedIn = s.appStage != AppStage.GUEST,
                    onboardingDone = s.appStage == AppStage.MAIN,
                    token = token.orEmpty(),
                    user = s.user,
                    cityId = s.selectedCity.id,
                    themeMode = s.themeMode.name,
                    language = s.language.name,
                    notificationsEnabled = s.notificationsEnabled,
                    newBoxPushEnabled = s.newBoxPushEnabled,
                    biometricEnabled = s.biometricEnabled,
                    storageNoticeAccepted = s.storageNoticeAccepted,
                    locationPromptSeen = s.locationPromptSeen,
                    welcomeSeen = s.welcomeSeen,
                    orders = s.orders,
                    savedMoney = s.totalSavedMoney,
                    savedCo2 = s.totalSavedCo2,
                    favourites = s.favourites,
                    venueAlerts = s.venueAlerts,
                    seenListings = newListingTracker.snapshot(),
                    newBoxNotifications = s.newBoxNotifications,
                    // Пока каталог не ответил, в состоянии корзины пусто,
                    // а в файле лежит настоящая — затирать её нельзя.
                    cart = if (s.cart.isEmpty() && restoredCart.isNotEmpty()) {
                        restoredCart
                    } else {
                        s.cart.associate { it.listing.id to it.qty }
                    },
                    pendingReferral = Referrals.pending.value?.code.orEmpty(),
                    pendingReferralSource = Referrals.pending.value?.source?.name.orEmpty(),
                    installReferrerChecked = installReferrerChecked,
                )
        )
    }

    /**
     * Ответ на карточку про геолокацию при первом запуске.
     *
     * Системный диалог появляется только после «Разрешить»: вслепую
     * показанный на старте, его закрывают не читая, а на iOS второй раз
     * его уже не показать — только через Настройки. Карточка же сначала
     * объясняет, зачем точка: расстояние до боксов от человека, а не от
     * центра города. Показывается один раз, что бы ни ответили.
     */
    fun answerLocationPrompt(allow: Boolean) {
        _uiState.update { it.copy(locationPromptSeen = true) }
        persist()
        if (allow) locateNow()
    }

    /** Приветствие закрыто — входом или «Посмотреть без входа». До следующего запуска. */
    fun markWelcomeSeen() {
        if (_uiState.value.welcomeSeen) return
        _uiState.update { it.copy(welcomeSeen = true) }
    }

        /** Больше не показывать информационное уведомление о локальном хранении. */
    fun acceptStorageNotice() {
        _uiState.update { it.copy(storageNoticeAccepted = true) }
        persist()
    }

    // ── Auth ──────────────────────────────────────────────

    /**
     * Показать вход поверх приложения: гость дошёл до действия, которое без
     * аккаунта не выполнить. Витрина под ним остаётся на месте.
     */
    fun promptAuth(reason: AuthPrompt) {
        if (_uiState.value.appStage != AppStage.GUEST) return
        _uiState.update {
            it.copy(
                authPrompt = reason,
                isAuthLoading = false,
                codeSent = false,
                devCode = null,
                errorMessage = null,
            )
        }
    }

    /** Закрыть вход и вернуться к просмотру без аккаунта. */
    fun dismissAuthPrompt() {
        _uiState.update {
            it.copy(
                authPrompt = null,
                isAuthLoading = false,
                codeSent = false,
                devCode = null,
                errorMessage = null,
            )
        }
    }

    /** Шаг 1: запрос SMS-кода. Пароля больше нет — он никуда не уходил. */
    fun requestCode(email: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthLoading = true, errorMessage = null) }
            runCatching { api.requestCode(email) }
                .onSuccess { dev ->
                    _uiState.update {
                        it.copy(isAuthLoading = false, codeSent = true, devCode = dev)
                    }
                }
                .onFailure { e -> failAuth(e) }
        }
    }

    /** Шаг 2: проверка кода. Новый пользователь уходит в онбординг. */
    fun verifyCode(email: String, code: String) {
        // Флаг ставим до запуска корутины: два вызова в одном кадре (повторное
        // событие поля, двойное нажатие) иначе оба уходили на сервер, первый
        // гасил код, а второй показывал «код уже использован».
        if (_uiState.value.isAuthLoading) return
        _uiState.update { it.copy(isAuthLoading = true, errorMessage = null) }
        viewModelScope.launch {
            runCatching { api.verify(email, code) }
                .onSuccess(::completeSignIn)
                .onFailure { e -> failAuth(e) }
        }
    }

    /**
     * Вход через Apple или Google: окно провайдера, затем токен на сервер.
     *
     * [obtainToken] вернул null — человек сам закрыл окно провайдера,
     * это не ошибка, и экран возвращается в исходное состояние молча.
     */
    fun socialSignIn(provider: String, obtainToken: suspend () -> String?) {
        if (_uiState.value.isAuthLoading) return
        _uiState.update { it.copy(isAuthLoading = true, socialProvider = provider, errorMessage = null) }
        viewModelScope.launch {
            runCatching {
                val idToken = obtainToken() ?: return@runCatching null
                api.socialSignIn(provider, idToken)
            }
                .onSuccess { auth ->
                    if (auth == null) {
                        _uiState.update { it.copy(isAuthLoading = false, socialProvider = null) }
                    } else {
                        completeSignIn(auth)
                    }
                }
                .onFailure { e -> failAuth(e) }
        }
    }

    private fun completeSignIn(auth: com.sarqyt.api.AuthResponse) {
        token = auth.token
        _uiState.update {
            it.copy(
                isAuthLoading = false,
                socialProvider = null,
                codeSent = false,
                devCode = null,
                authPrompt = null,
                user = auth.user,
                // Телефон — часть анкеты и нужен для заказа:
                // без него человек дошёл бы до оплаты и упёрся
                // в PHONE_REQUIRED, не понимая, что случилось.
                appStage = if (auth.isNew || auth.user.firstName.isBlank() || auth.user.phone.isBlank()) {
                    AppStage.ONBOARDING
                } else {
                    AppStage.MAIN
                }
            )
        }
        persist()
        refreshOrders()
    }

    fun resetCodeEntry() {
        // Возврат к адресу должен всегда разблокировать форму. В частности,
        // если экран закрыли в момент сетевого запроса, старый loading не
        // должен оставлять кнопку «Получить код» навсегда выключенной.
        _uiState.update {
            it.copy(
                isAuthLoading = false,
                socialProvider = null,
                codeSent = false,
                devCode = null,
                errorMessage = null,
            )
        }
    }

    private fun failAuth(e: Throwable) {
        _uiState.update { it.copy(isAuthLoading = false, socialProvider = null, errorMessage = e.userMessage()) }
    }

    // ── Onboarding ────────────────────────────────────────

    fun completeOnboarding(firstName: String, lastName: String, gender: Gender?, age: Int?, phone: String) {
        viewModelScope.launch {
            val city = _uiState.value.selectedCity.id
            runCatching { api.completeOnboarding(firstName, lastName, gender, age, city, phone.ifBlank { null }) }
                .onSuccess { me ->
                    _uiState.update { it.copy(user = me.user, appStage = AppStage.MAIN) }
                }
                .onFailure {
                    // Анкета необязательна: не пускать человека в приложение
                    // из-за неудавшегося запроса было бы хуже, чем сохранить локально.
                    _uiState.update { s ->
                        s.copy(
                            user = s.user.copy(
                                firstName = firstName.ifBlank { s.user.firstName },
                                lastName = lastName,
                                gender = gender,
                                age = age,
                                phone = phone.ifBlank { s.user.phone }
                            ),
                            appStage = AppStage.MAIN
                        )
                    }
                }
            persist()
            refreshOrders()
        }
    }

    /**
     * Пропуск анкеты. Телефон при этом всё равно сохраняется: его вводят
     * на первом шаге, и потерять уже введённый номер значило бы спросить
     * его второй раз на оплате.
     */
    fun skipOnboarding(phone: String) {
        _uiState.update { it.copy(appStage = AppStage.MAIN, user = it.user.copy(phone = phone.ifBlank { it.user.phone })) }
        persist()
        if (phone.isBlank()) return
        viewModelScope.launch {
            val s = _uiState.value
            runCatching {
                api.completeOnboarding(s.user.firstName, s.user.lastName, s.user.gender, s.user.age, s.selectedCity.id, phone)
            }.onSuccess { me -> _uiState.update { it.copy(user = me.user) } }
            persist()
        }
    }

    private suspend fun retryLogouts() {
        try { SessionLogouts.consumer.retry { api.logoutSession(it.token, pushToken = it.pushToken) } }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* Keep durable records until storage/network becomes available. */ }
    }

    fun logout() {
        val current = token
        viewModelScope.launch {
            try {
                if (current != null) SessionLogouts.consumer.enqueue(current, PushRegistration.token.value?.value)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                _uiState.update { it.copy(errorMessage = "Не удалось сохранить запрос выхода. Повторите попытку.") }
                return@launch
            }
            // A newer sign-in must not be cleared by an older logout coroutine.
            if (token != current) return@launch
            registeredPushToken = null
            checkoutDraftCache = null
            ordersRefreshJob?.cancel()
            remindersReconciled = false
            reviewRefreshGate.reset()
            supportRefreshGate.reset()
            token = null
            _uiState.update {
                it.copy(
                    user = UserProfile(),
                    appStage = AppStage.GUEST,
                    orders = emptyList(),
                    // Свои отзывы уходят вместе с заказами: они привязаны
                    // к аккаунту, а на устройстве остался чужой человек.
                    myReviews = emptyList(),
                    reviewTarget = null,
                    authPrompt = null,
                    codeSent = false,
                    devCode = null,
                    sessions = emptyList(),
                    // Переписка с поддержкой — тоже чужая: на устройстве
                    // остался другой человек, и его чат ему не показываем.
                    supportThread = null,
                    supportUnread = 0,
                    avatar = null,
                )
            }
            closeSupport()
            runCatching { com.sarqyt.platform.FormDraftStorage.clear("consumer.") }
            runCatching { com.sarqyt.platform.FormDraftStorage.remove("auth.email") }
            runCatching { saveAvatar(null) }
            persistQueue.trySend(null)
            retryLogouts()
        }
    }

    /**
     * Удаление аккаунта прямо из приложения — этого требует Google Play,
     * и до сих пор такой возможности не было ни в приложении, ни в API.
     */
    /**
     * Загрузить список устройств.
     *
     * Ошибку показываем общим механизмом: пустой список без объяснения
     * выглядел бы как «нигде не вошёл», а это ровно то заблуждение,
     * ради которого экран и сделан.
     */
    fun loadSessions() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSessionsLoading = true) }
            runCatching { api.sessions() }
                .onSuccess { list -> _uiState.update { it.copy(sessions = list, isSessionsLoading = false) } }
                .onFailure { e ->
                    _uiState.update { it.copy(isSessionsLoading = false, errorMessage = e.userMessage()) }
                }
        }
    }

    /**
     * Отключить устройство.
     *
     * Своё текущее — тоже можно: это ровно «выйти здесь», и после успеха
     * мы честно разлогиниваемся, а не оставляем экран с мёртвым токеном.
     */
    fun revokeSession(id: String) {
        val isCurrent = _uiState.value.sessions.firstOrNull { it.id == id }?.current == true
        viewModelScope.launch {
            runCatching { api.revokeSession(id) }
                .onSuccess {
                    if (isCurrent) {
                        logout()
                    } else {
                        _uiState.update { state ->
                            state.copy(sessions = state.sessions.filterNot { it.id == id })
                        }
                    }
                }
                .onFailure { e -> _uiState.update { it.copy(errorMessage = e.userMessage()) } }
        }
    }

    fun deleteAccount() {
        viewModelScope.launch {
            runCatching { api.deleteAccount() }
                .onFailure { e -> _uiState.update { it.copy(errorMessage = e.userMessage()) } }
                .onSuccess { logout() }
        }
    }

    // ── Профиль ───────────────────────────────────────────

    fun setAvatar(bytes: ByteArray) {
        runCatching { saveAvatar(bytes) }
        _uiState.update { it.copy(avatar = bytes) }
    }

    /**
     * Правка имени и телефона из профиля. Сервер принимает их тем же
     * запросом, что и анкету; пол и возраст отправляем прежние.
     */
    fun updateProfile(firstName: String, lastName: String, phone: String) {
        _uiState.update {
            it.copy(user = it.user.copy(firstName = firstName.trim(), lastName = lastName.trim(), phone = phone.trim()))
        }
        persist()
        if (_uiState.value.appStage == AppStage.GUEST) return
        viewModelScope.launch {
            val s = _uiState.value
            runCatching {
                api.completeOnboarding(s.user.firstName, s.user.lastName, s.user.gender, s.user.age, s.selectedCity.id, s.user.phone.ifBlank { null })
            }
                .onSuccess { me -> _uiState.update { it.copy(user = me.user) }; persist() }
                .onFailure { e -> _uiState.update { it.copy(errorMessage = e.userMessage()) } }
        }
    }

    // ── Settings ──────────────────────────────────────────

    fun setThemeMode(mode: ThemeMode) {
        _uiState.update { it.copy(themeMode = mode) }
        persist()
    }

    /**
     * Язык интерфейса.
     *
     * Сохраняется сразу: человек меняет язык один раз и ждёт, что при
     * следующем запуске приложение откроется на нём же, а не на русском.
     */
    fun setLanguage(lang: Lang) {
        if (lang == _uiState.value.language) return
        _uiState.update { it.copy(language = lang) }
        applyAppUpdate()
        persist()
    }

    /**
     * Согласие на рекламные пуши о новых боксах. Включение без общих
     * уведомлений бессмысленно, поэтому заодно включает и их; сервер узнает
     * о согласии при следующей синхронизации токена (раз в 5 секунд).
     */
    fun setNewBoxPushEnabled(enabled: Boolean) {
        _uiState.update { it.copy(newBoxPushEnabled = enabled) }
        persist()
        if (enabled && !_uiState.value.notificationsOn) setNotificationsEnabled(true)
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        _uiState.update { it.copy(notificationsEnabled = enabled) }
        // Выключили — снимаем уже поставленные будильники: иначе тумблер
        // выключен, а телефон вечером всё равно звенит.
        if (!enabled) _uiState.value.orders.forEach { cancelPickupReminders(it.id) }
        persist()
        if (enabled) {
            viewModelScope.launch {
                val asked = TimeSource.Monotonic.markNow()
                val granted = runCatching { ensureNotificationPermission() }.getOrDefault(false)
                _uiState.update { it.copy(notificationPermission = granted) }
                // Отказ быстрее, чем человек успел бы ответить, значит диалога
                // не было: система его после отказа больше не показывает.
                // Включить теперь можно только в настройках — туда и ведём,
                // иначе кнопка молча ничего не делает.
                if (!granted && asked.elapsedNow().inWholeMilliseconds < 500) openNotificationSettings()
            }
        }
    }

    /** Сверить разрешение с системой: его могли дать или забрать в настройках. */
    private fun refreshNotificationPermission() {
        viewModelScope.launch {
            val granted = runCatching { notificationPermissionGranted() }.getOrDefault(false)
            _uiState.update { it.copy(notificationPermission = granted) }
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        if (!enabled) {
            _uiState.update { it.copy(biometricEnabled = false) }
            persist()
            return
        }
        viewModelScope.launch {
            if (BiometricAuth.authenticate("Подтвердите включение защиты Sarqyt")) {
                _uiState.update { it.copy(biometricEnabled = true) }
                persist()
            }
        }
    }

    // ── City / listings ───────────────────────────────────

    fun selectCity(city: City) {
        if (city.id == _uiState.value.selectedCity.id) return
        _uiState.update { it.copy(selectedCity = city, venues = emptyList(), comingSoon = emptyList()) }
        persist()
        loadListings()
        loadComingSoon()
    }

    /** Поиск сверху. Каталог уже в памяти — в сеть за этим не ходим. */
    fun setQuery(value: String) {
        if (value == _uiState.value.query) return
        _uiState.update { it.copy(query = value) }
    }

    fun selectCategory(category: Category) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    // ── Где я ─────────────────────────────────────────────

    /**
     * Взять геопозицию и пересобрать витрину от неё.
     *
     * Разрешение спрашивается здесь же, по нажатию человека, а не при
     * запуске: диалог на первом экране люди закрывают не читая, и потом
     * приложение навсегда остаётся без единственного, ради чего оно
     * спрашивалось, — честного расстояния до бокса.
     */
    fun useMyLocation() {
        if (_uiState.value.locatingUser) return
        // Кнопка работает как переключатель: повторное нажатие убирает
        // фильтр «Рядом со мной» и возвращает расстояния от центра города.
        if (_uiState.value.userLocation != null) {
            _uiState.update { it.copy(userLocation = null, userAddress = null) }
            loadListings(showLoading = false)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(locatingUser = true) }
            val point = runCatching { currentLocation() }.getOrNull()
            if (point != null) locatedAt = nowEpochSeconds()
            _uiState.update { it.copy(userLocation = point ?: it.userLocation, locatingUser = false) }
            if (point != null) loadListings(showLoading = false)
        }
    }

    /**
     * «Определить местоположение» из шторки города: всегда ищет точку
     * заново. [useMyLocation] — переключатель, и повторное нажатие там
     * снимало точку, из-за чего кнопка казалась зависшей.
     */
    fun locateNow() {
        if (_uiState.value.locatingUser) return
        viewModelScope.launch {
            _uiState.update { it.copy(locatingUser = true) }
            val point = runCatching { currentLocation() }.getOrNull()
            if (point != null) locatedAt = nowEpochSeconds()
            _uiState.update { it.copy(userLocation = point ?: it.userLocation, locatingUser = false) }
            if (point != null) loadListings(showLoading = false)
        }
    }

    /** Разрешение уже выдано — берём точку молча, без диалога и без кнопки. */
    private fun locateSilentlyIfAllowed() {
        if (!locationPermissionGranted()) return
        viewModelScope.launch {
            val point = runCatching { currentLocation() }.getOrNull() ?: return@launch
            locatedAt = nowEpochSeconds()
            _uiState.update { it.copy(userLocation = point) }
            loadListings(showLoading = false)
        }
    }

    // ── Избранное ─────────────────────────────────────────

    /**
     * Избранное — по заведению, а не по боксу.
     *
     * Бокс живёт один вечер: сердечко, поставленное на нём, назавтра
     * указывало бы в пустоту. Заведение остаётся, и завтра у него будет
     * новый бокс — ровно то, ради чего его и отмечают.
     */
    fun toggleFavourite(listing: Listing) {
        val key = listing.venueKey
        _uiState.update { state ->
            val next = if (key in state.favourites) state.favourites - key else state.favourites + key
            state.copy(
                favourites = next,
                // Сняли последнее сердечко, стоя в фильтре по избранному, —
                // экран остался бы пустым без объяснения.
                favouritesOnly = state.favouritesOnly && next.isNotEmpty(),
            )
        }
        persist()
    }

    fun setFavouritesOnly(only: Boolean) {
        _uiState.update { it.copy(favouritesOnly = only) }
    }

    // ── Корзина ───────────────────────────────────────────

    /**
     * Положить бокс в корзину.
     *
     * Уже лежащий бокс не прибавляется молча. Раньше каждое «В корзину»
     * добавляло +1: человек отменял оплату (бокс оставался в корзине),
     * снова жал «В корзину» — и следующая оплата шла уже за два бокса,
     * второй сразу после первого. Теперь:
     * - [quantity] задан (выбран на карточке) — в корзине ровно столько;
     * - не задан (быстрое добавление из ленты, «повторить заказ») —
     *   новый бокс ложится одной штукой, лежащий остаётся как был.
     */
    fun addToCart(listing: Listing, quantity: Int? = null) {
        if (quantity != null && quantity <= 0) return
        _uiState.update { state ->
            val existing = state.cart.find { it.listing.id == listing.id }
            val limit = minOf(listing.bagsLeft, MAX_QTY_PER_BOX)
            val cart = when {
                limit <= 0 -> state.cart
                existing == null -> state.cart + CartLine(listing, (quantity ?: 1).coerceAtMost(limit))
                quantity == null -> state.cart
                else -> state.cart.map {
                    if (it.listing.id == listing.id) it.copy(listing = listing, qty = quantity.coerceAtMost(limit)) else it
                }
            }
            state.copy(cart = cart)
        }
        persist()
    }

    fun setCartQty(listingId: Int, qty: Int) {
        _uiState.update { state ->
            state.copy(
                cart = state.cart.mapNotNull { line ->
                    if (line.listing.id != listingId) {
                        line
                    } else {
                        val limit = minOf(line.listing.bagsLeft, MAX_QTY_PER_BOX)
                        qty.coerceAtMost(limit).takeIf { it > 0 }?.let { line.copy(qty = it) }
                    }
                },
            )
        }
        persist()
    }

    fun removeFromCart(listingId: Int) = setCartQty(listingId, 0)

    fun clearCart() {
        _uiState.update { it.copy(cart = emptyList()) }
        persist()
    }

    /**
     * Сверяет корзину со свежим каталогом.
     *
     * Пока корзина лежала, бокс могли разобрать, снять с публикации или
     * подешеветь. Пропавшее уходит из корзины само: оформить его всё
     * равно нельзя, а показывать цену вчерашнего дня — врать.
     */
    private fun syncCart(fresh: List<Listing>) {
        val restored = restoredCart
        restoredCart = emptyMap()
        _uiState.update { state ->
            val wanted = if (state.cart.isEmpty() && restored.isNotEmpty()) {
                restored
            } else {
                state.cart.associate { it.listing.id to it.qty }
            }
            if (wanted.isEmpty()) return@update state
            // The server response covers the selected city only. Keep other-city cart lines;
            // checkout revalidates them server-side when the buyer actually places an order.
            val catalog = fresh + state.cart.map { it.listing }.filter {
                it.city != state.selectedCity.id && !it.isExpiredAt(nowEpochSeconds())
            }
            val cart = wanted.mapNotNull { (id, qty) ->
                val listing = catalog.find { it.id == id } ?: return@mapNotNull null
                val limit = minOf(listing.bagsLeft, MAX_QTY_PER_BOX)
                if (limit <= 0) null else CartLine(listing, qty.coerceAtMost(limit))
            }
            state.copy(cart = cart)
        }
        if (restored.isNotEmpty()) persist()
    }

    /**
     * Оформление всей корзины.
     *
     * Боксы оплачиваются по одному: у каждого свой резерв, свой платёж и
     * свой код выдачи — заведение выдаёт их по отдельности. Так же
     * устроено оформление на сайте.
     *
     * Первая же неудача останавливает очередь: оплаченное остаётся
     * оплаченным, неоплаченное — в корзине.
     */
    fun checkoutCart() {
        // Заказ привязан к аккаунту: без входа платить некому и билет
        // некуда положить. Просим войти вместо похода за 401.
        if (_uiState.value.isGuest) return promptAuth(AuthPrompt.ORDER)
        if (_uiState.value.cart.isEmpty() || _uiState.value.checkout != null ||
            _uiState.value.isPaymentLoading || activePaymentId != null) return
        val boxes = _uiState.value.cart.flatMap { line -> List(line.qty) { line.listing } }
        cartCheckoutActive = true
        _uiState.update { it.copy(checkout = CheckoutProgress(0, boxes.size), errorMessage = null) }
        viewModelScope.launch {

            // Оплаченные боксы уходят из корзины по одному, в
            // [orderPlaced]: остановились на середине — в корзине ровно
            // то, за что ещё не заплатили.
            var paid = 0
            try {
                for (listing in boxes) {
                    if (!checkoutOne(listing.id)) break
                    paid++
                    _uiState.update { it.copy(checkout = CheckoutProgress(paid, boxes.size)) }
                }
            } finally {
                cartCheckoutActive = false
                _uiState.update { it.copy(checkout = null, isPaymentLoading = false) }
            }
            _uiState.update { state ->
                state.copy(
                    checkout = null,
                    paymentFlow = if (paid > 0) PaymentFlow.SUCCESS else PaymentFlow.IDLE,
                    // Уводим к последнему оформленному билету — тому,
                    // что лежит первым в списке заказов.
                    orderPlacedEvent = if (paid > 0) state.orders.firstOrNull()?.id else null,
                )
            }
            persist()
        }
    }

    /** Идёт оформление корзины: заказы не объявляются по одному. */
    private var cartCheckoutActive = false
    private var checkoutDraftCache: com.sarqyt.data.OrderCheckoutDraft? = null
    private val checkoutDraft: com.sarqyt.data.OrderCheckoutDraft
        get() = checkoutDraftCache ?: com.sarqyt.data.OrderCheckoutDraft(com.sarqyt.data.FormDraft("consumer.checkout")).also { checkoutDraftCache = it }

    fun selectListing(listing: Listing?) {
        _uiState.update { it.copy(selectedListing = listing) }
        // Карточка открылась — сразу тянем отзывы этого заведения.
        // Закрылась — стираем: следующая карточка не должна мигнуть
        // чужими отзывами, пока грузятся её собственные.
        if (listing == null) {
            _uiState.update { state ->
                // Кроме случая, когда под карточкой осталась открытой
                // страница того же заведения: она показывает те же отзывы,
                // и стереть их при закрытии шторки значило бы опустошить
                // секцию на экране, который никуда не делся.
                if (state.selectedVenue != null) state
                else state.copy(venueReviews = null, venueReviewsLoading = false)
            }
        } else {
            loadVenueReviews(listing.merchantId)
        }
    }

    /**
     * Открыть страницу заведения.
     *
     * Отзывы перезапрашиваются, даже если те же самые только что показывала
     * карточка: между её закрытием и открытием страницы их успевают
     * сбросить, и надёжнее сходить второй раз, чем показать пустую секцию
     * там, где отзывы есть.
     */
    fun openVenue(listing: Listing) {
        _uiState.update { it.copy(selectedVenue = listing) }
        loadVenueReviews(listing.merchantId)
    }

    /** Закрыть страницу заведения. */
    fun closeVenue() {
        venueReviewsJob?.cancel()
        _uiState.update {
            // Отзывы чистим только если под страницей не осталось открытой
            // карточки того же заведения — иначе она обеднеет на ровном месте.
            if (it.selectedListing?.merchantId == it.selectedVenue?.merchantId) {
                it.copy(selectedVenue = null)
            } else {
                it.copy(selectedVenue = null, venueReviews = null, venueReviewsLoading = false)
            }
        }
    }

    /**
     * Отзывы заведения для открытой карточки.
     *
     * Ошибку наружу не показываем: отзывы — не то, ради чего человек
     * открыл бокс, и сообщение «не удалось загрузить отзывы» поверх
     * кнопки «Забронировать» мешает больше, чем помогает. Секция просто
     * не появится.
     */
    private fun loadVenueReviews(merchantId: String) {
        if (merchantId.isBlank()) return
        venueReviewsJob?.cancel()
        _uiState.update { it.copy(venueReviews = null, venueReviewsLoading = true) }
        venueReviewsJob = viewModelScope.launch {
            val loaded = runCatching { api.merchantReviews(merchantId) }.getOrNull()
            _uiState.update { state ->
                // Пока грузили, карточку могли закрыть или открыть другую:
                // тогда ответ уже не про то, что на экране. Смотрим и на
                // страницу заведения — она живёт своей жизнью и переживает
                // закрытие карточки, с которой её открыли.
                val shown = state.selectedListing?.merchantId == merchantId ||
                    state.selectedVenue?.merchantId == merchantId
                if (!shown) state
                else state.copy(venueReviews = loaded, venueReviewsLoading = false)
            }
        }
    }

    // ── Поддержка ─────────────────────────────────────────

    /**
     * Открыть чат с поддержкой.
     *
     * Гостю сначала предлагаем вход: переписка привязана к аккаунту, и
     * отвечать некуда, если человека нельзя опознать при следующем
     * запуске. Возвращает false — экран открывать не нужно, вместо него
     * показан вход.
     */
    fun openSupport(): Boolean {
        if (_uiState.value.isGuest) {
            promptAuth(AuthPrompt.PROFILE)
            return false
        }
        _uiState.update { it.copy(supportLoading = it.supportThread == null, errorMessage = null) }
        loadSupportThread(markRead = true)
        startSupportPolling()
        return true
    }

    /** Чат закрыт — опрос прекращается, переписка остаётся в памяти. */
    fun closeSupport() {
        supportPollJob?.cancel()
        supportPollJob = null
    }

    /**
     * Сообщение в поддержку.
     *
     * Сервер отвечает всей перепиской, а не одним сообщением: так экран
     * не собирает её по кусочкам и не расходится с сервером, если
     * параллельно пришёл ответ поддержки.
     */
    fun sendSupportMessage(text: String, onSent: () -> Unit = {}) {
        val message = text.trim()
        if (message.isEmpty() || _uiState.value.supportSending) return
        _uiState.update { it.copy(supportSending = true, errorMessage = null) }
        viewModelScope.launch {
            runCatching { api.sendSupportMessage(message) }
                .onSuccess { thread ->
                    _uiState.update { it.copy(supportThread = thread, supportUnread = thread.unread, supportSending = false) }
                    onSent()
                }
                .onFailure { e ->
                    _uiState.update { it.copy(supportSending = false, errorMessage = e.userMessage()) }
                }
        }
    }

    /**
     * Перечитать переписку.
     *
     * @param markRead чат открыт человеком — ответы поддержки перестают
     *   быть новыми. При фоновом опросе отметку не двигаем: она нужна
     *   ровно для того, чтобы точка в профиле гасла осознанно.
     */
    private fun loadSupportThread(markRead: Boolean = false) {
        if (token == null) return
        viewModelScope.launch {
            runCatching { api.supportThread() }
                .onSuccess { thread ->
                    _uiState.update {
                        it.copy(
                            supportThread = thread,
                            supportLoading = false,
                            supportUnread = if (markRead) 0 else thread.unread,
                        )
                    }
                    if (markRead && thread.unread > 0) runCatching { api.markSupportRead() }
                }
                .onFailure { e ->
                    _uiState.update {
                        // Пустой экран во время обрыва хуже, чем последняя
                        // переписка: ошибку показываем, разговор оставляем.
                        it.copy(supportLoading = false, errorMessage = if (it.supportThread == null) e.userMessage() else null)
                    }
                }
        }
    }

    /**
     * Пока чат открыт и приложение на экране — перечитываем переписку.
     *
     * Пришедшее сюда сразу считается прочитанным: экран перед человеком,
     * он видит ответ. Иначе тот же ответ ещё и висел бы точкой в профиле,
     * как непрочитанный.
     */
    private fun startSupportPolling() {
        supportPollJob?.cancel()
        supportPollJob = viewModelScope.launch {
            while (true) {
                appActive.first { it }
                delay(SUPPORT_POLL_INTERVAL_MS)
                if (appActive.value && token != null) loadSupportThread(markRead = true)
            }
        }
    }

    /** Есть ли новые ответы поддержки — для точки на строке в профиле. */
    private fun refreshSupportUnread() {
        val session = token ?: return
        // An open chat already fetches both messages and its unread count.
        if (supportPollJob?.isActive == true) return
        val permit = supportRefreshGate.tryStart() ?: return
        viewModelScope.launch {
            var succeeded = false
            try {
                val thread = api.supportThread()
                if (token == session) {
                    _uiState.update { it.copy(supportUnread = thread.unread) }
                    succeeded = true
                }
            } catch (error: CancellationException) { throw error } catch (_: Exception) { }
            finally { supportRefreshGate.complete(permit, succeeded) }
        }
    }

    /** Свои отзывы: по ним экран заказов прячет «Оценить» у оценённых. */
    private fun refreshMyReviews(force: Boolean = false) {
        val session = token ?: return
        val permit = reviewRefreshGate.tryStart(force) ?: return
        viewModelScope.launch {
            var succeeded = false
            try {
                val list = api.myReviews()
                if (token == session) {
                    _uiState.update { it.copy(myReviews = list) }
                    succeeded = true
                }
            } catch (error: CancellationException) { throw error } catch (_: Exception) { }
            finally { reviewRefreshGate.complete(permit, succeeded) }
        }
    }

    /** Открыть окно отзыва по заказу. Гостю сначала предлагаем вход. */
    fun startReview(order: Order) {
        if (_uiState.value.isGuest) return promptAuth(AuthPrompt.ORDER)
        _uiState.update { it.copy(reviewTarget = order, reviewPhotoUrl = "", errorMessage = null) }
    }

    fun dismissReview() {
        _uiState.update { it.copy(reviewTarget = null, reviewSending = false, reviewPhotoUrl = "", reviewPhotoUploading = false) }
    }

    fun pickReviewPhoto() {
        pickPhoto(onResult = { bytes, mime ->
            viewModelScope.launch {
                _uiState.update { it.copy(reviewPhotoUploading = true, errorMessage = null) }
                runCatching { api.uploadReviewPhoto(bytes, mime) }
                    .onSuccess { url -> _uiState.update { it.copy(reviewPhotoUrl = url) } }
                    .onFailure { e -> _uiState.update { it.copy(errorMessage = e.message) } }
                _uiState.update { it.copy(reviewPhotoUploading = false) }
            }
        }, onError = { message -> _uiState.update { it.copy(errorMessage = message) } })
    }

    /**
     * Жалоба на отзыв.
     *
     * Результат показывается на самой кнопке, а не снэкбаром: отзывы
     * открыты в шторке, и снэкбар под ней не виден — раньше после нажатия
     * не менялось ничего, и кнопка выглядела нерабочей.
     */
    fun reportReview(reviewId: String) {
        if (_uiState.value.isGuest) return promptAuth(AuthPrompt.PROFILE)
        if (_uiState.value.reviewReports.sending != null) return
        _uiState.update {
            it.copy(reviewReports = it.reviewReports.copy(sending = reviewId, failedId = null, failedMessage = null))
        }
        viewModelScope.launch {
            runCatching { api.reportReview(reviewId) }
                .onSuccess {
                    _uiState.update {
                        it.copy(reviewReports = it.reviewReports.copy(reported = it.reviewReports.reported + reviewId, sending = null))
                    }
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(reviewReports = it.reviewReports.copy(sending = null, failedId = reviewId, failedMessage = e.userMessage()))
                    }
                }
        }
    }

    fun consumeReviewSent() {
        _uiState.update { it.copy(reviewSentEvent = false) }
    }

    /**
     * Публикация отзыва за заказ.
     *
     * `ALREADY_REVIEWED` — не ошибка для человека: оценка есть, просто
     * список на устройстве устарел. Окно закрывается, список отзывов
     * перечитывается, и кнопка «Оценить» уходит сама.
     */
    fun submitReview(rating: Int, text: String) {
        val order = _uiState.value.reviewTarget ?: return
        if (rating !in REVIEW_RATINGS) return
        _uiState.update { it.copy(reviewSending = true, errorMessage = null) }
        viewModelScope.launch {
            runCatching { api.createReview(order.id, rating, text.trim(), _uiState.value.reviewPhotoUrl) }
                .onSuccess { review ->
                    _uiState.update { state ->
                        state.copy(
                            myReviews = state.myReviews + review,
                            reviewTarget = null,
                            reviewSending = false,
                            reviewPhotoUrl = "",
                            reviewSentEvent = true,
                        )
                    }
                    // Средняя оценка заведения изменилась — витрина
                    // должна показать новую, а не ту, что была до отзыва.
                    loadListings(showLoading = false)
                    refreshAppUpdate()
                }
                .onFailure { e ->
                    val alreadyDone = e is SarqytApiException && e.code == ErrorCode.ALREADY_REVIEWED
                    _uiState.update { state ->
                        state.copy(
                            reviewTarget = null,
                            reviewSending = false,
                            errorMessage = if (alreadyDone) null else e.message,
                        )
                    }
                    if (alreadyDone) refreshMyReviews(force = true)
                }
        }
    }

    fun loadListings(showLoading: Boolean = true) {
        listingsLoadJob?.cancel()
        listingsLoadJob = viewModelScope.launch {
            if (showLoading) {
                _uiState.update { it.copy(isLoading = true, connectionStatus = ConnectionStatus.LOADING) }
            }
            val state = _uiState.value
            // Точка человека уходит на сервер: он сортирует выдачу по
            // расстоянию сам (`GET /listings?lat=&lng=`).
            val here = state.userLocation
            com.sarqyt.network.refreshCatalog(
                loadListings = { withContext(Dispatchers.Default) { api.listings(state.selectedCity.id, Category.ALL, here?.lat, here?.lng) } },
                loadVenues = { withContext(Dispatchers.Default) { api.venues(state.selectedCity.id, here?.lat, here?.lng) } },
                onListings = { data ->
                    val now = nowEpochSeconds()
                    val alive = data.filterNot { it.isExpiredAt(now) }
                    val previousSeen = newListingTracker.snapshot()
                    val newIds = newListingTracker.additions(state.selectedCity.id, alive.mapTo(mutableSetOf()) { it.id })
                    if (newIds.isNotEmpty() && _uiState.value.notificationsEnabled) {
                        val fresh = alive.filter { it.id in newIds }.distinctBy { it.venueKey }
                        _uiState.update { current ->
                            current.copy(newBoxNotifications = (fresh + current.newBoxNotifications)
                                .distinctBy { it.id }.filter { it.city == state.selectedCity.id && !it.isExpiredAt(now) }.take(30))
                        }
                        if (fresh.isNotEmpty() && runCatching { ensureNotificationPermission() }.getOrElse {
                                if (it is CancellationException) throw it
                                false
                            }) {
                            val lang = _uiState.value.language
                            fresh.forEach { listing ->
                                scheduleReminder(
                                    id = "favourite-${listing.id}",
                                    title = t(lang, "Новые боксы в «${listing.name}»", "«${listing.name}» жерінде жаңа бокстар", "New boxes at ${listing.name}"),
                                    body = t(lang, "Появились боксы — успейте забрать. ${listing.pickupTime}", "Бокстар пайда болды — алып үлгеріңіз. ${listing.pickupTime}", "Boxes are available — pick yours up. ${listing.pickupTime}"),
                                    atEpochSeconds = now + 2,
                                )
                            }
                        }
                    }
                    if (previousSeen != newListingTracker.snapshot()) persist()
                    currentCoroutineContext().ensureActive()
                    _uiState.update { state ->
                        state.copy(
                            listings = alive,
                            // Открытая карточка — снимок момента нажатия, и
                            // после покупки она показывала прежний остаток:
                            // «осталось 3» там, где боксов уже два.
                            // Пересобираем её из свежего ответа.
                            //
                            // Пропавшую из выдачи оставляем как есть: бокс
                            // уходит с витрины и когда его разобрали, в том
                            // числе своей же неоплаченной бронью, а закрыть
                            // на этом шторку значило бы оборвать оплату,
                            // которая прямо сейчас идёт.
                            selectedListing = state.selectedListing?.let { picked ->
                                alive.find { it.id == picked.id } ?: picked
                            },
                            isLoading = false,
                            connectionStatus = ConnectionStatus.ONLINE
                        )
                    }
                    syncCart(alive)
                },
                onVenues = { profiles -> _uiState.update { it.copy(venues = profiles) } },
                onListingsError = { e ->
                    // Отмена — не ошибка сети. Загрузка начинается с
                    // listingsLoadJob?.cancel(), а на старте витрину просят
                    // дважды: сразу и ещё раз, когда доехала геопозиция.
                    // runCatching ловит и CancellationException, из-за чего
                    // первый, уже отменённый запрос показывал человеку
                    // «нет связи» поверх нормально загрузившейся витрины.
                    if (e is CancellationException) throw e
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            connectionStatus = ConnectionStatus.OFFLINE,
                            // Фоновая синхронизация не должна каждые 15 секунд
                            // пугать сообщением: старые карточки остаются видны.
                            errorMessage = if (showLoading) e.userMessage() else it.errorMessage,
                        )
                    }
                },
            )
        }
    }

    /**
     * Обещанные заведения выбранного города.
     *
     * Сеть подвела — оставляем то, что уже показано: пустой блок вместо
     * знакомых вывесок выглядит как отказ приложения, а не как отсутствие
     * договорённостей.
     */
    fun loadComingSoon() {
        viewModelScope.launch {
            val city = _uiState.value.selectedCity.id
            runCatching { api.comingSoon(city) }.onSuccess { response ->
                if (_uiState.value.selectedCity.id == city) {
                    _uiState.update { it.copy(comingSoon = response.venues) }
                }
            }
        }
    }

    /**
     * Лента «Новости Sarqyt».
     *
     * Сервер старше ленты (ответил ошибкой) — показываем встроенный пост
     * об обновлении, чтобы блок не пропал, пока сервер не выкачен. Пустой
     * ответ — это решение из админки, и блок скрывается.
     */
    fun loadNews() {
        viewModelScope.launch {
            runCatching { api.news() }
                .onSuccess { response ->
                    newsAnswered = true
                    _uiState.update { it.copy(news = response.posts) }
                }
                .onFailure {
                    // Встроенный пост — только пока сервер ни разу не ответил:
                    // иначе удалённая в админке новость вернулась бы при
                    // первом же сбое сети.
                    if (!newsAnswered && _uiState.value.news.isEmpty()) {
                        _uiState.update { it.copy(news = listOf(com.sarqyt.model.NewsPost.LAUNCH)) }
                    }
                }
        }
    }

    /** Сервер хоть раз ответил лентой — встроенный пост больше не нужен. */
    private var newsAnswered = false

    // ── Orders ────────────────────────────────────────────

    /**
     * Перечитать заказы.
     *
     * Сеть отвалилась — оставляем то, что лежит в кэше: это единственный
     * способ показать человеку его код выдачи в подвале без интернета.
     *
     * А вот отказ по сессии — другое дело. Раньше он обрабатывался так же
     * («не получилось — покажем старое»), и приложение годами показывало
     * заказы, которых на сервере уже нет: чужой аккаунт после смены
     * токена, накрученный эко-вклад, QR-код, который на кассе не сработает.
     * Сессия недействительна — значит человек не вошёл, и показывать ему
     * чужую историю нельзя.
     */
    fun refreshOrders() {
        val session = token ?: return
        if (ordersRefreshJob?.isActive == true) return
        ordersRefreshJob = viewModelScope.launch {
            runCatching { api.orders() }
                .onSuccess { list ->
                    if (token != session) return@onSuccess
                    val oldOrders = _uiState.value.orders
                    val changed = oldOrders != list
                    val oldById = oldOrders.associateBy { it.id }
                    val newlyFinished = list.firstOrNull { order ->
                        oldById[order.id]?.status == OrderStatus.ACTIVE &&
                            (order.status == OrderStatus.PICKED_UP || order.status == OrderStatus.NO_SHOW)
                    }
                    _uiState.update { it.copy(orders = list) }
                    if (!remindersReconciled || changed) {
                        dropReminders(if (!remindersReconciled) list else list.filter { oldById[it.id]?.status != it.status })
                        remindersReconciled = true
                    }
                    if (newlyFinished != null && _uiState.value.notificationsEnabled &&
                        runCatching { ensureNotificationPermission() }.getOrDefault(false)
                    ) {
                        val lang = _uiState.value.language
                        scheduleReminder(
                            id = "review-${newlyFinished.id}",
                            title = t(lang, "Как вам бокс?", "Бокс ұнады ма?", "How was your box?"),
                            body = t(lang, "Оцените ${newlyFinished.listing.name}", "${newlyFinished.listing.name} бағалаңыз", "Rate ${newlyFinished.listing.name}"),
                            atEpochSeconds = nowEpochSeconds() + 5,
                        )
                    }
                    if (changed) persist()
                    // Вместе с заказами — свои отзывы: без них экран заказов
                    // предлагает оценить то, что уже оценено.
                    refreshMyReviews(force = changed)
                    // Заодно — не ответила ли поддержка. Пушей у нас нет,
                    // и без этого человек узнаёт об ответе, только зайдя
                    // в чат наугад.
                    refreshSupportUnread()
                }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    if (token == session && e is SarqytApiException && e.code == ErrorCode.UNAUTHORIZED) logout()
                }
        }
    }

    /**
     * Оформление заказа. Резерв бокса и создание заказа делает сервер:
     * заказ появляется только после подтверждённой оплаты, поэтому
     * закрыть Kaspi и всё равно получить QR больше нельзя.
     */
    fun placeOrder(listingId: Int) {
        if (_uiState.value.isGuest) return promptAuth(AuthPrompt.ORDER)
        if (_uiState.value.isPaymentLoading || _uiState.value.checkout != null || activePaymentId != null) return
        _uiState.update { it.copy(isPaymentLoading = true, errorMessage = null) }
        viewModelScope.launch {
            try { checkoutOne(listingId) }
            finally { _uiState.update { it.copy(isPaymentLoading = false) } }
        }
    }

    /**
     * Оформление одного бокса от резерва до подтверждённой оплаты.
     *
     * Выделено из [placeOrder], потому что корзина делает ровно это же
     * для каждого своего бокса по очереди и должна знать, дошёл ли
     * платёж, — иначе следующий бокс уходил бы в оплату поверх неудачи.
     *
     * @return true, если заказ создан и оплачен
     */
    private suspend fun checkoutOne(listingId: Int): Boolean {
            _uiState.update { it.copy(isPaymentLoading = true, errorMessage = null) }
            var paid = false
            runCatching { api.createOrder(listingId, checkoutDraft.requestId(listingId)) }
                .onSuccess { result ->
                    when (result) {
                        is CheckoutResult.Done -> { orderPlaced(result.order); paid = true }

                        // Счёт выставляет человек: показываем номер и ждём.
                        // Резерв бокса уже сделан, поэтому витрину
                        // перечитываем сразу, не дожидаясь оплаты.
                        is CheckoutResult.AwaitingInvoice -> {
                            val intent = result.intent
                            checkoutDraft.recordPayment(listingId, intent.paymentId)
                            _uiState.update { state ->
                                state.copy(
                                    isPaymentLoading = false,
                                    pendingInvoice = PendingInvoice(
                                        paymentId = intent.paymentId,
                                        amount = intent.amount,
                                        currency = intent.currency,
                                        phone = intent.invoicePhone,
                                        expiresInMinutes = intent.expiresInMinutes,
                                    ),
                                    paymentFlow = PaymentFlow.WAITING,
                                )
                            }
                            loadListings()
                            paid = awaitPayment(intent.paymentId, intent.expiresInMinutes)
                        }

                        is CheckoutResult.Pending -> {
                            checkoutDraft.recordPayment(listingId, result.paymentId)
                            // Ссылка на оплату, если она есть: по QR человек
                            // платит сам, и без перехода экран «ждём оплату»
                            // остался бы тупиком.
                            _uiState.update { state ->
                                state.copy(
                                    isPaymentLoading = false,
                                    checkoutUrlEvent = result.payUrl.takeIf(String::isNotBlank),
                                    paymentFlow = PaymentFlow.WAITING,
                                )
                            }
                            loadListings()
                            paid = awaitPayment(result.paymentId, result.expiresInMinutes)
                        }
                    }
                }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    // Номера нет, а счёт Kaspi выставляется на номер: вместо
                    // текста ошибки — окно, где номер можно ввести сразу.
                    if (e is SarqytApiException && e.code == ErrorCode.PHONE_REQUIRED) {
                        _uiState.update { it.copy(isPaymentLoading = false, phoneRequired = true) }
                    } else {
                        _uiState.update { it.copy(isPaymentLoading = false, errorMessage = e.userMessage()) }
                    }
                    loadListings()
                }
            return paid
    }

    /**
     * Опрос платежа до подтверждения.
     *
     * Ждём столько, сколько живёт резерв бокса на сервере: раньше клиент
     * сдавался через три минуты и говорил «оплата не подтвердилась», хотя
     * платёж был жив ещё час с лишним, а в ручном режиме три минуты — это
     * меньше, чем нужно человеку, чтобы выставить счёт.
     *
     * Пока приложение свёрнуто, запросов нет совсем: человек в этот момент
     * обычно в Kaspi, и опрос вхолостую будил бы радио каждые четыре секунды.
     * Срок при этом считается по часам, а не по числу сделанных попыток.
     *
     * @param expiresInMinutes срок с сервера; ноль означает «не сообщил» —
     *   тогда ждём столько, сколько занимает автоматическая оплата
     */
    private suspend fun awaitPayment(paymentId: String, expiresInMinutes: Int): Boolean {
        activePaymentId = paymentId
        _uiState.update { it.copy(awaitingPayment = true) }
        try {
            return pollPayment(paymentId, expiresInMinutes)
        } finally {
            if (activePaymentId == paymentId) {
                activePaymentId = null
                _uiState.update { it.copy(awaitingPayment = false) }
            }
        }
    }

    private suspend fun pollPayment(paymentId: String, expiresInMinutes: Int): Boolean {
        val minutes = if (expiresInMinutes > 0) expiresInMinutes else DEFAULT_PAYMENT_WAIT_MINUTES
        val deadline = TimeSource.Monotonic.markNow() + minutes.minutes
        while (true) {
            delay(PAYMENT_POLL_INTERVAL_MS)
            // Человек сам отменил оплату — итог уже объявил [cancelPayment],
            // опрос не должен перебить его своим «оплата не прошла».
            if (activePaymentId != paymentId) return false
            // Шторку закрыли — ждать больше некому: сервер сам снимет
            // резерв, когда срок выйдет.
            if (!cartCheckoutActive &&
                _uiState.value.pendingInvoice == null &&
                _uiState.value.selectedListing == null
            ) {
                return false
            }
            // Свёрнутое приложение сервер не опрашивает. Отсчёт срока при
            // этом идёт по часам, а не по числу попыток: время резерва
            // тикает на сервере и в свёрнутом виде тоже.
            appActive.first { it }
            if (deadline.hasPassedNow()) break
            val status = runCatching { api.paymentStatus(paymentId) }.getOrNull() ?: continue
            status.order?.let { order ->
                orderPlaced(order)
                return true
            }
            if (status.status == PaymentStatus.FAILED) {
                checkoutDraft.finishPayment(paymentId)
                _uiState.update {
                    it.copy(
                        pendingInvoice = null,
                        paymentFlow = PaymentFlow.IDLE,
                        errorMessage = "Оплата не прошла. Бокс вернулся на витрину, деньги не списаны.",
                    )
                }
                loadListings()
                return false
            }
        }
        // Срок вышел: молчать нельзя — человек остался бы смотреть
        // на «ждём счёт», которого уже никто не выставит.
        if (_uiState.value.pendingInvoice?.paymentId == paymentId) {
            _uiState.update {
                it.copy(
                    pendingInvoice = null,
                    paymentFlow = PaymentFlow.IDLE,
                    errorMessage = "Счёт так и не оплатили — бокс вернулся на витрину. " +
                        "Можно оформить заново.",
                )
            }
            loadListings()
        }
        return false
    }

    /** Оплата подтверждена: заказ есть, экран оплаты может закрыться. */
    private suspend fun orderPlaced(order: Order) {
        checkoutDraft.complete(order.listing.id)
        _uiState.update { state ->
            state.copy(
                isPaymentLoading = false,
                pendingInvoice = null,
                selectedListing = null,
                // В корзине боксы идут очередью: объявлять «готово» после
                // каждого значило бы увести к билету, не дав оплатить
                // остальные. Итог объявит [checkoutCart] в конце.
                paymentFlow = if (cartCheckoutActive) PaymentFlow.WAITING else PaymentFlow.SUCCESS,
                orders = listOf(order) + state.orders.filterNot { it.id == order.id },
                orderPlacedEvent = if (cartCheckoutActive) state.orderPlacedEvent else order.id,
                // Оплаченный бокс уходит из корзины сразу: повторно
                // оформить его нельзя, а висеть строкой он не должен.
                cart = state.cart.mapNotNull { line ->
                    if (line.listing.id != order.listing.id) line
                    else (line.qty - 1).takeIf { it > 0 }?.let { line.copy(qty = it) }
                },
            )
        }
        remindAboutPickup(order)
        persist()
        // Остаток изменился на сервере — перечитываем витрину,
        // чтобы счётчик боксов не разъезжался с реальностью.
        loadListings()
    }

    /**
     * Что сказать про обновление, если вообще есть что.
     *
     * Обязательное важнее необязательного: если сборка ниже минимальной,
     * «позже» не предлагается вовсе. Необязательное показывается один раз
     * на версию за запуск: «Позже» откладывает предложение до следующего запуска.
     *
     * Ссылка выбирается по платформе здесь, а не на экране: экран общий,
     * а магазин у Android и iOS разный, и решать это в разметке значит
     * однажды увести айфон в Google Play.
     */
    private fun refreshAppUpdate() {
        if (updateCheckJob?.isActive == true || nowEpochSeconds() < nextUpdateCheckAt) return
        updateCheckJob = viewModelScope.launch {
            var succeeded = false
            try {
                try {
                    lastServerInfo = api.info()
                    succeeded = true
                    _uiState.update { it.copy(paymentsSimulated = lastServerInfo!!.paymentsSimulated) }
                    applyAppUpdate()
                } catch (e: CancellationException) { throw e } catch (_: Exception) { }
                if (devicePlatform() == "ios") {
                    try {
                        publishedIosRelease = api.publishedIosRelease()
                        succeeded = true
                    } catch (e: CancellationException) { throw e } catch (_: Exception) {
                        // Повторяем после восстановления сети, не теряя уже найденное обновление.
                        succeeded = false
                    }
                }
                applyAppUpdate()
            } finally {
                nextUpdateCheckAt = nowEpochSeconds() + if (succeeded) 3600L else 60L
            }
        }
    }

    private fun applyAppUpdate() {
        val update = resolveAppUpdate(
            current = AppConfig.appVersion,
            platform = devicePlatform(),
            info = lastServerInfo,
            publishedIos = publishedIosRelease,
            osVersion = AppConfig.osVersion,
            language = _uiState.value.language.name.lowercase(),
        )
        _uiState.update { state ->
            state.copy(
                availableUpdate = update,
                appUpdate = update?.takeIf {
                    it.required || state.appUpdate?.version == it.version ||
                        (it.version != dismissedUpdateVersion && it.version != updateOpenedVersion)
                },
            )
        }
    }

    fun showUpdate() {
        _uiState.update { it.copy(appUpdate = it.availableUpdate) }
    }

    fun dismissUpdate() {
        val update = _uiState.value.appUpdate ?: return
        if (update.required) return
        dismissedUpdateVersion = update.version
        _uiState.update { it.copy(appUpdate = null) }
    }

    fun updateOpened() {
        val update = _uiState.value.appUpdate ?: return
        if (update.required) return
        updateOpenedVersion = update.version
        _uiState.update { it.copy(appUpdate = null) }
    }

    override fun onCleared() {
        api.close()
        super.onCleared()
    }

    /**
     * Подписка на новые боксы заведения.
     *
     * Уведомление ставится локально при обновлении каталога
     * (см. [loadListings]) — своего push-канала у продукта нет, и обещать
     * сообщение при закрытом приложении было бы обманом.
     */
    fun toggleVenueAlert(venueKey: String) {
        if (venueKey.isBlank()) return
        _uiState.update { state ->
            val next = if (venueKey in state.venueAlerts) {
                state.venueAlerts - venueKey
            } else {
                state.venueAlerts + venueKey
            }
            state.copy(venueAlerts = next)
        }
        persist()
        // Разрешение спрашиваем в момент подписки: здесь понятно, о чём
        // именно приложение собирается уведомлять.
        if (venueKey in _uiState.value.venueAlerts) {
            viewModelScope.launch { runCatching { ensureNotificationPermission() } }
        }
    }

    /**
     * Напоминание забрать заказ.
     *
     * Ставится за [REMINDER_BEFORE_SECONDS] до закрытия окна выдачи и
     * только если человек не выключил уведомления в профиле. Разрешение
     * спрашивается здесь, а не на запуске: в этот момент понятно, о чём
     * именно приложение собирается напомнить.
     */
    private suspend fun remindAboutPickup(order: Order) {
        if (!_uiState.value.notificationsEnabled) return
        val now = nowEpochSeconds()
        val startsAt = order.listing.startsAt
        val closesAt = order.listing.expiresAt
        val remindEndAt = closesAt - REMINDER_BEFORE_SECONDS
        val needStart = startsAt > now
        val needEnd = closesAt > 0 && remindEndAt > now
        if (!needStart && !needEnd) return
        if (!runCatching { ensureNotificationPermission() }.getOrDefault(false)) return
        val lang = _uiState.value.language
        val venue = order.listing.name

        // Окно открылось — пора выходить. Без этого напоминания человек
        // узнавал о выдаче, только открыв приложение, а напоминание о конце
        // окна приходило, когда идти было уже поздно.
        if (needStart) {
            scheduleReminder(
                id = "${order.id}$START_REMINDER_SUFFIX",
                title = t(
                    lang,
                    "Выдача началась — идите в «$venue»",
                    "«$venue» беру басталды — барыңыз",
                    "Pickup is open at $venue",
                ),
                body = t(
                    lang,
                    "Покажите код ${order.pickupCode} на кассе. ${order.listing.pickupTime}",
                    "Кассада ${order.pickupCode} кодын көрсетіңіз. ${order.listing.pickupTime}",
                    "Show code ${order.pickupCode} at the counter. ${order.listing.pickupTime}",
                ),
                atEpochSeconds = startsAt,
            )
        }
        if (needEnd) {
            scheduleReminder(
                id = order.id,
                title = t(
                    lang,
                    "Заберите заказ в «$venue»",
                    "«$venue» тапсырысын алыңыз",
                    "Pick up your order at $venue",
                ),
                // Окно выдачи подставляется как есть: в нём уже может стоять
                // «Завтра», и дописывать «до» перед ним значит получить
                // «ждёт до Завтра, 21:30».
                body = t(
                    lang,
                    "Окно выдачи: ${order.listing.pickupTime}. Код: ${order.pickupCode}",
                    "Беру уақыты: ${order.listing.pickupTime}. Код: ${order.pickupCode}",
                    "Pickup window: ${order.listing.pickupTime}. Code: ${order.pickupCode}",
                ),
                atEpochSeconds = remindEndAt,
            )
        }
    }

    /** Оба напоминания заказа: об открытии окна и о его скором конце. */
    private fun cancelPickupReminders(orderId: String) {
        cancelReminder(orderId)
        cancelReminder("$orderId$START_REMINDER_SUFFIX")
    }

    /** Заказ закрыт или отменён — будильник больше не нужен. */
    private fun dropReminders(orders: List<Order>) {
        orders.filter { it.status != OrderStatus.ACTIVE }.forEach { cancelPickupReminders(it.id) }
    }

    /** Сигнал о оформленном заказе обработан экраном. */
    fun consumeOrderPlaced() {
        _uiState.update { it.copy(orderPlacedEvent = null, paymentFlow = PaymentFlow.IDLE) }
    }

    /**
     * Человек закрыл экран ожидания счёта.
     *
     * Платёж при этом остаётся жить: счёт ему всё равно выставят, а заказ
     * появится в списке после подтверждения. Отменять резерв здесь нельзя —
     * закрытая шторка не значит «передумал».
     */
    /** Страница оплаты открыта — сигнал гасится, чтобы не открыться дважды. */
    fun checkoutUrlOpened() {
        _uiState.update { it.copy(checkoutUrlEvent = null) }
    }

    /** Сворачивает только визуальный индикатор; проверка платежа продолжается. */
    fun dismissPaymentStatus() {
        _uiState.update { state ->
            if (state.paymentFlow == PaymentFlow.WAITING) state.copy(paymentFlow = PaymentFlow.IDLE) else state
        }
    }

    /**
     * Снова показать окно оплаты после «Свернуть».
     *
     * Свёрнутый платёж продолжает ждать денег, но окно с номером для счёта
     * и кнопкой отмены пропадало насовсем: в новом дизайне не было места,
     * откуда его открыть. Теперь его открывает плашка «Ждём оплату».
     */
    fun reopenPaymentStatus() {
        _uiState.update { state ->
            if (state.paymentFlow == PaymentFlow.IDLE && (state.awaitingPayment || state.pendingInvoice != null || state.checkout != null)) {
                state.copy(paymentFlow = PaymentFlow.WAITING)
            } else state
        }
    }

    /**
     * Номер из окна «нужен телефон»: сохраняем на сервере и сразу
     * повторяем оплату корзины — второй раз жать «Оплатить» не нужно.
     */
    fun savePhoneAndRetry(phone: String) {
        if (phone.isBlank()) return
        _uiState.update { it.copy(phoneRequired = false, user = it.user.copy(phone = phone)) }
        persist()
        viewModelScope.launch {
            val s = _uiState.value
            runCatching {
                api.completeOnboarding(s.user.firstName, s.user.lastName, s.user.gender, s.user.age, s.selectedCity.id, phone)
            }
                .onSuccess { me ->
                    _uiState.update { it.copy(user = me.user) }
                    persist()
                    checkoutCart()
                }
                .onFailure { e -> _uiState.update { it.copy(errorMessage = e.userMessage()) } }
        }
    }

    fun dismissPhoneRequired() {
        _uiState.update { it.copy(phoneRequired = false) }
    }

    fun dismissPendingInvoice() {
        _uiState.update { it.copy(pendingInvoice = null) }
    }

    /** Платёж, которого сейчас ждёт экран оплаты; null — ждать нечего. */
    private var activePaymentId: String? = null

    /**
     * Человек передумал платить.
     *
     * Без этого бокс, снятый с витрины при нажатии «Оплатить», возвращался
     * только по истечении срока QR — а до тех пор пропадал для всех, включая
     * самого человека, который вернулся его купить. Сервер перед отменой
     * спрашивает Kaspi: если оплата уже прошла, в ответе приходит заказ,
     * и показываем его, а не отказ.
     */
    fun cancelPayment() {
        val paymentId = activePaymentId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isPaymentLoading = true, errorMessage = null) }
            runCatching { api.cancelPayment(paymentId) }
                .onSuccess { view ->
                    if (view.order != null) {
                        // Оплата успела пройти. Заказ объявит опрос — он
                        // ждёт этот же платёж и в корзине поведёт очередь
                        // дальше; объявить здесь значило бы объявить дважды.
                        _uiState.update { it.copy(isPaymentLoading = false) }
                        return@onSuccess
                    }
                    checkoutDraft.finishPayment(paymentId)
                    activePaymentId = null
                    // В корзине отмена останавливает всю очередь: платить
                    // за следующий бокс человек не собирался.
                    _uiState.update {
                        it.copy(
                            isPaymentLoading = false,
                            pendingInvoice = null,
                            paymentFlow = PaymentFlow.IDLE,
                            errorMessage = "Оплата отменена — бокс вернулся на витрину.",
                        )
                    }
                    loadListings()
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isPaymentLoading = false, errorMessage = e.userMessage()) }
                }
        }
    }

    /**
     * Выдача по QR заведения: гость наводит камеру и закрывает заказ сам.
     *
     * Сервер принимает токен из ссылки вида `…/q/<токен>` — её и печатает
     * заведение на стойке. Чужой QR отсекается здесь же: без проверки
     * человек ловил бы отказ сервера на любой посторонний код.
     */
    fun scanPickupQr() {
        scanQrCode(
            onResult = { scanned ->
                val token = scanned.trim().trimEnd('/').substringAfterLast('/')
                // Проверяем и адрес, а не только «/q/» в строке: под этот
                // шаблон подходит и чужой QR вида `https://another.app/q/<секрет>`,
                // и мы бы отправили чужой секрет на свой сервер.
                val ours = scanned.startsWith("https://sarqytapp.com/q/") ||
                    scanned.startsWith("https://www.sarqytapp.com/q/") ||
                    scanned.startsWith("http://sarqytapp.com/q/")
                if (!ours || token.isBlank()) {
                    _uiState.update {
                        it.copy(
                            errorMessage = t(
                                it.language,
                                "Это не код Sarqyt. Отсканируйте код на стойке заведения.",
                                "Бұл Sarqyt коды емес. Мекеме сөресіндегі кодты сканерлеңіз.",
                                "That is not a Sarqyt code. Scan the code at the venue counter.",
                            ),
                        )
                    }
                    return@scanQrCode
                }
                viewModelScope.launch {
                    runCatching { api.pickupByQr(token) }
                        .onSuccess { answer ->
                            _uiState.update { state ->
                                state.copy(
                                    orders = state.orders.map { if (it.id == answer.order.id) answer.order else it },
                                    pickupConfirmedAt = answer.merchantName,
                                )
                            }
                            cancelPickupReminders(answer.order.id)
                            persist()
                            loadListings(showLoading = false)
                        }
                        .onFailure { e -> _uiState.update { it.copy(errorMessage = e.userMessage()) } }
                }
            },
            onError = { message -> _uiState.update { it.copy(errorMessage = message) } },
        )
    }

    fun consumePickupConfirmed() {
        _uiState.update { it.copy(pickupConfirmedAt = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}

/** Текст ошибки для пользователя: детали сети ему ничего не говорят. */
private fun Throwable.userMessage(): String = when (this) {
    is SarqytApiException -> message
    else -> "Нет связи с сервером. Проверьте интернет и попробуйте снова."
}
