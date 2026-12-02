package com.sarqyt.web.partner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import com.sarqyt.web.ui.looksLikeEmail
import androidx.compose.runtime.setValue
import com.sarqyt.api.CreateListingRequest
import com.sarqyt.api.UpdateListingRequest
import com.sarqyt.api.DEFAULT_SERVICE_FEE
import com.sarqyt.api.MerchantDto
import com.sarqyt.model.MerchantReviews
import com.sarqyt.api.MerchantOrderDto
import com.sarqyt.api.MerchantPickupQrResponse
import com.sarqyt.api.MerchantUserDto
import com.sarqyt.api.UpdateMerchantProfileRequest
import com.sarqyt.api.ContractDto
import com.sarqyt.api.MobileSignStartResponse
import com.sarqyt.api.MobileSignStatus
import com.sarqyt.api.PayoutAccountDto
import com.sarqyt.api.PayoutsResponse
import com.sarqyt.model.Listing
import com.sarqyt.model.ListingKind
import com.sarqyt.model.OrderStatus
import com.sarqyt.web.i18n.count
import com.sarqyt.web.i18n.apiErrorText
import com.sarqyt.web.i18n.t
import com.sarqyt.web.net.WebApi
import com.sarqyt.web.net.WebApiException
import kotlinx.browser.sessionStorage
import org.w3c.files.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.js.Date
import org.w3c.dom.get
import org.w3c.dom.set

private const val K_TOKEN = "sq.partner.token"

/** Как часто кабинет спрашивает, подписали ли договор с телефона. */
private const val POLL_INTERVAL_MS = 2000L

/**
 * Состояние кабинета заведения.
 *
 * Раньше боксы и заказы жили в localStorage браузера: у каждого устройства
 * было своё состояние, а покупатель в приложении этих боксов не видел.
 * Теперь всё идёт через мерчант-API — витрина, приложение и кабинет
 * работают с одними данными.
 */
class PartnerStore(private val api: WebApi, private val scope: CoroutineScope) {

    private var sessionJob = SupervisorJob(scope.coroutineContext[Job])
    private var sessionScope = CoroutineScope(scope.coroutineContext + sessionJob)
    private var refreshing = false
    private var mobileSignJob: Job? = null
    private var desktopSignJob: Job? = null

    /** Canceled requests must never update a later login, even on error. */
    private suspend fun <T> request(block: suspend () -> T): Result<T> = try {
        currentCoroutineContext().ensureActive()
        val value = block()
        currentCoroutineContext().ensureActive()
        Result.success(value)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        currentCoroutineContext().ensureActive()
        Result.failure(failure)
    }

    private fun cancelSessionWork() {
        sessionJob.cancel()
        sessionJob = SupervisorJob(scope.coroutineContext[Job])
        sessionScope = CoroutineScope(scope.coroutineContext + sessionJob)
        refreshing = false
    }

    var merchant by mutableStateOf<MerchantDto?>(null)
        private set
    var listings by mutableStateOf<List<Listing>>(emptyList())
        private set
    var orders by mutableStateOf<List<MerchantOrderDto>>(emptyList())
        private set
    var payouts by mutableStateOf<PayoutsResponse?>(null)
        private set

    /** Отзывы о заведении. null — ещё не загружены. */
    var reviews by mutableStateOf<MerchantReviews?>(null)
        private set

    var user by mutableStateOf<MerchantUserDto?>(null)
        private set

    var loading by mutableStateOf(false)
        private set
    var loginError by mutableStateOf<String?>(null)
        private set
    var refreshError by mutableStateOf<String?>(null)
        private set
    var payoutsError by mutableStateOf<String?>(null)
        private set
    var reviewsError by mutableStateOf<String?>(null)
        private set
    var contractError by mutableStateOf<String?>(null)
        private set
    var contractLoading by mutableStateOf(false)
        private set
    var pickupSubmitting by mutableStateOf(false)
        private set
    val hasSavedSession: Boolean get() = !sessionStorage[K_TOKEN].isNullOrBlank()

    /** Номер, на который ушёл код (10 цифр без +7). null — код ещё не запрашивали. */
    var codeSentTo by mutableStateOf<String?>(null)
        private set
    var codeRequestVersion by mutableStateOf(0)
        private set

    /** Код из ответа сервера — только когда он запущен в режиме разработки. */
    var devCode by mutableStateOf<String?>(null)
        private set
    /** Последнее действие — показывается тостом. */
    var toast by mutableStateOf<String?>(null)

    // ── Договор ──────────────────────────────────────────────

    var contract by mutableStateOf<ContractDto?>(null)
        private set

    /** Договора нет и быть пока не может: в профиле не заполнены реквизиты. */
    var contractNeedsAccount by mutableStateOf(false)
        private set
    var signing by mutableStateOf(false)
        private set
    var mobileSignStarting by mutableStateOf(false)
        private set

    /**
     * Ошибка подписания — отдельно от тоста: она длиннее одной строки
     * и часто требует действия (поставить NCALayer, взять другой ключ),
     * а тост исчезает раньше, чем её дочитают.
     */
    var signError by mutableStateOf<String?>(null)
        private set

    /** Показать ли ссылку на установку NCALayer рядом с ошибкой. */
    var ncaLayerMissing by mutableStateOf(false)
        private set

    /** Начатое подписание с телефона: QR, диплинк и токен. null — не начинали. */
    var mobileSign by mutableStateOf<MobileSignStartResponse?>(null)
        private set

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
        if (code.isBlank() || loading) return
        loading = true
        sessionScope.launch {
            loginError = null
            request { api.merchantLogin(code) }
                .onSuccess { auth ->
                    api.setToken(auth.token)
                    sessionStorage[K_TOKEN] = auth.token
                    merchant = auth.merchant
                    refresh()
                }
                .onFailure { e -> loginError = e.loginMessage() }
            loading = false
        }
    }

    /**
     * Запрос кода на телефон. Номер хранится отдельно от поля ввода:
     * после отправки экран показывает, куда именно ушёл код, а повторная
     * отправка не зависит от того, что человек успел стереть в поле.
     */
    fun requestCode(rawEmail: String) {
        val address = rawEmail.trim().lowercase()
        if (!looksLikeEmail(address) || loading) return
        loading = true
        sessionScope.launch {
            loginError = null
            request { api.partnerRequestCode(address) }
                .onSuccess {
                    codeSentTo = address
                    codeRequestVersion += 1
                    devCode = it.devCode
                }
                .onFailure { loginError = it.loginMessage() }
            loading = false
        }
    }

    /**
     * [branchCode] — код филиала (`ALM-…`). Нужен, только если на почту
     * записано несколько филиалов: по нему сервер выбирает кабинет.
     */
    fun verifyCode(code: String, branchCode: String = "") {
        val address = codeSentTo ?: return
        if (loading || code.length != 6 || code.any { !it.isDigit() }) return
        loading = true
        sessionScope.launch {
            loginError = null
            request { api.partnerVerify(address, code, branchCode.trim().uppercase().takeIf(String::isNotEmpty)) }
                .onSuccess { auth ->
                    api.setToken(auth.token)
                    sessionStorage[K_TOKEN] = auth.token
                    merchant = auth.merchant
                    user = auth.user
                    codeSentTo = null
                    devCode = null
                    refresh()
                }
                .onFailure { loginError = it.loginMessage() }
            loading = false
        }
    }

    /** Вернуться к вводу номера. */
    fun resetLogin() {
        if (!isAuthorized) {
            cancelSessionWork()
            loading = false
        }
        codeSentTo = null
        devCode = null
        loginError = null
    }

    fun logout() {
        val departingToken = sessionStorage[K_TOKEN]
        clearSession()
        if (!departingToken.isNullOrBlank()) {
            scope.launch { request { api.logoutSession(departingToken) } }
        }
    }

    private fun clearSession() {
        cancelSessionWork()
        api.setToken(null)
        sessionStorage.removeItem(K_TOKEN)
        merchant = null
        user = null
        listings = emptyList()
        orders = emptyList()
        payouts = null
        reviews = null
        pickupQr = null
        contract = null
        mobileSign = null
        mobileSignJob = null
        desktopSignJob = null
        contractNeedsAccount = false
        ncaLayerMissing = false
        signError = null
        contractError = null
        refreshError = null
        payoutsError = null
        reviewsError = null
        toast = null
        loading = false
        signing = false
        mobileSignStarting = false
        contractLoading = false
        listingSaving = false
        profileSaving = false
        photoUploading = false
        pickupSubmitting = false
        publicationDraft.complete()
        codeSentTo = null
        devCode = null
        loginError = null
    }

    // ── Данные ───────────────────────────────────────────────

    fun refresh(silent: Boolean = false) {
        if (refreshing || !hasSavedSession) return
        refreshing = true
        if (!silent || !isAuthorized) loading = true
        sessionScope.launch {
            request { api.merchantState() }
                .onSuccess { state ->
                    refreshError = null
                    loginError = null
                    merchant = state.merchant
                    listings = state.listings
                    orders = state.orders
                }
                .onFailure { failure ->
                    if (failure is WebApiException && (failure.status == 401 || failure.code == com.sarqyt.api.ErrorCode.UNAUTHORIZED)) {
                        clearSession()
                        loginError = t("Сессия завершилась. Войдите заново.", "Сеанс аяқталды. Қайта кіріңіз.", "Your session has expired. Sign in again.")
                    } else {
                        refreshError = failure.userMessage()
                        if (!isAuthorized) loginError = refreshError
                        refreshing = false
                        loading = false
                    }
                    return@launch
                }
            request { api.payouts() }.onSuccess { payouts = it; payoutsError = null }
                .onFailure { payoutsError = it.userMessage() }
            // Отзывы вместе с остальным состоянием кабинета: их читают
            // между делом, а не открывают ради них вкладку специально.
            request { api.merchantOwnReviews() }.onSuccess { reviews = it; reviewsError = null }
                .onFailure { reviewsError = it.userMessage() }
            refreshing = false
            loading = false
        }
    }

    // ── Боксы ────────────────────────────────────────────────

    /** Идёт загрузка фотографии — на это время кнопка выбора занята. */
    var photoUploading by mutableStateOf(false)
        private set

    /**
     * Загрузить фотографию позиции.
     *
     * Адрес возвращается вызывающему, а не кладётся в состояние стора:
     * форма живёт своей жизнью, и фотография — её поле, наравне с ценой.
     */
    fun uploadPhoto(file: File, onDone: (String) -> Unit) {
        if (photoUploading) return
        photoUploading = true
        sessionScope.launch {
            request { api.uploadPhoto(file) }
                .onSuccess {
                    onDone(it)
                    toast = t("Фото загружено", "Фото жүктелді", "Photo uploaded")
                }
                .onFailure { toast = it.userMessage() }
            photoUploading = false
        }
    }

    // ── Профиль заведения ────────────────────────────────────

    /** Идёт сохранение профиля — на это время кнопка занята. */
    var profileSaving by mutableStateOf(false)
        private set

    /**
     * Сохранить карточку заведения.
     *
     * Ответ подставляется в состояние целиком: сервер приводит реквизиты
     * к банковскому виду и подрезает строки, и показать в форме то, что
     * человек набрал, вместо того, что сохранилось, значит соврать ему
     * о результате.
     */
    fun saveProfile(
        name: String,
        address: String,
        imageUrl: String,
        payoutAccount: PayoutAccountDto,
        onDone: () -> Unit = {},
    ) {
        if (profileSaving) return
        profileSaving = true
        sessionScope.launch {
            request {
                api.updateMerchantProfile(
                    UpdateMerchantProfileRequest(
                        name = name,
                        address = address,
                        imageUrl = imageUrl,
                        payoutAccount = payoutAccount,
                    ),
                )
            }
                .onSuccess {
                    merchant = it
                    toast = t("Профиль сохранён", "Профиль сақталды", "Profile saved")
                    onDone()
                }
                .onFailure { toast = it.userMessage() }
            profileSaving = false
        }
    }

    // ── Договор ──────────────────────────────────────────────

    /**
     * Загрузить договор.
     *
     * 404 значит не «ошибка», а «реквизитов ещё нет»: договор собирается
     * сервером сам, как только у заведения появляются БИН и счёт.
     */
    fun loadContract() {
        if (contractLoading) return
        contractLoading = true
        contractError = null
        sessionScope.launch {
            request { api.merchantContract() }
                .onSuccess {
                    contract = it
                    contractNeedsAccount = it == null
                }
                .onFailure { contractError = it.userMessage() }
            contractLoading = false
        }
    }

    /** Скачать договор — те самые байты, которые подписываются. */
    fun downloadContract() {
        val number = contract?.number ?: return
        sessionScope.launch {
            request { api.merchantContractDocument() }
                .onSuccess { downloadBytes(it, "$number.pdf", "application/pdf") }
                .onFailure { toast = it.userMessage() }
        }
    }

    /** Скачать файл подписи: его отдают вместе с договором тому, кто проверяет. */
    fun downloadSignature() {
        val number = contract?.number ?: return
        sessionScope.launch {
            request { api.merchantContractSignature() }
                .onSuccess { downloadBytes(it, "$number.p7s", "application/pkcs7-signature") }
                .onFailure { toast = it.userMessage() }
        }
    }

    /**
     * Подписать договор ЭЦП.
     *
     * Документ берём с сервера прямо перед подписанием и его же отдаём
     * в NCALayer: подписывать нужно ровно те байты, которые сервер потом
     * будет сверять. Пересобирать документ на клиенте нельзя — подпись
     * встанет под чужой файл.
     */
    fun signContract() {
        if (signing || mobileSignStarting || mobileSign != null || contract?.status != com.sarqyt.api.ContractStatus.PREPARED) return
        signing = true
        desktopSignJob = sessionScope.launch {
            signError = null
            ncaLayerMissing = false
            request {
                val document = api.merchantContractDocument(forSigning = true)
                val cms = NcaLayer.signCms(document.toBase64())
                api.signMerchantContract(cms)
            }
                .onSuccess {
                    contract = it
                    toast = t("Договор подписан", "Шарт қол қойылды", "Contract signed")
                }
                .onFailure { failure ->
                    when (failure) {
                        // Отказ — не ошибка: человек закрыл окно выбора ключа.
                        is NcaLayer.Cancelled -> Unit
                        is NcaLayer.NotRunning -> {
                            ncaLayerMissing = true
                            signError = t(
                                "Не удалось подключиться к NCALayer. Запустите программу и обновите страницу. Если браузер запросит доступ к локальной сети, разрешите его для этого сайта.",
                                "NCALayer-ге қосылу мүмкін болмады. Бағдарламаны іске қосып, бетті жаңартыңыз. Браузер жергілікті желіге кіруге рұқсат сұраса, осы сайтқа рұқсат беріңіз.",
                                "Could not connect to NCALayer. Start the application and refresh the page. If your browser asks for local network access, allow it for this site.",
                            )
                        }
                        is NcaLayer.Failed -> signError = failure.message
                        else -> signError = failure.userMessage()
                    }
                }
            signing = false
        }
    }

    /**
     * Подписать с телефона через eGov mobile.
     *
     * Сервер заводит одноразовую ссылку, мы показываем её QR-кодом или
     * кнопкой — и ждём. Подпись придёт не сюда: eGov mobile отдаст её
     * прямо серверу, а кабинет узнает об этом опросом. Поэтому опрос
     * и нужен: связи между телефоном и этой вкладкой нет никакой.
     */
    fun startMobileSign() {
        if (signing || mobileSignStarting || mobileSign != null || contract?.status != com.sarqyt.api.ContractStatus.PREPARED) return
        mobileSignStarting = true
        mobileSignJob = sessionScope.launch {
            signError = null
            ncaLayerMissing = false
            try {
                val session = request { api.startMobileSign() }.getOrThrow()
                mobileSign = session
                mobileSignStarting = false
                awaitMobileSignature(session.token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mobileSign = null
                signError = e.userMessage()
            } finally {
                if (currentCoroutineContext().isActive) mobileSignStarting = false
            }
        }
    }

    /** Закрыть QR: человек передумал или подписал с компьютера. */
    fun cancelMobileSign() {
        mobileSignJob?.cancel()
        mobileSignJob = null
        mobileSign = null
        mobileSignStarting = false
        signError = null
    }

    fun cancelDesktopSign() {
        desktopSignJob?.cancel()
        desktopSignJob = null
        signing = false
        signError = null
    }

    private suspend fun awaitMobileSignature(token: String) {
        // Опрос, а не веб-сокет: одно соединение на десять минут ради
        // одного события — это лишний слой, который придётся чинить.
        // Раз в две секунды человек не замечает задержки.
        while (mobileSign?.token == token) {
            val expiresAt = Date.parse(mobileSign!!.expiresAt)
            if (!expiresAt.isFinite() || Date.now() >= expiresAt) {
                mobileSign = null
                signError = expiredSigningMessage()
                return
            }
            delay(POLL_INTERVAL_MS)
            if (mobileSign?.token != token) return
            val result = request { api.mobileSignStatus(token) }
            if (mobileSign?.token != token) return
            val failure = result.exceptionOrNull()
            if (failure != null) {
                if (failure is WebApiException && failure.status in setOf(401, 403, 404, 410)) {
                    mobileSign = null
                    signError = if (failure.status == 404 || failure.status == 410) expiredSigningMessage() else failure.userMessage()
                    return
                }
                signError = t("Не удалось проверить подпись. Повторяем проверку…", "Қолтаңбаны тексеру мүмкін болмады. Қайта тексерілуде…", "Could not check the signature. Retrying…")
                continue
            }
            val answer = result.getOrThrow()
            when (answer.status) {
                MobileSignStatus.WAITING -> signError = null
                MobileSignStatus.SIGNED -> {
                    val signed = answer.contract ?: request { api.merchantContract() }.getOrThrow()
                    check(signed?.status == com.sarqyt.api.ContractStatus.SIGNED)
                    contract = signed
                    mobileSign = null
                    signError = null
                    toast = t("Договор подписан", "Шарт қол қойылды", "Contract signed")
                    return
                }
                MobileSignStatus.REJECTED -> {
                    mobileSign = null
                    signError = answer.error.ifBlank {
                        t("Подпись не принята", "Қолтаңба қабылданбады", "Signature rejected")
                    }
                    return
                }
                MobileSignStatus.EXPIRED -> {
                    mobileSign = null
                    signError = expiredSigningMessage()
                    return
                }
            }
        }
    }

    var listingSaving by mutableStateOf(false)
        private set
    private val publicationDraft = com.sarqyt.api.ListingPublicationDraft()

    fun addListing(
        description: String,
        price: Int,
        oldPrice: Int,
        bags: Int,
        date: String,
        from: String,
        to: String,
        kind: ListingKind = ListingKind.SURPRISE_BOX,
        title: String = "",
        photoUrl: String = "",
        onDone: () -> Unit = {},
    ) {
        if (listingSaving) return
        listingSaving = true
        sessionScope.launch {
            request {
                api.createListing(
                    publicationDraft.prepare(CreateListingRequest(
                        description = description,
                        price = price,
                        oldPrice = oldPrice,
                        bags = bags,
                        date = date,
                        from = from,
                        to = to,
                        kind = kind,
                        title = title,
                        photoUrl = photoUrl,
                    )),
                )
            }
                .onSuccess {
                    publicationDraft.complete()
                    onDone()
                    val what = if (kind == ListingKind.ITEM) title else t("Бокс", "Бокс", "Box")
                    toast = t(
                        "$what опубликован — $bags шт. на ${humanDate(date)}, $from–$to",
                        "$what жарияланды — ${humanDate(date)} күні $bags дана, $from–$to",
                        "$what published — $bags for ${humanDate(date)}, $from–$to",
                    )
                    refresh(silent = true)
                }
                .onFailure { toast = it.userMessage() }
            listingSaving = false
        }
    }

    /**
     * Правка выставленной позиции.
     *
     * @param onDone вызывается только при успехе — форма закрывается,
     *   а при ошибке остаётся заполненной: набранное заново набирать
     *   не должен никто.
     */
    fun updateListing(
        listingId: Int,
        description: String,
        price: Int,
        oldPrice: Int,
        bags: Int,
        from: String,
        to: String,
        title: String = "",
        photoUrl: String = "",
        onDone: () -> Unit = {},
    ) {
        if (listingSaving) return
        listingSaving = true
        sessionScope.launch {
            request {
                api.updateListing(
                    listingId,
                    UpdateListingRequest(
                        description = description,
                        price = price,
                        oldPrice = oldPrice,
                        bags = bags,
                        from = from,
                        to = to,
                        title = title,
                        photoUrl = photoUrl,
                    ),
                )
            }
                .onSuccess {
                    toast = t(
                        "Изменения сохранены — $bags шт., $from–$to, ${price} ₸",
                        "Өзгерістер сақталды — $bags дана, $from–$to, ${price} ₸",
                        "Changes saved — $bags pcs, $from–$to, ${price} ₸",
                    )
                    onDone()
                    refresh(silent = true)
                }
                .onFailure { toast = it.userMessage() }
            listingSaving = false
        }
    }

    fun withdraw(listingId: Int) {
        sessionScope.launch {
            request { api.withdrawListing(listingId) }
                .onSuccess {
                    val active = activeOrdersFor(listingId).size
                    toast = if (active == 0) {
                        t("Бокс снят с публикации", "Бокс жарияланымнан алынды", "Box withdrawn")
                    } else {
                        run {
                            val n = count(active, "оплаченный заказ", "оплаченных заказа", "оплаченных заказов",
                                "төленген тапсырыс", "paid order", "paid orders")
                            t(
                                "Бокс снят, но $n надо выдать",
                                "Бокс алынды, бірақ $n беру қажет",
                                "Box withdrawn, but $n still need handing over",
                            )
                        }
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
        if (code.length != 6 || pickupSubmitting) return
        pickupSubmitting = true
        sessionScope.launch {
            request { api.confirmPickup(code) }
                .onSuccess { order ->
                    toast = t("Выдано: ${order.id} · ${order.customer}", "Берілді: ${order.id} · ${order.customer}", "Handed over: ${order.id} · ${order.customer}")
                    onResult(PickupResult.Ok(order))
                    refresh(silent = true)
                }
                .onFailure { onResult(PickupResult.Failed(it.userMessage())) }
            pickupSubmitting = false
        }
    }

    fun markNoShow(orderId: String) {
        sessionScope.launch {
            request { api.markNoShow(orderId) }
                .onSuccess {
                    toast = t("Отмечено: не забрали", "Белгіленді: алынбады", "Marked as not collected")
                    refresh(silent = true)
                }
                .onFailure { toast = it.userMessage() }
        }
    }

    // ── QR выдачи ────────────────────────────────────────────

    /** QR заведения: гость сканирует его и подтверждает получение сам. */
    var pickupQr by mutableStateOf<MerchantPickupQrResponse?>(null)
        private set

    /**
     * Грузится по требованию, а не вместе с состоянием кабинета: код нужен
     * один раз — распечатать, — а тянуть картинку в каждом опросе заказов
     * незачем.
     */
    fun loadPickupQr() {
        if (pickupQr != null) return
        sessionScope.launch {
            request { api.pickupQr() }
                .onSuccess { pickupQr = it }
                .onFailure { toast = it.userMessage() }
        }
    }

    fun rotatePickupQr() {
        sessionScope.launch {
            request { api.rotatePickupQr() }
                .onSuccess {
                    pickupQr = it
                    toast = t(
                        "QR перевыпущен — распечатайте новый, старый больше не работает",
                        "QR қайта шығарылды — жаңасын басып шығарыңыз, ескісі жұмыс істемейді",
                        "QR reissued — print the new one, the old sticker no longer works",
                    )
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

    /**
     * Постоянная часть цены за сервис у этого заведения.
     *
     * Полная цена за сервис считается от цены бокса
     * ([com.sarqyt.api.serviceFeeFor]) и в карточке заведения не хранится.
     */
    val serviceFee: Int get() = merchant?.serviceFee ?: DEFAULT_SERVICE_FEE

    /**
     * Сколько из этих заказов уйдёт заведению. Покупатель платит цену
     * бокса и сбор, заведению достаётся цена — то есть оплаченное
     * минус сбор.
     */
    fun payout(list: List<MerchantOrderDto>): Int =
        list.filter { it.status == OrderStatus.PICKED_UP || it.status == OrderStatus.NO_SHOW }
            .sumOf { (it.pricePaid - it.serviceFee).coerceAtLeast(0) }
}

private fun expiredSigningMessage(): String = t(
    "Ссылка на подписание устарела — начните заново",
    "Қол қою сілтемесі ескірді — қайтадан бастаңыз",
    "The signing link has expired — start again",
)

private fun Throwable.userMessage(): String = when (this) {
    // Validation messages are written for the partner: they identify the
    // certificate, business ID or field that needs attention. Preserve them.
    is WebApiException -> if (code in setOf(com.sarqyt.api.ErrorCode.VALIDATION, com.sarqyt.api.ErrorCode.FORBIDDEN) && message.isNotBlank()) {
        message
    } else apiErrorText(code, message)
    else -> t("Нет связи с сервером", "Сервермен байланыс жоқ", "No connection to the server")
}

private fun Throwable.loginMessage(): String = when (this) {
    is WebApiException -> apiErrorText(code, message)
    else -> t(
        "Сервер недоступен. Проверьте связь и попробуйте ещё раз.",
        "Сервер қолжетімсіз. Байланысты тексеріп, қайталап көріңіз.",
        "The server is unavailable. Check your connection and try again.",
    )
}
