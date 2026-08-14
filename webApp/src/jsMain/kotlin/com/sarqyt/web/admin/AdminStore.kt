package com.sarqyt.web.admin

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sarqyt.api.AdminMerchantDto
import com.sarqyt.api.AdminOrderDto
import com.sarqyt.api.AdminOverview
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.SecuritySnapshot
import com.sarqyt.model.OrderStatus
import com.sarqyt.web.net.WebApi
import com.sarqyt.web.net.WebApiException
import kotlinx.browser.sessionStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.js.Date
import org.w3c.dom.get
import org.w3c.dom.set

private const val K_TOKEN = "sq.admin.token"

/**
 * Состояние админ-панели.
 *
 * Токен живёт в sessionStorage: панель открывают с личного ноутбука и
 * с телефона, и сессия должна умирать вместе со вкладкой, а не оставаться
 * в браузере до следующего года.
 *
 * Обзор и безопасность подтягиваются по таймеру, заказы и заведения —
 * по запросу: первое отвечает на вопрос «всё ли живо», второе смотрят
 * осознанно, и дёргать базу каждые пятнадцать секунд ради этого незачем.
 */
class AdminStore(private val api: WebApi, private val scope: CoroutineScope) {

    var overview by mutableStateOf<AdminOverview?>(null)
        private set
    var security by mutableStateOf<SecuritySnapshot?>(null)
        private set
    var orders by mutableStateOf<List<AdminOrderDto>>(emptyList())
        private set
    var ordersTotal by mutableStateOf(0)
        private set
    var merchants by mutableStateOf<List<AdminMerchantDto>>(emptyList())
        private set

    var authorized by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var loginError by mutableStateOf<String?>(null)
        private set
    /** Связь с сервером потеряна — показывается полосой, панель не очищается. */
    var offline by mutableStateOf(false)
        private set
    var updatedAt by mutableStateOf<String?>(null)
        private set
    var toast by mutableStateOf<String?>(null)

    /** Фильтры вкладки «Заказы»: в сторе, чтобы переживать переключение вкладок. */
    var orderStatus by mutableStateOf<OrderStatus?>(null)
        private set
    var orderQuery by mutableStateOf("")
        private set

    init {
        sessionStorage[K_TOKEN]?.takeIf { it.isNotBlank() }?.let { saved ->
            api.setToken(saved)
            authorized = true
            refresh()
        }
    }

    // ── Вход ─────────────────────────────────────────────────

    fun login(password: String) {
        if (password.isBlank()) return
        scope.launch {
            loading = true
            loginError = null
            runCatching { api.adminLogin(password) }
                .onSuccess { auth ->
                    api.setToken(auth.token)
                    sessionStorage[K_TOKEN] = auth.token
                    authorized = true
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
        scope.launch { runCatching { api.adminLogout() } }
        api.setToken(null)
        sessionStorage.removeItem(K_TOKEN)
        authorized = false
        overview = null
        security = null
        orders = emptyList()
        merchants = emptyList()
    }

    // ── Данные ───────────────────────────────────────────────

    /** Обзор и безопасность — то, что обновляется само. */
    fun refresh(silent: Boolean = false) {
        scope.launch {
            if (!silent) loading = true
            val ok = runCatching { api.adminOverview() }
                .onSuccess { overview = it }
                .onFailure { failed(it) }
                .isSuccess

            if (ok) {
                offline = false
                updatedAt = Date().toLocaleTimeString()
                runCatching { api.adminSecurity() }.onSuccess { security = it }
            }
            loading = false
        }
    }

    fun loadOrders() {
        scope.launch {
            runCatching { api.adminOrders(orderStatus, orderQuery) }
                .onSuccess {
                    orders = it.orders
                    ordersTotal = it.total
                }
                .onFailure { failed(it) }
        }
    }

    fun loadMerchants() {
        scope.launch {
            runCatching { api.adminMerchants() }
                .onSuccess { merchants = it.merchants }
                .onFailure { failed(it) }
        }
    }

    fun setOrderStatus(status: OrderStatus?) {
        orderStatus = status
        loadOrders()
    }

    fun setOrderQuery(value: String) {
        orderQuery = value
        loadOrders()
    }

    // ── Действия ─────────────────────────────────────────────

    fun cancelOrder(id: String) = act("Заказ $id отменён, деньги к возврату") {
        api.adminCancelOrder(id)
        loadOrders()
    }

    fun setMerchantActive(merchant: AdminMerchantDto, active: Boolean) = act(
        if (active) "«${merchant.name}» снова на витрине"
        else "«${merchant.name}» выключено, сессии кабинета сброшены",
    ) {
        api.adminSetMerchantActive(merchant.id, active)
        loadMerchants()
    }

    /**
     * Новый код кабинета показывается тостом и больше нигде: на сервере
     * лежит только его HMAC. Не записал — перевыпусти ещё раз.
     */
    fun reissueCode(merchant: AdminMerchantDto) {
        scope.launch {
            runCatching { api.adminReissueCode(merchant.id) }
                .onSuccess { toast = "Код для «${merchant.name}»: ${it.code} — запишите, второй раз не покажем" }
                .onFailure { toast = it.userMessage() }
        }
    }

    fun ban(ip: String, hours: Int) = act(
        if (hours == 0) "$ip забанен бессрочно" else "$ip забанен на $hours ч",
    ) {
        api.adminBan(ip, reason = "Забанен из панели", hours = hours)
        runCatching { api.adminSecurity() }.onSuccess { security = it }
    }

    fun unban(ip: String) = act("$ip разбанен") {
        api.adminUnban(ip)
        runCatching { api.adminSecurity() }.onSuccess { security = it }
    }

    fun resetLimits(ip: String) = act("Лимиты для $ip сброшены") {
        api.adminResetLimits(ip)
    }

    fun revoke(type: String, id: String) = act("Сессии сброшены") {
        api.adminRevoke(type, id)
    }

    private fun act(success: String, block: suspend () -> Unit) {
        scope.launch {
            runCatching { block() }
                .onSuccess { toast = success }
                .onFailure { toast = it.userMessage() }
        }
    }

    /**
     * 401 — токен протух: просим войти заново. Всё остальное — обрыв связи,
     * и панель остаётся на экране с последними данными: во время аварии
     * пустой экран хуже, чем данные минутной давности с честной пометкой.
     */
    private fun failed(error: Throwable) {
        if (error is WebApiException && error.code == ErrorCode.UNAUTHORIZED) {
            logout()
            loginError = "Сессия истекла, войдите заново"
        } else {
            offline = true
        }
    }
}

private fun Throwable.userMessage(): String = when (this) {
    is WebApiException -> message
    else -> "Нет связи с сервером"
}
