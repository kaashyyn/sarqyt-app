package com.sarqyt.web.partner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sarqyt.api.CreateListingRequest
import com.sarqyt.api.MerchantDto
import com.sarqyt.api.MerchantOrderDto
import com.sarqyt.api.PayoutsResponse
import com.sarqyt.model.Listing
import com.sarqyt.model.OrderStatus
import com.sarqyt.web.net.WebApi
import com.sarqyt.web.net.WebApiException
import kotlinx.browser.sessionStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.get
import org.w3c.dom.set

private const val K_TOKEN = "sq.partner.token"

/**
 * Состояние кабинета заведения.
 *
 * Раньше боксы и заказы жили в localStorage браузера: у каждого устройства
 * было своё состояние, а покупатель в приложении этих боксов не видел.
 * Теперь всё идёт через мерчант-API — витрина, приложение и кабинет
 * работают с одними данными.
 */
class PartnerStore(private val api: WebApi, private val scope: CoroutineScope) {

    var merchant by mutableStateOf<MerchantDto?>(null)
        private set
    var listings by mutableStateOf<List<Listing>>(emptyList())
        private set
    var orders by mutableStateOf<List<MerchantOrderDto>>(emptyList())
        private set
    var payouts by mutableStateOf<PayoutsResponse?>(null)
        private set

    var loading by mutableStateOf(false)
        private set
    var loginError by mutableStateOf<String?>(null)
        private set
    /** Последнее действие — показывается тостом. */
    var toast by mutableStateOf<String?>(null)

    val isAuthorized: Boolean get() = merchant != null

    init {
        // sessionStorage, а не localStorage: токен кабинета живёт до закрытия
        // вкладки и не остаётся навсегда в браузере планшета, который стоит
        // в зале и доступен смене.
        sessionStorage[K_TOKEN]?.takeIf { it.isNotBlank() }?.let { saved ->
            api.setToken(saved)
            refresh(silent = true)
        }
    }

    // ── Вход ─────────────────────────────────────────────────

    fun login(code: String) {
        if (code.isBlank()) return
        scope.launch {
            loading = true
            loginError = null
            runCatching { api.merchantLogin(code) }
                .onSuccess { auth ->
                    api.setToken(auth.token)
                    sessionStorage[K_TOKEN] = auth.token
                    merchant = auth.merchant
                    refresh()
                }
                .onFailure { e ->
                    loginError = when (e) {
                        is WebApiException -> e.message
                        else -> "Сервер недоступен. Проверьте, что бэкенд запущен."
                    }
                }
            loading = false
        }
    }

    fun logout() {
        // Сначала гасим сессию на сервере: стереть токен только у себя мало,
        // если его успели скопировать.
        scope.launch { runCatching { api.logout() } }
        api.setToken(null)
        sessionStorage.removeItem(K_TOKEN)
        merchant = null
        listings = emptyList()
        orders = emptyList()
        payouts = null
    }

    // ── Данные ───────────────────────────────────────────────

    fun refresh(silent: Boolean = false) {
        scope.launch {
            if (!silent) loading = true
            runCatching { api.merchantState() }
                .onSuccess { state ->
                    merchant = state.merchant
                    listings = state.listings
                    orders = state.orders
                }
                .onFailure {
                    // Токен протух или сервер недоступен — просим войти заново,
                    // а не показываем пустой кабинет как рабочий.
                    if (it is WebApiException) logout()
                }
            runCatching { api.payouts() }.onSuccess { payouts = it }
            loading = false
        }
    }

    // ── Боксы ────────────────────────────────────────────────

    fun addListing(
        description: String,
        price: Int,
        oldPrice: Int,
        bags: Int,
        date: String,
        from: String,
        to: String,
    ) {
        scope.launch {
            runCatching {
                api.createListing(CreateListingRequest(description, price, oldPrice, bags, date, from, to))
            }
                .onSuccess {
                    toast = "Бокс опубликован — $bags шт. на ${humanDate(date)}, $from–$to"
                    refresh(silent = true)
                }
                .onFailure { toast = it.userMessage() }
        }
    }

    fun withdraw(listingId: Int) {
        scope.launch {
            runCatching { api.withdrawListing(listingId) }
                .onSuccess {
                    val active = activeOrdersFor(listingId).size
                    toast = if (active == 0) {
                        "Бокс снят с публикации"
                    } else {
                        "Бокс снят, но $active оплаченных ${plural(active, "заказ", "заказа", "заказов")} надо выдать"
                    }
                    refresh(silent = true)
                }
                .onFailure { toast = it.userMessage() }
        }
    }

    // ── Выдача ───────────────────────────────────────────────

    sealed interface PickupResult {
        data class Ok(val order: MerchantOrderDto) : PickupResult
        data class Failed(val message: String) : PickupResult
    }

    /**
     * Подтверждение выдачи по коду. Проверку делает сервер: он же следит,
     * чтобы код принадлежал этому заведению и не был использован дважды.
     */
    fun confirmPickup(rawCode: String, onResult: (PickupResult) -> Unit) {
        val code = rawCode.trim().filter { it.isDigit() }
        if (code.length < 6) return
        scope.launch {
            runCatching { api.confirmPickup(code) }
                .onSuccess { order ->
                    toast = "Выдано: ${order.id} · ${order.customer}"
                    onResult(PickupResult.Ok(order))
                    refresh(silent = true)
                }
                .onFailure { onResult(PickupResult.Failed(it.userMessage())) }
        }
    }

    fun markNoShow(orderId: String) {
        scope.launch {
            runCatching { api.markNoShow(orderId) }
                .onSuccess {
                    toast = "Отмечено: не забрали"
                    refresh(silent = true)
                }
                .onFailure { toast = it.userMessage() }
        }
    }

    // ── Выборки ──────────────────────────────────────────────

    fun listing(id: Int): Listing? = listings.find { it.id == id }

    fun activeOrdersFor(listingId: Int) =
        orders.filter { it.listingId == listingId && it.status == OrderStatus.ACTIVE }

    val waitingPickup: List<MerchantOrderDto>
        get() = orders.filter { it.status == OrderStatus.ACTIVE }.sortedBy { it.window }

    /** Заказы по боксам, у которых окно выдачи сегодня. */
    val todayOrders: List<MerchantOrderDto>
        get() {
            val todayIds = listings.filter { isToday(it) }.map { it.id }.toSet()
            return orders.filter { it.listingId in todayIds }
        }

    fun gross(list: List<MerchantOrderDto>): Int =
        list.filter { it.status == OrderStatus.PICKED_UP || it.status == OrderStatus.NO_SHOW }
            .sumOf { it.pricePaid }

    fun payout(list: List<MerchantOrderDto>): Int {
        val g = gross(list)
        return g - g * (merchant?.commissionPct ?: 25) / 100
    }
}

private fun Throwable.userMessage(): String = when (this) {
    is WebApiException -> message
    else -> "Нет связи с сервером"
}
