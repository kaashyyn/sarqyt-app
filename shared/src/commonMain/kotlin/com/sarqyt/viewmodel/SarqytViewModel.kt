package com.sarqyt.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sarqyt.data.PersistedState
import com.sarqyt.data.SarqytStore
import com.sarqyt.model.Category
import com.sarqyt.model.City
import com.sarqyt.ui.i18n.Lang
import com.sarqyt.model.Gender
import com.sarqyt.model.Listing
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.UserProfile
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.KZT
import com.sarqyt.api.PaymentStatus
import com.sarqyt.network.CheckoutResult
import com.sarqyt.network.SarqytApi
import com.sarqyt.network.SarqytApiException
import com.sarqyt.ui.AppConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

/** Как часто спрашивать сервер, оплачен ли платёж. */
private const val PAYMENT_POLL_INTERVAL_MS = 4_000L

/** Сколько ждать оплату, если сервер не сообщил срок резерва. */
private const val DEFAULT_PAYMENT_WAIT_MINUTES = 15

data class SarqytUiState(
    val listings: List<Listing> = emptyList(),
    val orders: List<Order> = emptyList(),
    val selectedCategory: Category = Category.ALL,
    val selectedListing: Listing? = null,
    val selectedCity: City = City.DEFAULT,
    val isLoading: Boolean = false,
    val isPaymentLoading: Boolean = false,
    val connectionStatus: ConnectionStatus = ConnectionStatus.LOADING,
    val errorMessage: String? = null,
    /** true, пока состояние поднимается из хранилища — на это время держим splash. */
    val isRestoring: Boolean = true,
    // Auth / onboarding / profile
    val appStage: AppStage = AppStage.AUTH,
    val isAuthLoading: Boolean = false,
    val user: UserProfile = UserProfile(),
    /** Заполняется, когда сервер работает с SMS_SIMULATED: код видно прямо в UI. */
    val devCode: String? = null,
    val codeSent: Boolean = false,
    /** Сервер подтвердил, что оплата симулируется — экран оплаты скажет это честно. */
    val paymentsSimulated: Boolean = false,
    /**
     * Бокс зарезервирован, счёт выставляет человек через Kaspi Pay.
     *
     * Пока не null, экран оплаты показывает номер, на который придёт счёт,
     * вместо кнопки «Оплатить»: платить по ссылке в этом режиме негде.
     */
    val pendingInvoice: PendingInvoice? = null,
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
    val notificationsEnabled: Boolean = true
) {
    /**
     * Накопленная экономия считается по самим заказам, а не отдельным
     * счётчиком. Раньше счётчик рос при заказе и не уменьшался при отмене,
     * поэтому «сэкономлено» можно было накрутить отменами.
     */
    val totalSavedMoney: Int get() = orders.filter { it.status.countsTowardsSavings }.sumOf { it.savedMoney }
    val totalSavedCo2: Float get() = orders.filter { it.status.countsTowardsSavings }.map { it.savedCo2Kg }.sum()

    /** Бейдж на вкладке заказов: только те, что ещё ждут выдачи. */
    val activeOrderCount: Int get() = orders.count { it.status == OrderStatus.ACTIVE }
}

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

enum class AppStage { AUTH, ONBOARDING, MAIN }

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

    /** Приложение вышло на передний план или ушло с него. */
    fun setAppActive(active: Boolean) {
        appActive.value = active
    }

    init {
        viewModelScope.launch {
            restoreSession()
            runCatching { api.info() }.onSuccess { info ->
                _uiState.update { it.copy(paymentsSimulated = info.paymentsSimulated) }
            }
            if (_uiState.value.appStage == AppStage.MAIN) {
                refreshOrders()
            }
            loadListings()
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
                    !saved.signedIn || saved.token.isBlank() -> AppStage.AUTH
                    !saved.onboardingDone -> AppStage.ONBOARDING
                    else -> AppStage.MAIN
                },
                user = saved.user,
                selectedCity = City.ALL.find { c -> c.id == saved.cityId } ?: City.DEFAULT,
                themeMode = runCatching { ThemeMode.valueOf(saved.themeMode) }.getOrDefault(ThemeMode.SYSTEM),
                language = runCatching { Lang.valueOf(saved.language) }.getOrDefault(Lang.RU),
                notificationsEnabled = saved.notificationsEnabled,
                orders = saved.orders
            )
        }
    }

    private fun persist() {
        val s = _uiState.value
        viewModelScope.launch {
            store.save(
                PersistedState(
                    signedIn = s.appStage != AppStage.AUTH,
                    onboardingDone = s.appStage == AppStage.MAIN,
                    token = token.orEmpty(),
                    user = s.user,
                    cityId = s.selectedCity.id,
                    themeMode = s.themeMode.name,
                    language = s.language.name,
                    notificationsEnabled = s.notificationsEnabled,
                    orders = s.orders,
                    savedMoney = s.totalSavedMoney,
                    savedCo2 = s.totalSavedCo2
                )
            )
        }
    }

    // ── Auth ──────────────────────────────────────────────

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
        _uiState.update { it.copy(codeSent = false, devCode = null, errorMessage = null) }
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
                appStage = AppStage.AUTH,
                orders = emptyList(),
                codeSent = false,
                devCode = null
            )
        }
        viewModelScope.launch { store.clear() }
    }

    /**
     * Удаление аккаунта прямо из приложения — этого требует Google Play,
     * и до сих пор такой возможности не было ни в приложении, ни в API.
     */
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
        persist()
    }

    // ── City / listings ───────────────────────────────────

    fun selectCity(city: City) {
        if (city.id == _uiState.value.selectedCity.id) return
        _uiState.update { it.copy(selectedCity = city) }
        persist()
        loadListings()
    }

    fun selectCategory(category: Category) {
        _uiState.update { it.copy(selectedCategory = category) }
        loadListings()
    }

    fun selectListing(listing: Listing?) {
        _uiState.update { it.copy(selectedListing = listing) }
    }

    fun loadListings() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, connectionStatus = ConnectionStatus.LOADING) }
            val state = _uiState.value
            runCatching { api.listings(state.selectedCity.id, state.selectedCategory) }
                .onSuccess { data ->
                    _uiState.update {
                        it.copy(
                            listings = data,
                            isLoading = false,
                            connectionStatus = ConnectionStatus.ONLINE
                        )
                    }
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            connectionStatus = ConnectionStatus.OFFLINE,
                            errorMessage = e.userMessage()
                        )
                    }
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
                    _uiState.update { it.copy(orders = list) }
                    persist()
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
        viewModelScope.launch {
            _uiState.update { it.copy(isPaymentLoading = true, errorMessage = null) }
            runCatching { api.createOrder(listingId) }
                .onSuccess { result ->
                    when (result) {
                        is CheckoutResult.Done -> orderPlaced(result.order)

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
                                )
                            }
                            loadListings()
                            awaitPayment(intent.paymentId, intent.expiresInMinutes)
                        }

                        is CheckoutResult.Pending -> {
                            // Ссылка на оплату, если она есть: по QR человек
                            // платит сам, и без перехода экран «ждём оплату»
                            // остался бы тупиком.
                            _uiState.update { state ->
                                state.copy(
                                    isPaymentLoading = false,
                                    checkoutUrlEvent = result.payUrl.takeIf(String::isNotBlank),
                                )
                            }
                            loadListings()
                            awaitPayment(result.paymentId, result.expiresInMinutes)
                        }
                    }
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isPaymentLoading = false, errorMessage = e.userMessage()) }
                    loadListings()
                }
        }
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
    private suspend fun awaitPayment(paymentId: String, expiresInMinutes: Int) {
        val minutes = if (expiresInMinutes > 0) expiresInMinutes else DEFAULT_PAYMENT_WAIT_MINUTES
        val deadline = TimeSource.Monotonic.markNow() + minutes.minutes
        while (true) {
            delay(PAYMENT_POLL_INTERVAL_MS)
            // Шторку закрыли — ждать больше некому: сервер сам снимет
            // резерв, когда срок выйдет.
            if (_uiState.value.pendingInvoice == null && _uiState.value.selectedListing == null) return
            // Свёрнутое приложение сервер не опрашивает. Отсчёт срока при
            // этом идёт по часам, а не по числу попыток: время резерва
            // тикает на сервере и в свёрнутом виде тоже.
            appActive.first { it }
            if (deadline.hasPassedNow()) break
            val status = runCatching { api.paymentStatus(paymentId) }.getOrNull() ?: continue
            status.order?.let { order ->
                orderPlaced(order)
                return
            }
            if (status.status == PaymentStatus.FAILED) {
                _uiState.update {
                    it.copy(
                        pendingInvoice = null,
                        errorMessage = "Оплата не прошла. Бокс вернулся на витрину, деньги не списаны.",
                    )
                }
                loadListings()
                return
            }
        }
        // Срок вышел: молчать нельзя — человек остался бы смотреть
        // на «ждём счёт», которого уже никто не выставит.
        if (_uiState.value.pendingInvoice?.paymentId == paymentId) {
            _uiState.update {
                it.copy(
                    pendingInvoice = null,
                    errorMessage = "Счёт так и не оплатили — бокс вернулся на витрину. " +
                        "Можно оформить заново.",
                )
            }
            loadListings()
        }
    }

    /** Оплата подтверждена: заказ есть, экран оплаты может закрыться. */
    private suspend fun orderPlaced(order: Order) {
        _uiState.update { state ->
            state.copy(
                isPaymentLoading = false,
                pendingInvoice = null,
                selectedListing = null,
                orders = listOf(order) + state.orders.filterNot { it.id == order.id },
                orderPlacedEvent = order.id,
            )
        }
        persist()
        // Остаток изменился на сервере — перечитываем витрину,
        // чтобы счётчик боксов не разъезжался с реальностью.
        loadListings()
    }

    /** Сигнал о оформленном заказе обработан экраном. */
    fun consumeOrderPlaced() {
        _uiState.update { it.copy(orderPlacedEvent = null) }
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
                    persist()
                    loadListings()
                }
                .onFailure { e ->
                    _uiState.update { it.copy(errorMessage = e.userMessage()) }
                }
        }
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
