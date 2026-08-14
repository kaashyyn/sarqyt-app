package com.sarqyt.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sarqyt.data.PersistedState
import com.sarqyt.data.SarqytStore
import com.sarqyt.model.Category
import com.sarqyt.model.City
import com.sarqyt.model.Gender
import com.sarqyt.model.Listing
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.UserProfile
import com.sarqyt.network.SarqytApi
import com.sarqyt.network.SarqytApiException
import com.sarqyt.ui.AppConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
    // Settings
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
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
    fun requestCode(phone: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthLoading = true, errorMessage = null) }
            runCatching { api.requestCode(phone) }
                .onSuccess { dev ->
                    _uiState.update {
                        it.copy(isAuthLoading = false, codeSent = true, devCode = dev)
                    }
                }
                .onFailure { e -> failAuth(e) }
        }
    }

    /** Шаг 2: проверка кода. Новый пользователь уходит в онбординг. */
    fun verifyCode(phone: String, code: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthLoading = true, errorMessage = null) }
            runCatching { api.verify(phone, code) }
                .onSuccess { auth ->
                    token = auth.token
                    _uiState.update {
                        it.copy(
                            isAuthLoading = false,
                            codeSent = false,
                            devCode = null,
                            user = auth.user,
                            appStage = if (auth.isNew || auth.user.firstName.isBlank()) {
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

    fun completeOnboarding(firstName: String, lastName: String, gender: Gender?, age: Int?) {
        viewModelScope.launch {
            val city = _uiState.value.selectedCity.id
            runCatching { api.completeOnboarding(firstName, lastName, gender, age, city) }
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
                                age = age
                            ),
                            appStage = AppStage.MAIN
                        )
                    }
                }
            persist()
            refreshOrders()
        }
    }

    fun skipOnboarding() {
        _uiState.update { it.copy(appStage = AppStage.MAIN) }
        persist()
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

    fun refreshOrders() {
        if (token == null) return
        viewModelScope.launch {
            runCatching { api.orders() }
                .onSuccess { list ->
                    _uiState.update { it.copy(orders = list) }
                    persist()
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
                    val order = result.order
                    _uiState.update { state ->
                        state.copy(
                            isPaymentLoading = false,
                            selectedListing = null,
                            orders = if (order != null) listOf(order) + state.orders else state.orders
                        )
                    }
                    persist()
                    // Остаток изменился на сервере — перечитываем витрину,
                    // чтобы счётчик боксов не разъезжался с реальностью.
                    loadListings()
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isPaymentLoading = false, errorMessage = e.userMessage()) }
                    loadListings()
                }
        }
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
