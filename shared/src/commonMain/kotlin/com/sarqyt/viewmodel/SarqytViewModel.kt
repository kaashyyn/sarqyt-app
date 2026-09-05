package com.sarqyt.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sarqyt.data.PersistedState
import com.sarqyt.data.SarqytStore
import com.sarqyt.api.ReferralSource
import com.sarqyt.api.SessionDto
import com.sarqyt.api.NewsItemDto
import com.sarqyt.referral.Referrals
import com.sarqyt.referral.readInstallReferrer
import com.sarqyt.model.Category
import com.sarqyt.model.City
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
import com.sarqyt.platform.BiometricAuth
import com.sarqyt.platform.nowEpochSeconds
import com.sarqyt.platform.GeoPoint
import com.sarqyt.platform.currentLocation
import com.sarqyt.platform.locationPermissionGranted
import com.sarqyt.platform.cancelReminder
import com.sarqyt.platform.ensureNotificationPermission
import com.sarqyt.platform.scheduleReminder
import com.sarqyt.platform.pickPhoto
import com.sarqyt.platform.scanQrCode
import com.sarqyt.ui.i18n.t
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

/** Как часто спрашивать сервер, оплачен ли платёж. */
private const val PAYMENT_POLL_INTERVAL_MS = 4_000L

/** Пока витрина открыта, новые боксы из кабинета появляются не позже этого интервала. */
private const val CATALOG_REFRESH_INTERVAL_MS = 15_000L
private const val ORDERS_REFRESH_INTERVAL_MS = 8_000L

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
private const val MAX_QTY_PER_BOX = 5

data class SarqytUiState(
    val listings: List<Listing> = emptyList(),
    val news: List<NewsItemDto> = emptyList(),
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
    val user: UserProfile = UserProfile(),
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
    val biometricEnabled: Boolean = false,
    val storageNoticeAccepted: Boolean = false,
    // ── Где человек, что он любит и что набрал ──
    /**
     * Координаты человека. `null` — разрешения нет или точку не дали;
     * тогда расстояние считается от центра города, как раньше.
     */
    val userLocation: GeoPoint? = null,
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
) {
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
        val base = if (favouritesOnly) listings.filter(::isFavourite) else listings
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

class SarqytViewModel(private val store: SarqytStore) : ViewModel() {

    private var token: String? = null

    private val api = SarqytApi(
        baseUrl = AppConfig.apiBaseUrl.ifBlank { "http://localhost:8080" },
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
    private var seenListingIds: Set<Int>? = null

    /** Приложение вышло на передний план или ушло с него. */
    fun setAppActive(active: Boolean) {
        val resumed = active && !appActive.value
        appActive.value = active
        // Витрина обновляется и без входа: гость смотрит тот же каталог.
        // `refreshOrders` сам молчит, пока токена нет.
        if (resumed && _uiState.value.appStage != AppStage.ONBOARDING) {
            loadListings(showLoading = false)
            refreshOrders()
        }
    }

    init {
        viewModelScope.launch {
            restoreSession()
            // После restoreSession: код с прошлого запуска уже поднят
            // с диска, и подписка увидит его сразу.
            trackReferrals()
            runCatching { api.info() }.onSuccess { info ->
                _uiState.update { it.copy(paymentsSimulated = info.paymentsSimulated) }
            }
            if (_uiState.value.appStage == AppStage.MAIN) {
                refreshOrders()
            }
            loadListings()
            loadNews()
            // Разрешение выдали в прошлый раз — спрашивать снова незачем,
            // и витрина сразу открывается отсортированной по расстоянию.
            locateSilentlyIfAllowed()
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
                }
            }
        }

        // Заказ может быть оформлен на сайте под тем же аккаунтом или его
        // статус может изменить заведение. Пока приложение на экране,
        // подхватываем это автоматически; в фоне сеть и батарею не тратим.
        viewModelScope.launch {
            while (true) {
                appActive.first { it }
                delay(ORDERS_REFRESH_INTERVAL_MS)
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
                delay(EXPIRY_TICK_MS)
                dropExpired()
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

    private suspend fun restoreSession() {
        val saved = store.load()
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
                selectedCity = City.ALL.find { c -> c.id == saved.cityId } ?: City.DEFAULT,
                themeMode = runCatching { ThemeMode.valueOf(saved.themeMode) }.getOrDefault(ThemeMode.SYSTEM),
                language = runCatching { Lang.valueOf(saved.language) }.getOrDefault(Lang.RU),
                notificationsEnabled = saved.notificationsEnabled,
                biometricEnabled = saved.biometricEnabled,
                storageNoticeAccepted = saved.storageNoticeAccepted,
                orders = saved.orders,
                favourites = saved.favourites,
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

    private fun persist() {
        val s = _uiState.value
        viewModelScope.launch {
            store.save(
                PersistedState(
                    signedIn = s.appStage != AppStage.GUEST,
                    onboardingDone = s.appStage == AppStage.MAIN,
                    token = token.orEmpty(),
                    user = s.user,
                    cityId = s.selectedCity.id,
                    themeMode = s.themeMode.name,
                    language = s.language.name,
                    notificationsEnabled = s.notificationsEnabled,
                    biometricEnabled = s.biometricEnabled,
                    storageNoticeAccepted = s.storageNoticeAccepted,
                    orders = s.orders,
                    savedMoney = s.totalSavedMoney,
                    savedCo2 = s.totalSavedCo2,
                    favourites = s.favourites,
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
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthLoading = true, errorMessage = null) }
            runCatching { api.verify(email, code) }
                .onSuccess { auth ->
                    token = auth.token
                    _uiState.update {
                        it.copy(
                            isAuthLoading = false,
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
                .onFailure { e -> failAuth(e) }
        }
    }

    fun resetCodeEntry() {
        // Возврат к адресу должен всегда разблокировать форму. В частности,
        // если экран закрыли в момент сетевого запроса, старый loading не
        // должен оставлять кнопку «Получить код» навсегда выключенной.
        _uiState.update {
            it.copy(
                isAuthLoading = false,
                codeSent = false,
                devCode = null,
                errorMessage = null,
            )
        }
    }

    private fun failAuth(e: Throwable) {
        _uiState.update { it.copy(isAuthLoading = false, errorMessage = e.userMessage()) }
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
        _uiState.update { it.copy(appStage = AppStage.MAIN) }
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

    fun logout() {
        // Сначала гасим сессию на сервере — иначе украденный или скопированный
        // токен продолжал работать до конца срока, а «выход» был лишь локальной
        // чисткой. Ошибка сети не должна мешать выйти на устройстве.
        val current = token
        if (current != null) viewModelScope.launch { runCatching { api.logout() } }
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
            )
        }
        viewModelScope.launch { store.clear() }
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
        persist()
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        _uiState.update { it.copy(notificationsEnabled = enabled) }
        // Выключили — снимаем уже поставленные будильники: иначе тумблер
        // выключен, а телефон вечером всё равно звенит.
        if (!enabled) _uiState.value.orders.forEach { cancelReminder(it.id) }
        persist()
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
        _uiState.update { it.copy(selectedCity = city) }
        persist()
        loadListings()
    }

    /** Поиск сверху. Каталог уже в памяти — в сеть за этим не ходим. */
    fun setQuery(value: String) {
        if (value == _uiState.value.query) return
        _uiState.update { it.copy(query = value) }
    }

    fun selectCategory(category: Category) {
        _uiState.update { it.copy(selectedCategory = category) }
        loadListings()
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
            _uiState.update { it.copy(userLocation = null) }
            loadListings(showLoading = false)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(locatingUser = true) }
            val point = runCatching { currentLocation() }.getOrNull()
            _uiState.update { it.copy(userLocation = point ?: it.userLocation, locatingUser = false) }
            if (point != null) loadListings(showLoading = false)
        }
    }

    /** Разрешение уже выдано — берём точку молча, без диалога и без кнопки. */
    private fun locateSilentlyIfAllowed() {
        if (!locationPermissionGranted()) return
        viewModelScope.launch {
            val point = runCatching { currentLocation() }.getOrNull() ?: return@launch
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

    fun addToCart(listing: Listing) {
        _uiState.update { state ->
            val existing = state.cart.find { it.listing.id == listing.id }
            val limit = minOf(listing.bagsLeft, MAX_QTY_PER_BOX)
            val cart = when {
                limit <= 0 -> state.cart
                existing == null -> state.cart + CartLine(listing, 1)
                else -> state.cart.map {
                    if (it.listing.id == listing.id) it.copy(qty = minOf(it.qty + 1, limit)) else it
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
            val cart = wanted.mapNotNull { (id, qty) ->
                val listing = fresh.find { it.id == id } ?: return@mapNotNull null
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
        if (_uiState.value.cart.isEmpty() || _uiState.value.checkout != null) return
        viewModelScope.launch {
            val boxes = _uiState.value.cart.flatMap { line -> List(line.qty) { line.listing } }
            cartCheckoutActive = true
            _uiState.update { it.copy(checkout = CheckoutProgress(0, boxes.size), errorMessage = null) }

            // Оплаченные боксы уходят из корзины по одному, в
            // [orderPlaced]: остановились на середине — в корзине ровно
            // то, за что ещё не заплатили.
            var paid = 0
            for (listing in boxes) {
                if (!checkoutOne(listing.id)) break
                paid++
                _uiState.update { it.copy(checkout = CheckoutProgress(paid, boxes.size)) }
            }

            cartCheckoutActive = false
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

    fun selectListing(listing: Listing?) {
        _uiState.update { it.copy(selectedListing = listing) }
        // Карточка открылась — сразу тянем отзывы этого заведения.
        // Закрылась — стираем: следующая карточка не должна мигнуть
        // чужими отзывами, пока грузятся её собственные.
        if (listing == null) {
            _uiState.update { it.copy(venueReviews = null, venueReviewsLoading = false) }
        } else {
            loadVenueReviews(listing.merchantId)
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
                // тогда ответ уже не про то, что на экране.
                if (state.selectedListing?.merchantId != merchantId) state
                else state.copy(venueReviews = loaded, venueReviewsLoading = false)
            }
        }
    }

    /** Свои отзывы: по ним экран заказов прячет «Оценить» у оценённых. */
    private fun refreshMyReviews() {
        if (token == null) return
        viewModelScope.launch {
            runCatching { api.myReviews() }
                .onSuccess { list -> _uiState.update { it.copy(myReviews = list) } }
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

    fun reportReview(reviewId: String) {
        if (_uiState.value.isGuest) return promptAuth(AuthPrompt.PROFILE)
        viewModelScope.launch {
            runCatching { api.reportReview(reviewId) }
                .onSuccess { _uiState.update { it.copy(errorMessage = null) } }
                .onFailure { e -> _uiState.update { it.copy(errorMessage = e.message) } }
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
                    if (alreadyDone) refreshMyReviews()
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
            runCatching {
                api.listings(state.selectedCity.id, state.selectedCategory, here?.lat, here?.lng)
            }
                .onSuccess { data ->
                    val now = nowEpochSeconds()
                    val alive = data.filterNot { it.isExpiredAt(now) }
                    val previousIds = seenListingIds
                    seenListingIds = alive.mapTo(mutableSetOf()) { it.id }
                    if (previousIds != null && _uiState.value.notificationsEnabled) {
                        val freshFavourite = alive.firstOrNull {
                            it.id !in previousIds && it.venueKey in _uiState.value.favourites
                        }
                        if (freshFavourite != null && runCatching { ensureNotificationPermission() }.getOrDefault(false)) {
                            val lang = _uiState.value.language
                            scheduleReminder(
                                id = "favourite-${freshFavourite.id}",
                                title = t(lang, "Новый бокс в избранном", "Таңдаулы жерде жаңа бокс", "New box at a favourite"),
                                body = freshFavourite.headline,
                                atEpochSeconds = now + 2,
                            )
                        }
                    }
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
                }
                .onFailure { e ->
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
                }
        }
    }

    fun loadNews() {
        viewModelScope.launch {
            runCatching { api.news() }.onSuccess { response ->
                _uiState.update { it.copy(news = response.items) }
            }
        }
    }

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
        if (token == null) return
        viewModelScope.launch {
            runCatching { api.orders() }
                .onSuccess { list ->
                    val oldById = _uiState.value.orders.associateBy { it.id }
                    val newlyFinished = list.firstOrNull { order ->
                        oldById[order.id]?.status == OrderStatus.ACTIVE &&
                            (order.status == OrderStatus.PICKED_UP || order.status == OrderStatus.NO_SHOW)
                    }
                    _uiState.update { it.copy(orders = list) }
                    dropReminders(list)
                    if (newlyFinished != null && _uiState.value.notificationsEnabled &&
                        runCatching { ensureNotificationPermission() }.getOrDefault(false)
                    ) {
                        val lang = _uiState.value.language
                        scheduleReminder(
                            id = "review-${newlyFinished.id}",
                            title = t(lang, "Как вам бокс?", "Бокс ұнады ма?", "How was your box?"),
                            body = t(lang, "Оставьте отзыв о ${newlyFinished.listing.name}", "${newlyFinished.listing.name} туралы пікір қалдырыңыз", "Review ${newlyFinished.listing.name}"),
                            atEpochSeconds = nowEpochSeconds() + 5,
                        )
                    }
                    persist()
                    // Вместе с заказами — свои отзывы: без них экран заказов
                    // предлагает оценить то, что уже оценено.
                    refreshMyReviews()
                }
                .onFailure { e ->
                    if (e is SarqytApiException && e.code == ErrorCode.UNAUTHORIZED) logout()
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
        viewModelScope.launch { checkoutOne(listingId) }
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
            runCatching { api.createOrder(listingId) }
                .onSuccess { result ->
                    when (result) {
                        is CheckoutResult.Done -> { orderPlaced(result.order); paid = true }

                        // Счёт выставляет человек: показываем номер и ждём.
                        // Резерв бокса уже сделан, поэтому витрину
                        // перечитываем сразу, не дожидаясь оплаты.
                        is CheckoutResult.AwaitingInvoice -> {
                            val intent = result.intent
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
                    _uiState.update { it.copy(isPaymentLoading = false, errorMessage = e.userMessage()) }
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
        val minutes = if (expiresInMinutes > 0) expiresInMinutes else DEFAULT_PAYMENT_WAIT_MINUTES
        val deadline = TimeSource.Monotonic.markNow() + minutes.minutes
        while (true) {
            delay(PAYMENT_POLL_INTERVAL_MS)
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
     * Напоминание забрать заказ.
     *
     * Ставится за [REMINDER_BEFORE_SECONDS] до закрытия окна выдачи и
     * только если человек не выключил уведомления в профиле. Разрешение
     * спрашивается здесь, а не на запуске: в этот момент понятно, о чём
     * именно приложение собирается напомнить.
     */
    private suspend fun remindAboutPickup(order: Order) {
        if (!_uiState.value.notificationsEnabled) return
        val closesAt = order.listing.expiresAt
        if (closesAt <= 0) return
        val at = closesAt - REMINDER_BEFORE_SECONDS
        if (at <= nowEpochSeconds()) return
        if (!runCatching { ensureNotificationPermission() }.getOrDefault(false)) return
        val lang = _uiState.value.language
        val venue = order.listing.name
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
            atEpochSeconds = at,
        )
    }

    /** Заказ закрыт или отменён — будильник больше не нужен. */
    private fun dropReminders(orders: List<Order>) {
        orders.filter { it.status != OrderStatus.ACTIVE }.forEach { cancelReminder(it.id) }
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

    fun dismissPendingInvoice() {
        _uiState.update { it.copy(pendingInvoice = null) }
    }

    fun cancelOrder(orderId: String) {
        viewModelScope.launch {
            runCatching { api.cancelOrder(orderId) }
                .onSuccess { updated ->
                    _uiState.update { state ->
                        state.copy(orders = state.orders.map { if (it.id == updated.id) updated else it })
                    }
                    cancelReminder(updated.id)
                    persist()
                    loadListings()
                }
                .onFailure { e ->
                    _uiState.update { it.copy(errorMessage = e.userMessage()) }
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
                            cancelReminder(answer.order.id)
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
