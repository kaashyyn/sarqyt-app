package com.sarqyt.web.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import com.sarqyt.web.ui.looksLikeEmail
import androidx.compose.runtime.setValue
import com.sarqyt.model.Order
import com.sarqyt.model.REVIEW_RATINGS
import com.sarqyt.model.Review
import com.sarqyt.model.UserProfile
import com.sarqyt.api.ErrorCode
import com.sarqyt.web.i18n.apiErrorText
import com.sarqyt.web.i18n.t
import com.sarqyt.web.net.WebApi
import com.sarqyt.web.net.WebApiException
import kotlinx.browser.sessionStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.get
import org.w3c.dom.set

private const val K_TOKEN = "sq.user.token"

/** Что показывает диалог входа прямо сейчас. */
enum class AuthStep { EMAIL, CODE, NAME }

/**
 * Аккаунт покупателя на сайте.
 *
 * Раньше витрина умела только показывать боксы: заказы, экономия и код
 * выдачи жили исключительно в мобильном приложении. Но человек, который
 * открыл сайт с ноутбука и уже покупал, должен видеть свой заказ и код —
 * иначе ему остаётся искать телефон, чтобы просто посмотреть четыре цифры.
 *
 * Токен лежит в sessionStorage — там же, где токены кабинета заведения
 * и админки. Раньше здесь был localStorage ради удобства: сайт открывают
 * с личного ноутбука, и вход заново при каждой вкладке раздражает. Но
 * токен покупателя живёт тридцать суток, то есть самый долгоживущий
 * токен системы лежал в единственном хранилище, которое переживает
 * закрытие браузера, — и на общем или рабочем компьютере доставался
 * следующему, кто сядет.
 *
 * Цена решения честная: вход заново в каждой новой вкладке. Если это
 * окажется дороже риска, правильный размен — не возврат к localStorage,
 * а отдельный короткий токен для веба.
 */
class AccountStore(private val api: WebApi, private val scope: CoroutineScope) {

    var user by mutableStateOf<UserProfile?>(null)
        private set
    var savedMoney by mutableStateOf(0)
        private set
    var savedCo2 by mutableStateOf(0f)
        private set
    var orders by mutableStateOf<List<Order>>(emptyList())
        private set

    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** Диалог входа: null — закрыт. */
    var step by mutableStateOf<AuthStep?>(null)
        private set
    /**
     * Диалоги живут в сторе, а не в состоянии кнопки в шапке: рисуются они
     * на верхнем уровне страницы, а открываются из меню — общее состояние
     * тут единственный способ их связать.
     */
    var deleteOpen by mutableStateOf(false)

    /** Номер, на который ушёл код: 10 цифр без +7. */
    var codeSentTo by mutableStateOf("")
        private set

    /** Код из ответа сервера — только в режиме разработки. */
    var devCode by mutableStateOf<String?>(null)
        private set

    var toast by mutableStateOf<String?>(null)

    val isAuthorized: Boolean get() = user != null

    init {
        sessionStorage[K_TOKEN]?.takeIf { it.isNotBlank() }?.let { saved ->
            api.setToken(saved)
            refresh()
        }
    }

    // ── Вход ─────────────────────────────────────────────────

    fun openLogin() {
        error = null
        devCode = null
        codeSentTo = ""
        step = AuthStep.EMAIL
    }

    fun closeLogin() {
        step = null
        error = null
        loading = false
    }

    fun requestCode(rawEmail: String) {
        // Нижний регистр — то же правило, что и на сервере: иначе на экране
        // кода окажется адрес в одном виде, а в базе он лежит в другом.
        val address = rawEmail.trim().lowercase()
        if (!looksLikeEmail(address)) return
        scope.launch {
            loading = true
            error = null
            runCatching { api.requestCode(address) }
                .onSuccess {
                    codeSentTo = address
                    devCode = it.devCode
                    step = AuthStep.CODE
                }
                .onFailure { error = it.message() }
            loading = false
        }
    }

    fun verify(code: String) {
        if (codeSentTo.isBlank()) return
        scope.launch {
            loading = true
            error = null
            runCatching { api.verify(codeSentTo, code) }
                .onSuccess { auth ->
                    api.setToken(auth.token)
                    sessionStorage[K_TOKEN] = auth.token
                    user = auth.user
                    devCode = null
                    // Новому покупателю нечего показывать в заказах, зато
                    // есть смысл спросить имя — им подписан код выдачи,
                    // который назовут на кассе.
                    step = if (auth.isNew || auth.user.firstName.isBlank()) AuthStep.NAME else null
                    if (step == null) toast = t("Вы вошли", "Сіз кірдіңіз", "You are signed in")
                    refresh()
                }
                .onFailure { error = it.message() }
            loading = false
        }
    }

    fun completeOnboarding(firstName: String, city: String) {
        scope.launch {
            loading = true
            error = null
            runCatching { api.onboarding(firstName.trim(), city) }
                .onSuccess {
                    user = it.user
                    step = null
                    toast = t("Готово, ${it.user.firstName}", "Дайын, ${it.user.firstName}", "All set, ${it.user.firstName}")
                }
                .onFailure { error = it.message() }
            loading = false
        }
    }

    /** Вернуться к вводу адреса — «не та почта». */
    fun backToEmail() {
        step = AuthStep.EMAIL
        error = null
        devCode = null
    }

    // ── Данные ───────────────────────────────────────────────

    fun refresh() {
        scope.launch {
            runCatching { api.me() }
                .onSuccess {
                    user = it.user
                    savedMoney = it.totalSavedMoney
                    savedCo2 = it.totalSavedCo2
                }
                .onFailure {
                    // Токен протух или аккаунт удалён — гасим сессию молча,
                    // а не показываем пустой профиль как рабочий.
                    if (it is WebApiException) forget()
                }
            if (user != null) {
                runCatching { api.myOrders() }.onSuccess { orders = it }
                // Вместе с заказами — свои отзывы: без них страница
                // предлагает оценить то, что уже оценено в приложении.
                runCatching { api.myReviews() }.onSuccess { myReviews = it }
            }
        }
    }

    fun cancel(orderId: String) {
        scope.launch {
            runCatching { api.cancelOrder(orderId) }
                .onSuccess {
                    toast = t(
                        "Заказ отменён, деньги вернутся на карту",
                        "Тапсырыс жойылды, ақша картаға қайтарылады",
                        "Order cancelled, the money will return to your card",
                    )
                    refresh()
                }
                .onFailure { toast = it.message() }
        }
    }

    // ── Отзывы ───────────────────────────────────────────────

    /** Свои отзывы. По ним видно, за какие заказы оценка уже стоит. */
    var myReviews by mutableStateOf<List<Review>>(emptyList())
        private set

    /** Заказ, форма отзыва по которому раскрыта. null — все свёрнуты. */
    var reviewOrderId by mutableStateOf<String?>(null)
        private set

    var reviewSending by mutableStateOf(false)
        private set

    /** Заказы, за которые оценка уже стоит. */
    val reviewedOrderIds: Set<String> get() = myReviews.map { it.orderId }.toSet()

    fun openReview(orderId: String) {
        reviewOrderId = orderId
    }

    fun closeReview() {
        reviewOrderId = null
        reviewSending = false
    }

    /**
     * Публикация отзыва.
     *
     * `ALREADY_REVIEWED` человеку не показываем: оценка есть, просто
     * список во вкладке устарел — перечитываем его, и форма уходит сама.
     */
    fun submitReview(orderId: String, rating: Int, text: String) {
        if (rating !in REVIEW_RATINGS || reviewSending) return
        reviewSending = true
        scope.launch {
            runCatching { api.createReview(orderId, rating, text.trim()) }
                .onSuccess { review ->
                    myReviews = myReviews + review
                    reviewOrderId = null
                    toast = t(
                        "Спасибо! Отзыв опубликован",
                        "Рахмет! Пікір жарияланды",
                        "Thank you! Your review is published",
                    )
                }
                .onFailure { e ->
                    reviewOrderId = null
                    if (e is WebApiException && e.code == ErrorCode.ALREADY_REVIEWED) {
                        runCatching { api.myReviews() }.onSuccess { myReviews = it }
                    } else {
                        toast = e.message()
                    }
                }
            reviewSending = false
        }
    }

    // ── Выдача по QR заведения ───────────────────────────────

    /** Что случилось после сканирования QR на кассе. */
    sealed interface PickupState {
        data object Idle : PickupState
        data object Sending : PickupState
        data class Done(val order: Order, val merchantName: String) : PickupState
        data class Failed(val message: String) : PickupState
    }

    var pickup by mutableStateOf<PickupState>(PickupState.Idle)
        private set

    /**
     * Подтверждение получения по токену из QR заведения.
     *
     * Заказ выбирает сервер — он же единственный знает, какой из них
     * активен в этом заведении. Клиент передаёт только то, что прочитал
     * с наклейки.
     */
    fun confirmPickup(token: String) {
        if (token.isBlank() || pickup is PickupState.Sending) return
        scope.launch {
            pickup = PickupState.Sending
            runCatching { api.pickupByQr(token) }
                .onSuccess {
                    pickup = PickupState.Done(it.order, it.merchantName)
                    refresh()
                }
                .onFailure { pickup = PickupState.Failed(it.message()) }
        }
    }

    fun resetPickup() {
        pickup = PickupState.Idle
    }

    // ── Выход и удаление ─────────────────────────────────────

    fun logout() {
        // Сначала гасим сессию на сервере: стереть токен только у себя мало,
        // если его успели скопировать.
        scope.launch { runCatching { api.userLogout() } }
        forget()
        toast = t("Вы вышли", "Сіз шықтыңыз", "You are signed out")
    }

    fun deleteAccount() {
        scope.launch {
            runCatching { api.deleteAccount() }
                .onSuccess {
                    forget()
                    toast = t("Аккаунт удалён", "Аккаунт жойылды", "Account deleted")
                }
                .onFailure { toast = it.message() }
        }
    }

    private fun forget() {
        api.setToken(null)
        sessionStorage.removeItem(K_TOKEN)
        user = null
        orders = emptyList()
        // Отзывы привязаны к аккаунту: на устройстве остался другой человек.
        myReviews = emptyList()
        reviewOrderId = null
        savedMoney = 0
        savedCo2 = 0f
        deleteOpen = false
    }
}

private fun Throwable.message(): String = when (this) {
    is WebApiException -> apiErrorText(code, message)
    else -> t(
        "Нет связи с сервером. Попробуйте ещё раз.",
        "Сервермен байланыс жоқ. Қайталап көріңіз.",
        "No connection to the server. Please try again.",
    )
}
