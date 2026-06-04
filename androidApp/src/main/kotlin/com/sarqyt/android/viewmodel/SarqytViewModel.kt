package com.sarqyt.android.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sarqyt.model.Category
import com.sarqyt.model.Listing
import com.sarqyt.model.Order
import com.sarqyt.repository.MockListingRepository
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
    val isLoading: Boolean = false,
    val isPaymentLoading: Boolean = false,
    val connectionStatus: ConnectionStatus = ConnectionStatus.LOADING,
    val totalSavedMoney: Int = 0,
    val totalSavedCo2: Float = 0f,
    val errorMessage: String? = null
)

enum class ConnectionStatus { LOADING, ONLINE, OFFLINE }

class SarqytViewModel : ViewModel() {

    private val repository = MockListingRepository()

    private val _uiState = MutableStateFlow(SarqytUiState())
    val uiState: StateFlow<SarqytUiState> = _uiState.asStateFlow()

    init {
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

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
