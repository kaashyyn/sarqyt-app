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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

    /** Номер, на который ушёл код (10 цифр без +7). null — код ещё не запрашивали. */
    var codeSentTo by mutableStateOf<String?>(null)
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
        if (!looksLikeEmail(address)) return
        scope.launch {
            loading = true
            loginError = null
            runCatching { api.partnerRequestCode(address) }
                .onSuccess {
                    codeSentTo = address
                    devCode = it.devCode
                }
                .onFailure { loginError = it.loginMessage() }
            loading = false
        }
    }

    fun verifyCode(code: String) {
        val address = codeSentTo ?: return
        scope.launch {
            loading = true
            loginError = null
            runCatching { api.partnerVerify(address, code) }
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
        codeSentTo = null
        devCode = null
        loginError = null
    }

    fun logout() {
        // Сначала гасим сессию на сервере: стереть токен только у себя мало,
        // если его успели скопировать.
        scope.launch { runCatching { api.logout() } }
        api.setToken(null)
        sessionStorage.removeItem(K_TOKEN)
        merchant = null
        user = null
        listings = emptyList()
        orders = emptyList()
        payouts = null
        reviews = null
        pickupQr = null
        resetLogin()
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
            // Отзывы вместе с остальным состоянием кабинета: их читают
            // между делом, а не открывают ради них вкладку специально.
            runCatching { api.merchantOwnReviews() }.onSuccess { reviews = it }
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
        scope.launch {
            photoUploading = true
            runCatching { api.uploadPhoto(file) }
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
        scope.launch {
            profileSaving = true
            runCatching {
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
        scope.launch {
            runCatching { api.merchantContract() }
                .onSuccess {
                    contract = it
                    contractNeedsAccount = it == null
                }
                .onFailure { toast = it.userMessage() }
        }
    }

    /** Скачать договор — те самые байты, которые подписываются. */
    fun downloadContract() {
        val number = contract?.number ?: return
        scope.launch {
            runCatching { api.merchantContractDocument() }
                .onSuccess { downloadBytes(it, "$number.pdf", "application/pdf") }
                .onFailure { toast = it.userMessage() }
        }
    }

    /** Скачать файл подписи: его отдают вместе с договором тому, кто проверяет. */
    fun downloadSignature() {
        val number = contract?.number ?: return
        scope.launch {
            runCatching { api.merchantContractSignature() }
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
        scope.launch {
            signing = true
            signError = null
            ncaLayerMissing = false
            runCatching {
                val document = api.merchantContractDocument()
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
                                "NCALayer не отвечает. Установите его и запустите — без него подписать ЭЦП нельзя.",
                                "NCALayer жауап бермейді. Оны орнатып, іске қосыңыз — онсыз ЭЦҚ қою мүмкін емес.",
                                "NCALayer is not responding. Install and start it — signing is impossible without it.",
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
        scope.launch {
            signError = null
            ncaLayerMissing = false
            runCatching { api.startMobileSign() }
                .onSuccess {
                    mobileSign = it
                    awaitMobileSignature(it.token)
                }
                .onFailure { signError = it.userMessage() }
        }
    }

    /** Закрыть QR: человек передумал или подписал с компьютера. */
    fun cancelMobileSign() {
        mobileSign = null
    }

    private suspend fun awaitMobileSignature(token: String) {
        // Опрос, а не веб-сокет: одно соединение на десять минут ради
        // одного события — это лишний слой, который придётся чинить.
        // Раз в две секунды человек не замечает задержки.
        while (mobileSign?.token == token) {
            delay(POLL_INTERVAL_MS)
            val answer = runCatching { api.mobileSignStatus(token) }.getOrNull() ?: continue
            when (answer.status) {
                MobileSignStatus.WAITING -> Unit
                MobileSignStatus.SIGNED -> {
                    contract = answer.contract ?: contract
                    mobileSign = null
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
                    signError = t(
                        "Ссылка на подписание устарела — начните заново",
                        "Қол қою сілтемесі ескірді — қайтадан бастаңыз",
                        "The signing link has expired — start again",
                    )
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
        scope.launch {
            runCatching {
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
        scope.launch {
            runCatching {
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
        scope.launch {
            runCatching { api.withdrawListing(listingId) }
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
        if (code.length < 6) return
        scope.launch {
            runCatching { api.confirmPickup(code) }
                .onSuccess { order ->
                    toast = t("Выдано: ${order.id} · ${order.customer}", "Берілді: ${order.id} · ${order.customer}", "Handed over: ${order.id} · ${order.customer}")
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
        scope.launch {
            runCatching { api.pickupQr() }
                .onSuccess { pickupQr = it }
                .onFailure { toast = it.userMessage() }
        }
    }

    fun rotatePickupQr() {
        scope.launch {
            runCatching { api.rotatePickupQr() }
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

private fun Throwable.userMessage(): String = when (this) {
    is WebApiException -> apiErrorText(code, message)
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
