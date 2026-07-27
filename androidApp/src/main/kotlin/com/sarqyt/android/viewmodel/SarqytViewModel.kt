package com.sarqyt.android.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sarqyt.model.Category
import com.sarqyt.model.City
import com.sarqyt.model.Gender
import com.sarqyt.model.Listing
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.UserProfile
import com.sarqyt.repository.MockListingRepository
import kotlinx.coroutines.delay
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
    val totalSavedMoney: Int = 0,
    val totalSavedCo2: Float = 0f,
    val errorMessage: String? = null,
    // Auth / onboarding / profile
    val appStage: AppStage = AppStage.AUTH,
    val isAuthLoading: Boolean = false,
    val user: UserProfile = UserProfile(),
    // Settings
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val notificationsEnabled: Boolean = true
)

enum class ConnectionStatus { LOADING, ONLINE, OFFLINE }

enum class AppStage { AUTH, ONBOARDING, MAIN }

enum class ThemeMode(val displayName: String) {
    LIGHT("Светлая"),
    DARK("Тёмная"),
    SYSTEM("Системная")
}

class SarqytViewModel : ViewModel() {

    private val repository = MockListingRepository()

    private val _uiState = MutableStateFlow(SarqytUiState())
    val uiState: StateFlow<SarqytUiState> = _uiState.asStateFlow()

    init {
        loadListings()
    }

    // ── Auth ──────────────────────────────────────────────
    // TODO: подключить к POST /auth/register, /auth/verify, /auth/social (backend ТЗ)

    fun login(phone: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthLoading = true) }
            delay(1200) // simulate network
            _uiState.update {
                it.copy(
                    isAuthLoading = false,
                    user = it.user.copy(phone = phone),
                    appStage = AppStage.MAIN
                )
            }
        }
    }

    fun register(name: String, phone: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthLoading = true) }
            delay(1200) // simulate network
            _uiState.update {
                it.copy(
                    isAuthLoading = false,
                    user = it.user.copy(firstName = name, phone = phone),
                    appStage = AppStage.ONBOARDING
                )
            }
        }
    }

    fun loginWithGoogle() {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthLoading = true) }
            delay(1400) // simulate OAuth
            _uiState.update {
                it.copy(isAuthLoading = false, appStage = AppStage.ONBOARDING)
            }
        }
    }

    // ── Onboarding ────────────────────────────────────────
    // TODO: подключить к POST /auth/onboarding

    fun completeOnboarding(firstName: String, lastName: String, gender: Gender?, age: Int?) {
        _uiState.update {
            it.copy(
                user = it.user.copy(
                    firstName = firstName.ifBlank { it.user.firstName },
                    lastName = lastName,
                    gender = gender,
                    age = age
                ),
                appStage = AppStage.MAIN
            )
        }
    }

    fun skipOnboarding() {
        _uiState.update { it.copy(appStage = AppStage.MAIN) }
    }

    fun logout() {
        _uiState.update {
            it.copy(user = UserProfile(), appStage = AppStage.AUTH, orders = emptyList())
        }
    }

    // ── Settings ──────────────────────────────────────────

    fun setThemeMode(mode: ThemeMode) {
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        _uiState.update { it.copy(notificationsEnabled = enabled) }
    }

    // ── City / listings ───────────────────────────────────

    fun selectCity(city: City) {
        if (city.id == _uiState.value.selectedCity.id) return
        _uiState.update { it.copy(selectedCity = city) }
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
            try {
                val data = repository.getListings(_uiState.value.selectedCategory)
                _uiState.update {
                    it.copy(
                        listings = data,
                        isLoading = false,
                        connectionStatus = ConnectionStatus.ONLINE
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        connectionStatus = ConnectionStatus.OFFLINE,
                        errorMessage = "Не удалось загрузить данные"
                    )
                }
            }
        }
    }

    // ── Orders ────────────────────────────────────────────

    fun placeOrder(listingId: Int) {
        viewModelScope.launch {
            _uiState.update { it.copy(isPaymentLoading = true) }
            try {
                val order = repository.createOrder(listingId, userId = "usr_demo_001")
                val saved = order.listing.oldPrice - order.listing.price
                _uiState.update { state ->
                    state.copy(
                        orders = listOf(order) + state.orders,
                        isPaymentLoading = false,
                        selectedListing = null,
                        totalSavedMoney = state.totalSavedMoney + saved,
                        totalSavedCo2 = state.totalSavedCo2 + 2.5f,
                        listings = state.listings.map { listing ->
                            if (listing.id == listingId) listing.copy(bagsLeft = listing.bagsLeft - 1)
                            else listing
                        }
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isPaymentLoading = false, errorMessage = "Не удалось оформить заказ")
                }
            }
        }
    }

    fun markOrderPickedUp(orderId: String) = updateOrderStatus(orderId, OrderStatus.PICKED_UP)

    fun cancelOrder(orderId: String) = updateOrderStatus(orderId, OrderStatus.CANCELLED)

    private fun updateOrderStatus(orderId: String, status: OrderStatus) {
        _uiState.update { state ->
            state.copy(
                orders = state.orders.map { order ->
                    if (order.id == orderId) order.copy(status = status) else order
                }
            )
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
