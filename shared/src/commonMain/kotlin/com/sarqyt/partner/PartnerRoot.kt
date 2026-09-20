package com.sarqyt.partner

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import coil3.compose.AsyncImage
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sarqyt.api.MerchantStateResponse
import com.sarqyt.api.SERVICE_FEE_PERCENT
import com.sarqyt.api.MerchantDto
import com.sarqyt.api.CreateListingRequest
import com.sarqyt.api.PayoutsResponse
import com.sarqyt.api.PayoutDto
import com.sarqyt.model.MerchantReviews
import com.sarqyt.model.REVIEW_RATINGS
import com.sarqyt.model.Review
import com.sarqyt.api.ContractDto
import com.sarqyt.api.MobileSignStartResponse
import com.sarqyt.api.MobileSignStatus
import com.sarqyt.api.MerchantPickupQrResponse
import com.sarqyt.api.PayoutAccountDto
import com.sarqyt.api.MerchantOrderDto
import com.sarqyt.api.UpdateMerchantProfileRequest
import com.sarqyt.api.UpdateListingRequest
import com.sarqyt.model.Listing
import com.sarqyt.model.ListingKind
import com.sarqyt.model.Category
import com.sarqyt.model.OrderStatus
import com.sarqyt.network.SarqytApi
import com.sarqyt.network.SarqytApiException
import com.sarqyt.api.ErrorCode
import com.sarqyt.platform.PartnerTokenStore
import com.sarqyt.platform.QrCodeImage
import com.sarqyt.platform.openUrl
import com.sarqyt.platform.pickPhoto
import com.sarqyt.platform.shareFile
import com.sarqyt.platform.loadPartnerLanguage
import com.sarqyt.platform.savePartnerLanguage
import com.sarqyt.ui.AppConfig
import com.sarqyt.ui.SarqytSplash
import com.sarqyt.ui.rememberSarqytSplash
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.i18n.Lang
import com.sarqyt.ui.i18n.LocalLang
import com.sarqyt.ui.screen.AuthScreen
import com.sarqyt.ui.screen.formatTenge
import com.sarqyt.ui.theme.DarkBorder
import com.sarqyt.ui.theme.DarkCard
import com.sarqyt.ui.theme.DarkBackground
import com.sarqyt.ui.theme.DarkSurfaceAlt
import com.sarqyt.ui.theme.DarkText
import com.sarqyt.ui.theme.DarkTextMuted
import com.sarqyt.ui.theme.LocalDarkTheme
import com.sarqyt.ui.theme.SarqytGreen
import com.sarqyt.ui.theme.SarqytGreenDarker
import com.sarqyt.ui.theme.SarqytGreenLight
import com.sarqyt.ui.theme.SarqytTheme
import com.sarqyt.ui.theme.SarqytWordmark
import com.sarqyt.ui.theme.SlateBackground
import com.sarqyt.ui.theme.SlateBorder
import com.sarqyt.ui.theme.SlateCard
import com.sarqyt.ui.theme.SlateSurfaceAlt
import com.sarqyt.ui.theme.SlateText
import com.sarqyt.ui.theme.SlateTextMuted
import com.sarqyt.ui.theme.sarqytAccent
import com.sarqyt.ui.theme.sarqytBackground
import com.sarqyt.ui.theme.sarqytBrandBackground
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import sarqyt.shared.generated.resources.Res
import sarqyt.shared.generated.resources.sarqyt_logo_mark

// Палитра кабинета — та же, что у покупательского приложения (ui/theme/Theme.kt).
// Своих ink()/accent()/canvas() здесь больше нет: партнёр и покупатель — один
// продукт, и два разных зелёных читались как два разных сервиса. Цвета
// берутся из темы, поэтому кабинет умеет тёмную тему так же, как витрина.
@Composable private fun ink(): Color = if (LocalDarkTheme.current) DarkText else SlateText
@Composable private fun inkSoft(): Color = if (LocalDarkTheme.current) DarkTextMuted else SlateTextMuted
@Composable private fun canvas(): Color = if (LocalDarkTheme.current) DarkBackground else SlateBackground
@Composable private fun card(): Color = if (LocalDarkTheme.current) DarkCard else SlateCard
@Composable private fun line(): Color = if (LocalDarkTheme.current) DarkBorder else SlateBorder
@Composable private fun wash(): Color = if (LocalDarkTheme.current) DarkSurfaceAlt else SlateSurfaceAlt
@Composable private fun accent(): Color = sarqytAccent()

/** Опасное действие: выход из кабинета. На тёмном фоне красный светлее. */
@Composable private fun danger(): Color = if (LocalDarkTheme.current) Color(0xFFFF8A75) else Color(0xFFC84535)

private const val CODE_LENGTH = 6

/** Анкета заведения живёт на сайте: в приложении её дублировать незачем. */
private const val PARTNER_SITE = "https://partner.sarqytapp.com"

private fun partnerDemoState(): PartnerUiState {
    val merchant = MerchantDto(
        id = "demo-cafe",
        name = "Демо-кафе Sarqyt",
        category = Category.CAFE,
        city = "almaty",
        address = "проспект Абая, 44",
        imageUrl = "https://images.unsplash.com/photo-1554118811-1e0d58224f24?auto=format&fit=crop&w=900&q=80",
        payoutAccount = PayoutAccountDto("DEMO-NO-BANK-ACCOUNT", "DEMO", "000000000000", "DEMO — sample only"),
        ownerEmail = "demo@example.invalid",
    )
    val listings = listOf(
        Listing(101, merchant.id, merchant.name, Category.CAFE, title = "Вечерний сюрприз-бокс", lat = 43.24, lng = 76.92, bagsLeft = 4, bagsTotal = 8, price = 1200, oldPrice = 2400, pickupTime = "21:00 – 22:30", address = merchant.address, description = "Свежая выпечка и блюда дня", imageUrl = merchant.imageUrl, reviewCount = 28),
        Listing(102, merchant.id, merchant.name, Category.DESSERT, ListingKind.ITEM, "Набор десертов", lat = 43.24, lng = 76.92, bagsLeft = 2, bagsTotal = 5, price = 1500, oldPrice = 3000, pickupTime = "20:30 – 22:00", address = merchant.address, description = "Три десерта сегодняшнего приготовления", imageUrl = merchant.imageUrl, reviewCount = 28),
    )
    val orders = listOf(
        MerchantOrderDto("S-1048", 101, "482731", "Айдана", 1200, OrderStatus.ACTIVE, "21:00 – 22:30", "Сегодня, 17:42"),
        MerchantOrderDto("S-1047", 102, "613205", "Данияр", 1500, OrderStatus.ACTIVE, "20:30 – 22:00", "Сегодня, 17:18"),
        MerchantOrderDto("S-1041", 101, "395104", "Мария", 1200, OrderStatus.PICKED_UP, "18:00 – 19:00", "Сегодня, 16:05"),
    )
    val reviews = MerchantReviews(
        merchant.id, 4.8f, 28,
        listOf(
            Review("r1", merchant.id, "S-1041", "Мария", 5, "Очень хороший набор, всё свежее и аккуратно упаковано!", merchantReply = "Спасибо! Будем рады видеть вас снова.", listingTitle = "Вечерний сюрприз-бокс"),
            Review("r2", merchant.id, "S-1036", "Алия", 4, "Забрала быстро, десерты понравились всей семье.", listingTitle = "Набор десертов"),
        ),
    )
    val payouts = PayoutsResponse(
        gross = 186400, commission = 21400, net = 165000, closedOrders = 126,
        paid = 148500, pending = 16500,
        payouts = listOf(
            PayoutDto("p2", merchant.id, merchant.name, 24300, 18, 3200, "31 августа, 22:15", "KZ12…5678", "ИП Sarqyt Cafe"),
            PayoutDto("p1", merchant.id, merchant.name, 19800, 15, 2800, "30 августа, 22:09", "KZ12…5678", "ИП Sarqyt Cafe"),
        ),
    )
    return PartnerUiState(
        dashboard = MerchantStateResponse(merchant, listings, orders),
        payouts = payouts,
        reviews = reviews,
        contract = ContractDto("DEMO-001", com.sarqyt.api.ContractStatus.PREPARED, "Demo", "", "Demo"),
        demo = true,
    )
}

enum class PartnerLanguage { RU, KZ, EN }
private val LocalPartnerLanguage = staticCompositionLocalOf { PartnerLanguage.RU }
private fun tr(language: PartnerLanguage, ru: String, kz: String, en: String): String = when (language) {
    PartnerLanguage.RU -> ru
    PartnerLanguage.KZ -> kz
    PartnerLanguage.EN -> en
}
@Composable private fun pt(ru: String, kz: String, en: String): String = tr(LocalPartnerLanguage.current, ru, kz, en)

data class PartnerUiState(
    val email: String = "",
    val code: String = "",
    val codeRequested: Boolean = false,
    val loading: Boolean = false,
    val error: String = "",
    val devCode: String = "",
    val dashboard: MerchantStateResponse? = null,
    val payouts: PayoutsResponse? = null,
    /** Отзывы о заведении. null — вкладку ещё не открывали. */
    val reviews: MerchantReviews? = null,
    val contract: ContractDto? = null,
    val pickupQr: MerchantPickupQrResponse? = null,
    val mobileSign: MobileSignStartResponse? = null,
    val photoUploading: Boolean = false,
    val pickupRevision: Int = 0,
    val publicationRevision: Int = 0,
    val notice: String = "",
    val hasSavedSession: Boolean = false,
    /** Человек сам нажал «Войти» или упёрся в действие, которому нужен аккаунт. */
    val loginOpen: Boolean = false,
    /** Local samples used only by explicit previews and tests. */
    val demo: Boolean = false,
    val language: PartnerLanguage = runCatching { PartnerLanguage.valueOf(loadPartnerLanguage()) }.getOrDefault(PartnerLanguage.RU),
)

class PartnerViewModel(initialToken: String? = PartnerTokenStore.load(), preview: Boolean = false) : ViewModel() {
    private var token: String? = initialToken
    private val api = SarqytApi(
        baseUrl = AppConfig.apiBaseUrl.ifBlank { "https://api.sarqytapp.com" },
        tokenProvider = { token },
    )
    private val mutable = MutableStateFlow(
        if (preview) partnerDemoState() else PartnerUiState(hasSavedSession = !token.isNullOrBlank()),
    )
    val state: StateFlow<PartnerUiState> = mutable.asStateFlow()
    private val publicationDraft = com.sarqyt.api.ListingPublicationDraft()

    init {
        if (!token.isNullOrBlank()) refresh()
    }

    fun openLogin() = mutable.update { it.copy(loginOpen = true, error = "") }

    /** Закрыть вход и вернуться к рассказу о кабинете. */
    fun closeLogin() = mutable.update { it.copy(loginOpen = false, codeRequested = false, code = "", devCode = "", error = "") }

    /** Назад к полю почты: код от прежнего адреса уже не подойдёт. */
    fun changeEmail() = mutable.update { it.copy(codeRequested = false, code = "", devCode = "", error = "") }
    fun language(value: PartnerLanguage) {
        savePartnerLanguage(value.name)
        mutable.update { it.copy(language = value) }
    }

    fun requestCode(value: String) = run {
        val email = value.trim()
        mutable.update { it.copy(email = email) }
        if (!email.contains('@')) {
            mutable.update { it.copy(error = tr(it.language, "Введите рабочую почту партнёра", "Серіктестің жұмыс поштасын енгізіңіз", "Enter the partner work email")) }
            return@run
        }
        launchRequest(needsAccount = false) {
            val devCode = api.requestPartnerCode(email).orEmpty()
            mutable.update { it.copy(codeRequested = true, devCode = devCode) }
        }
    }

    fun verify(email: String, code: String) = run {
        if (code.length != CODE_LENGTH) {
            mutable.update { it.copy(error = tr(it.language, "Введите код из письма", "Хаттағы кодты енгізіңіз", "Enter the email code")) }
            return@run
        }
        launchRequest(needsAccount = false) {
            val auth = api.verifyPartner(email.trim(), code)
            token = auth.token
            PartnerTokenStore.save(auth.token)
            val dashboard = api.partnerState()
            mutable.value = PartnerUiState(dashboard = dashboard, hasSavedSession = true, language = state.value.language)
        }
    }

    fun loginByVenueCode(value: String) {
        val code = value.trim().uppercase()
        if (code.isBlank()) return
        launchRequest(needsAccount = false) {
            val auth = api.loginPartnerByVenueCode(code)
            token = auth.token
            PartnerTokenStore.save(auth.token)
            val dashboard = api.partnerState()
            mutable.value = PartnerUiState(dashboard = dashboard, hasSavedSession = true, language = state.value.language)
        }
    }

    fun refresh() = launchRequest(demoAction = { it }) {
        val dashboard = api.partnerState()
        token?.let(PartnerTokenStore::save)
        mutable.update { it.copy(dashboard = dashboard, payouts = api.partnerPayouts(), hasSavedSession = true) }
    }

    fun publishListing(title: String, description: String, photoUrl: String, price: Int, oldPrice: Int, bags: Int, date: String, from: String, to: String, kind: ListingKind) = launchRequest(demoAction = { state ->
        val dashboard = requireNotNull(state.dashboard)
        require(price > 0 && oldPrice >= price && bags in 1..99) { "Проверьте цену и количество" }
        val sample = Listing(
            id = (dashboard.listings.maxOfOrNull { it.id } ?: 100) + 1,
            merchantId = dashboard.merchant.id, name = dashboard.merchant.name,
            category = dashboard.merchant.category, kind = kind, title = title,
            lat = 43.24, lng = 76.92, bagsLeft = bags, bagsTotal = bags,
            price = price, oldPrice = oldPrice, pickupTime = "$from – $to",
            address = dashboard.merchant.address, description = description,
            imageUrl = photoUrl.ifBlank { dashboard.merchant.imageUrl },
        )
        state.copy(dashboard = dashboard.copy(listings = dashboard.listings + sample), notice = demoNotice(state))
    }) {
        val published = api.createPartnerListing(publicationDraft.prepare(CreateListingRequest(description, price, oldPrice, bags, date, from, to, kind, title, photoUrl.trim())))
        publicationDraft.complete()
        mutable.update { it.copy(publicationRevision = it.publicationRevision + 1, dashboard = it.dashboard?.let { dashboard -> dashboard.copy(listings = dashboard.listings.filterNot { item -> item.id == published.id } + published) }, notice = tr(it.language, "Позиция опубликована", "Позиция жарияланды", "Item published")) }
    }

    fun withdrawListing(id: Int) = launchRequest(demoAction = { state ->
        state.copy(dashboard = state.dashboard?.let { it.copy(listings = it.listings.filterNot { listing -> listing.id == id }) }, notice = demoNotice(state))
    }) {
        api.withdrawPartnerListing(id)
        mutable.update { it.copy(dashboard = api.partnerState(), notice = tr(it.language, "Позиция снята", "Позиция алынып тасталды", "Item withdrawn")) }
    }

    fun updateListing(listing: Listing, title: String, description: String, photoUrl: String, price: Int, oldPrice: Int, bags: Int, from: String, to: String) = launchRequest(demoAction = { state ->
        require(price > 0 && oldPrice >= price && bags in 1..99) { "Проверьте цену и количество" }
        state.copy(dashboard = state.dashboard?.let { dashboard -> dashboard.copy(listings = dashboard.listings.map {
            if (it.id == listing.id) it.copy(title = title, description = description,
                imageUrl = photoUrl.ifBlank { dashboard.merchant.imageUrl }, price = price, oldPrice = oldPrice,
                bagsLeft = bags - (listing.bagsTotal - listing.bagsLeft), bagsTotal = bags, pickupTime = "$from – $to") else it
        }) }, notice = demoNotice(state))
    }) {
        api.updatePartnerListing(
            listing.id,
            UpdateListingRequest(
                description = description,
                price = price,
                oldPrice = oldPrice,
                bags = bags,
                from = from,
                to = to,
                title = title,
                photoUrl = photoUrl.trim(),
            ),
        )
        mutable.update { it.copy(dashboard = api.partnerState(), notice = tr(it.language, "Изменения сохранены", "Өзгерістер сақталды", "Changes saved")) }
    }

    fun pickup(code: String) = launchRequest(demoAction = { state ->
        val dashboard = requireNotNull(state.dashboard)
        require(dashboard.orders.any { it.pickupCode == code && it.status == OrderStatus.ACTIVE }) { "Активный демо-заказ не найден. Код: 482731 или 613205" }
        state.copy(dashboard = dashboard.copy(orders = dashboard.orders.map {
            if (it.pickupCode == code && it.status == OrderStatus.ACTIVE) it.copy(status = OrderStatus.PICKED_UP) else it
        }), pickupRevision = state.pickupRevision + 1, notice = demoNotice(state))
    }) {
        api.confirmPartnerPickup(code)
        mutable.update { it.copy(dashboard = api.partnerState(), pickupRevision = it.pickupRevision + 1, notice = tr(it.language, "Заказ выдан", "Тапсырыс берілді", "Order handed over")) }
    }

    fun noShow(id: String) = launchRequest(demoAction = { state ->
        state.copy(dashboard = state.dashboard?.let { dashboard -> dashboard.copy(orders = dashboard.orders.map {
            if (it.id == id && it.status == OrderStatus.ACTIVE) it.copy(status = OrderStatus.NO_SHOW) else it
        }) }, notice = demoNotice(state))
    }) {
        api.markPartnerNoShow(id)
        mutable.update { it.copy(dashboard = api.partnerState(), notice = tr(it.language, "Отмечено: гость не пришёл", "Белгіленді: қонақ келмеді", "Marked as no-show")) }
    }

    fun loadPayouts() = launchRequest(demoAction = { it }) { mutable.update { it.copy(payouts = api.partnerPayouts()) } }
    fun loadReviews() = launchRequest(demoAction = { it }) { mutable.update { it.copy(reviews = api.partnerReviews()) } }
    fun replyToReview(reviewId: String, text: String) = launchRequest(demoAction = { state ->
        require(text.isNotBlank()) { "Введите ответ" }
        state.copy(reviews = state.reviews?.let { reviews -> reviews.copy(reviews = reviews.reviews.map {
            if (it.id == reviewId) it.copy(merchantReply = text.trim()) else it
        }) }, notice = demoNotice(state))
    }) {
        api.replyToReview(reviewId, text)
        mutable.update { it.copy(reviews = api.partnerReviews(), notice = tr(it.language, "Ответ опубликован", "Жауап жарияланды", "Reply published")) }
    }
    fun loadContract() = launchRequest(demoAction = { it }) { mutable.update { it.copy(contract = api.partnerContract()) } }
    fun loadQr() = launchRequest(demoAction = { state ->
        state.copy(pickupQr = MerchantPickupQrResponse("DEMO", "sarqyt-demo://pickup/DEMO-ONLY", ""))
    }) { mutable.update { it.copy(pickupQr = api.partnerPickupQr()) } }
    fun dismissQr() = mutable.update { it.copy(pickupQr = null) }

    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    fun pickAndUploadPhoto(onUploaded: (String) -> Unit) {
        if (state.value.demo) {
            pickPhoto(onResult = { bytes, mime ->
                val url = "data:$mime;base64," + kotlin.io.encoding.Base64.encode(bytes)
                onUploaded(url)
                mutable.update { it.copy(notice = demoNotice(it)) }
            }, onError = { message -> mutable.update { it.copy(error = message) } })
            return
        }
        pickPhoto(onResult = { bytes, mime ->
            viewModelScope.launch {
                mutable.update { it.copy(photoUploading = true, error = "") }
                runCatching { api.uploadPartnerPhoto(bytes, mime) }
                    .onSuccess { url -> onUploaded(url); mutable.update { it.copy(notice = tr(it.language, "Фото загружено", "Фото жүктелді", "Photo uploaded")) } }
                    .onFailure { e -> mutable.update { it.copy(error = e.message ?: "Не удалось загрузить фото") } }
                mutable.update { it.copy(photoUploading = false) }
            }
        }, onError = { message -> mutable.update { it.copy(error = message) } })
    }

    fun downloadContract() = launchRequest(demoAction = { state ->
        shareFile("SARQYT PARTNER — DEMO DOCUMENT\nSample only. No legal effect, no real signature or bank transfer.\nVenue: Demo Cafe. Contract: DEMO-001.".encodeToByteArray(), "demo-contract.txt", "text/plain")
        state
    }) {
        val number = state.value.contract?.number ?: "sarqyt"
        shareFile(api.partnerContractDocument(), "contract-$number.pdf", "application/pdf")
    }

    fun downloadSignature() = launchRequest(demoAction = { state ->
        state.copy(notice = tr(state.language, "Демо: настоящая ЭЦП не создаётся", "Демо: нақты ЭЦҚ жасалмайды", "Demo: no real digital signature is created"))
    }) {
        val number = state.value.contract?.number ?: "sarqyt"
        shareFile(api.partnerContractSignature(), "signature-$number.p7s", "application/pkcs7-signature")
    }

    fun startMobileSign() = launchRequest(demoAction = { state ->
        state.copy(contract = state.contract?.copy(status = com.sarqyt.api.ContractStatus.SIGNED, signerName = "DEMO — sample only"),
            notice = tr(state.language, "Демо-подписание завершено. Юридической силы нет.", "Демо қол қою аяқталды. Заңды күші жоқ.", "Demo signing completed. No legal effect."))
    }) {
        val session = api.startPartnerMobileSign()
        mutable.update { it.copy(mobileSign = session) }
        openUrl(session.deeplink)
        pollMobileSign(session.token)
    }

    fun cancelMobileSign() = mutable.update { it.copy(mobileSign = null) }

    private suspend fun pollMobileSign(token: String) {
        while (state.value.mobileSign?.token == token) {
            delay(2_000)
            val answer = runCatching { api.partnerMobileSignStatus(token) }.getOrNull() ?: continue
            when (answer.status) {
                MobileSignStatus.WAITING -> Unit
                MobileSignStatus.SIGNED -> {
                    mutable.update { it.copy(contract = answer.contract ?: it.contract, mobileSign = null, notice = tr(it.language, "Договор подписан", "Шартқа қол қойылды", "Contract signed")) }
                    return
                }
                MobileSignStatus.REJECTED, MobileSignStatus.EXPIRED -> {
                    mutable.update { it.copy(mobileSign = null, error = answer.error.ifBlank { "Подписание не завершено. Попробуйте ещё раз" }) }
                    return
                }
            }
        }
    }

    fun saveProfile(name: String, address: String, imageUrl: String, iban: String, bic: String, bin: String, recipient: String) = launchRequest(demoAction = { state ->
        require(name.isNotBlank() && address.isNotBlank()) { "Укажите название и адрес" }
        state.copy(dashboard = state.dashboard?.let { it.copy(merchant = it.merchant.copy(name = name, address = address,
            imageUrl = imageUrl, payoutAccount = PayoutAccountDto(iban, bic, bin, recipient))) }, notice = demoNotice(state))
    }) {
        api.updatePartnerProfile(UpdateMerchantProfileRequest(name, address, imageUrl, PayoutAccountDto(iban, bic, bin, recipient)))
        mutable.update { it.copy(dashboard = api.partnerState(), payouts = api.partnerPayouts(), notice = tr(it.language, "Профиль сохранён", "Профиль сақталды", "Profile saved")) }
    }

    override fun onCleared() {
        api.close()
        super.onCleared()
    }

    private fun demoNotice(state: PartnerUiState) = tr(state.language,
        "Сохранено только в демо. Покупатели этого не увидят.",
        "Тек демода сақталды. Сатып алушыларға көрінбейді.",
        "Saved in demo only. Not visible to customers.")

    fun resetDemo() {
        if (state.value.demo) mutable.value = partnerDemoState().copy(language = state.value.language)
    }

    fun logout() {
        viewModelScope.launch {
            runCatching { api.partnerLogout() }
            token = null
            PartnerTokenStore.clear()
            publicationDraft.complete()
            mutable.value = PartnerUiState(language = state.value.language)
        }
    }

    /**
     * Удаление кабинета (App Store 5.1.1(v)). Сервер может отказать, пока
     * есть оплаченные заказы, — тогда кабинет остаётся и видна причина.
     */
    fun deleteAccount() = launchRequest {
        api.deletePartnerAccount()
        token = null
        PartnerTokenStore.clear()
        val language = state.value.language
        mutable.value = PartnerUiState(
            language = language,
            notice = tr(language, "Аккаунт заведения удалён", "Мекеме аккаунты жойылды", "Venue account deleted"),
        )
    }

    /** All account actions stop at this boundary in demo mode; only local state is changed.
     * Authentication is the explicit exception (`needsAccount = false`). */
    private fun launchRequest(
        demoAction: (PartnerUiState) -> PartnerUiState = { it },
        needsAccount: Boolean = true,
        block: suspend () -> Unit,
    ) {
        // Never execute the network block for a demo account.
        if (needsAccount && state.value.demo) {
            runCatching { demoAction(state.value).copy(error = "") }
                .onSuccess { mutable.value = it }
                .onFailure { error -> mutable.update { it.copy(error = error.message ?: "Demo error") } }
            return
        }
        if (state.value.loading) return
        if (needsAccount && token.isNullOrBlank()) {
            openLogin()
            return
        }
        mutable.update { it.copy(loading = true, error = "") }
        viewModelScope.launch {
            runCatching { block() }
                .onFailure { failure ->
                    if (needsAccount && failure is SarqytApiException && failure.code == ErrorCode.UNAUTHORIZED) {
                        // Expired sessions return to the introduction.
                        token = null
                        PartnerTokenStore.clear()
                        val language = state.value.language
                        mutable.value = PartnerUiState(
                            language = language,
                            error = tr(language, "Сессия истекла — войдите снова", "Сессия аяқталды — қайта кіріңіз", "Session expired — please sign in again"),
                        )
                        return@onFailure
                    }
                    mutable.update { it.copy(error = failure.message ?: "Не удалось связаться с сервером") }
                }
            mutable.update { it.copy(loading = false) }
        }
    }
}

@Composable
fun PartnerRoot(demoPage: Int = -1, vm: PartnerViewModel = viewModel { PartnerViewModel() }) {
    val state by vm.state.collectAsState()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // demoPage — режим съёмки картинок для магазинов: там полоса «демо»
    // не нужна, снимки должны показывать обычный кабинет.
    val visibleState = if (demoPage >= 0) remember { partnerDemoState().copy(demo = false) } else state
    // Заставка — та же, что у покупателя. Кабинет открывался служебным
    // «Возвращаем вас в кабинет», и запуск двух приложений одного сервиса
    // выглядел по-разному. На снимках для магазинов (demoPage) её нет:
    // там нужен сам кабинет.
    val splash = rememberSarqytSplash(
        restoring = visibleState.dashboard == null && visibleState.loading,
        enabled = demoPage < 0,
    )
    // Тема — общая с покупательским приложением: те же токены, те же
    // скругления, та же тёмная тема. Свой MaterialTheme кабинета жил
    // на собственной палитре, и два приложения выглядели как два сервиса.
    SarqytTheme {
        CompositionLocalProvider(
            LocalPartnerLanguage provides visibleState.language,
            // Общие экраны (вход, локап, фоны) читают язык покупательского
            // приложения. Без этой строки кабинет на казахском открывал бы
            // русский экран входа.
            LocalLang provides visibleState.language.shared(),
        ) {
            Surface(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures {
                            focusManager.clearFocus()
                            keyboard?.hide()
                        }
                    },
                color = canvas(),
            ) {
                if (!splash.finished) {
                    // Под непрозрачной заставкой дерево кабинета не строим:
                    // на холодном старте это лишняя работа, которой не видно.
                    SarqytSplash(splash)
                } else Box(Modifier.fillMaxSize()) {
                    when {
                        visibleState.dashboard != null -> PartnerDashboard(visibleState, vm, demoPage.coerceIn(0, 6))
                        visibleState.hasSavedSession -> PartnerSessionRestore(visibleState, vm)
                        else -> PartnerWelcome(visibleState, vm)
                    }
                    // Вход приходит поверх работающего кабинета и уходит,
                    // не выкидывая человека из приложения, — так же, как
                    // AuthScreen ложится поверх витрины у покупателя.
                    if (visibleState.loginOpen) PartnerLogin(visibleState, vm)
                }
            }
        }
    }
}

private fun PartnerLanguage.shared(): Lang = when (this) {
    PartnerLanguage.RU -> Lang.RU
    PartnerLanguage.KZ -> Lang.KZ
    PartnerLanguage.EN -> Lang.EN
}

@Composable
private fun PartnerWelcome(state: PartnerUiState, vm: PartnerViewModel) {
    Box(Modifier.fillMaxSize().sarqytBackground(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxHeight().safeDrawingPadding()
                .verticalScroll(rememberScrollState()).padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Spacer(Modifier.height(16.dp))
            PartnerLogo(Modifier.size(72.dp))
            Text(pt("Хорошая еда найдёт своих гостей", "Жақсы тағам өз қонағын табады", "Good food finds its guests"),
                fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = ink())
            Text(pt("Продавайте свежие остатки со скидкой через Sarqyt. Гости заберут заказ в вашем заведении.",
                "Жаңа дайындалған артық тағамды Sarqyt арқылы жеңілдікпен сатыңыз. Қонақтар тапсырысты мекемеңізден алып кетеді.",
                "Sell surplus fresh food at a discount with Sarqyt. Guests collect their orders at your venue."), color = inkSoft())
            SectionTitle(pt("1. Разместите товар", "1. Тағамды жариялаңыз", "1. Publish your food"),
                pt("Добавьте фото, цену, количество и время выдачи.", "Фото, баға, сан және алып кету уақытын қосыңыз.", "Add a photo, price, quantity and pickup window."))
            SectionTitle(pt("2. Получайте заказы", "2. Тапсырыстарды қабылдаңыз", "2. Receive orders"),
                pt("Оплаченные заказы появятся в кабинете. Остаток обновится автоматически.", "Төленген тапсырыстар кабинетте көрінеді. Қалдық автоматты түрде жаңарады.", "Paid orders appear in your dashboard. Available stock updates automatically."))
            SectionTitle(pt("3. Подтвердите выдачу", "3. Беруді растаңыз", "3. Confirm pickup"),
                pt("Проверьте код гостя и передайте заказ. Выплаты можно отслеживать в кабинете.", "Қонақтың кодын тексеріп, тапсырысты беріңіз. Төлемдерді кабинеттен бақылай аласыз.", "Check the guest’s code and hand over the order. Track payouts in your dashboard."))
            if (state.error.isNotBlank()) Text(state.error, color = MaterialTheme.colorScheme.error)
            Button(onClick = vm::openLogin, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                Text(pt("Войти в кабинет", "Кабинетке кіру", "Sign in"))
            }
            OutlinedButton(onClick = { openUrl(PARTNER_SITE) }, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                Text(pt("Подключить заведение", "Мекемені қосу", "Join as a partner"))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PartnerLanguage.entries.forEach { language ->
                    TextButton(onClick = { vm.language(language) }) { Text(language.name) }
                }
            }
        }
    }
}

@Composable
private fun PartnerSessionRestore(state: PartnerUiState, vm: PartnerViewModel) {
    Column(
        Modifier.fillMaxSize().sarqytBackground().padding(WindowInsets.safeDrawing.asPaddingValues()).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(color = card(), shape = RoundedCornerShape(24.dp), shadowElevation = 3.dp) {
            PartnerLogo(Modifier.size(82.dp).padding(14.dp))
        }
        Spacer(Modifier.height(22.dp))
        Text(
            pt("Возвращаем вас в кабинет", "Кабинетке қайта кіріп жатырмыз", "Restoring your dashboard"),
            color = ink(),
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (state.error.isBlank()) pt("Проверяем сохранённую сессию…", "Сақталған сессия тексерілуде…", "Checking your saved session…") else state.error,
            color = inkSoft(),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(22.dp))
        if (state.loading) {
            CircularProgressIndicator(color = accent())
        } else {
            Button(
                onClick = vm::refresh,
                modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp).height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SarqytGreen, contentColor = Color.White),
            ) { Text(pt("Повторить", "Қайталау", "Try again"), fontWeight = FontWeight.Bold) }
        }
        TextButton(onClick = vm::logout) {
            Text(pt("Войти в другой аккаунт", "Басқа аккаунтпен кіру", "Use another account"), color = inkSoft())
        }
    }
}

/**
 * Вход — тот же экран, что и у покупателя (`ui/screen/AuthScreen`),
 * с заголовками кабинета. Своя форма входа здесь была нарисована заново
 * и жила своей жизнью: другая типографика, другие поля, другая кнопка.
 */
@Composable
private fun PartnerLogin(state: PartnerUiState, vm: PartnerViewModel) {
    var emailLogin by remember { mutableStateOf(false) }
    var venueCode by remember { mutableStateOf("") }
    if (!emailLogin) {
        Column(
            Modifier.fillMaxSize().sarqytBackground().safeDrawingPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            TextButton(onClick = vm::closeLogin, enabled = !state.loading) { Text(pt("Назад", "Артқа", "Back")) }
            SectionTitle(pt("Вход в кабинет", "Кабинетке кіру", "Dashboard sign in"),
                pt("Введите уникальный код вашего заведения, который вы получили от Sarqyt.",
                    "Sarqyt берген мекемеңіздің бірегей кодын енгізіңіз.",
                    "Enter the unique venue code provided by Sarqyt."))
            PartnerField(venueCode, { venueCode = it.trim().uppercase().take(64) },
                pt("Код заведения", "Мекеме коды", "Venue code"))
            if (state.error.isNotBlank()) Text(state.error, color = danger())
            Button(onClick = { vm.loginByVenueCode(venueCode) }, enabled = !state.loading && venueCode.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(54.dp)) {
                Text(if (state.loading) pt("Входим…", "Кіру…", "Signing in…") else pt("Войти", "Кіру", "Sign in"))
            }
            TextButton(onClick = { vm.changeEmail(); emailLogin = true }, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
                Text(pt("Войти по рабочей почте", "Жұмыс поштасымен кіру", "Sign in with work email"))
            }
        }
        return
    }
    AuthScreen(
        isLoading = state.loading,
        codeSent = state.codeRequested,
        devCode = state.devCode.ifBlank { null },
        errorMessage = state.error.ifBlank { null },
        onRequestCode = vm::requestCode,
        onVerify = vm::verify,
        onChangePhone = vm::changeEmail,
        onDismiss = { vm.changeEmail(); emailLogin = false },
        title = pt("Вход в кабинет", "Кабинетке кіру", "Dashboard sign in"),
        subtitle = pt(
            "Код придёт на рабочую почту заведения — пароль не нужен.",
            "Код мекеменің жұмыс поштасына келеді — құпиясөз қажет емес.",
            "The code goes to your venue work email — no password needed.",
        ),
        tagline = pt("Кабинет партнёра", "Серіктес кабинеті", "Partner dashboard"),
        banner = { PartnerAuthBanner() },
        dismissLabel = pt("Назад", "Артқа", "Back"),
    )
}

/** Плашка в шапке входа: витринная «до −70%» — это про покупателя, не про заведение. */
@Composable
private fun PartnerAuthBanner() {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(24.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(SqIcons.Storefront, contentDescription = null, tint = SarqytGreenLight, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            pt("Заказы и выдача заведения", "Мекеменің тапсырыстары мен беруі", "Your venue orders and handover"),
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 15.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PartnerDashboard(state: PartnerUiState, vm: PartnerViewModel, initialTab: Int = 0) {
    val data = state.dashboard ?: return
    var tab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val tabs = listOf(pt("Сегодня", "Бүгін", "Today"), pt("Боксы", "Бокстар", "Boxes"), pt("Заказы", "Тапсырыстар", "Orders"), pt("Отзывы", "Пікірлер", "Reviews"), pt("Выплаты", "Төлемдер", "Payouts"), pt("Договор", "Шарт", "Contract"), pt("Профиль", "Профиль", "Profile"))
    val icons = listOf(SqIcons.Storefront, SqIcons.ShoppingBasket, SqIcons.Receipt, SqIcons.Star, SqIcons.Payments, SqIcons.Shield, SqIcons.Person)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // iPad portrait уже получает боковую навигацию: шесть подписей в
        // нижней панели на 834 pt были тесными и плохо читались.
        val desktop = maxWidth >= 720.dp
        if (desktop) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(238.dp).fillMaxHeight().sarqytBrandBackground().statusBarsPadding().padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = Color.White, shape = RoundedCornerShape(13.dp)) {
                            PartnerLogo(Modifier.size(42.dp).padding(5.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        // «PARTNER» подписан белым по зелёному фону шапки:
                        // фирменный зелёный accent() лежал на зелёном же
                        // полотне и читался только под углом к экрану.
                        Column {
                            Text("Sarqyt", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                            Text("PARTNER", color = Color.White.copy(alpha = .78f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(34.dp))
                    tabs.forEachIndexed { index, label ->
                        val selected = tab == index
                        Surface(
                            onClick = { tab = index },
                            color = if (selected) Color.White.copy(alpha = .13f) else Color.Transparent,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(icons[index], null, tint = if (selected) accent() else Color.White.copy(alpha = .6f), modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(label, color = Color.White, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Text(data.merchant.name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(data.merchant.address, color = Color.White.copy(alpha = .62f), fontSize = 12.sp, maxLines = 2)
                    Spacer(Modifier.height(10.dp))
                    LanguagePicker(state.language, vm::language, dark = true)
                    TextButton(onClick = vm::logout, contentPadding = PaddingValues(0.dp)) { Text(pt("Выйти", "Шығу", "Sign out"), color = Color.White.copy(alpha = .8f)) }
                }
                Column(Modifier.weight(1f).fillMaxHeight().sarqytBackground()) {
                    DashboardHeader(tabs[tab], state)
                    if (state.demo) DemoStrip(vm)
                    DashboardContent(tab, data, state, vm, Modifier.fillMaxSize())
                }
            }
        } else {
            Scaffold(
                // Орнамент рисуется под всем экраном (как на витрине),
                // поэтому Scaffold своей заливки не кладёт.
                containerColor = Color.Transparent,
                modifier = Modifier.sarqytBackground(),
                topBar = { MobileHeader(data, state, vm) },
                bottomBar = {
                    val mobileTabs = listOf(tabs[0], tabs[1], tabs[2], tabs[3], pt("Ещё", "Тағы", "More"))
                    val mobileIcons = listOf(icons[0], icons[1], icons[2], icons[3], SqIcons.Person)
                    NavigationBar(containerColor = card(), tonalElevation = 0.dp, modifier = Modifier.navigationBarsPadding()) {
                        mobileTabs.forEachIndexed { index, title ->
                            val selectedMobileTab = if (tab >= 4) 4 else tab
                            NavigationBarItem(
                                selected = selectedMobileTab == index,
                                onClick = { tab = if (index == 4) 7 else index },
                                icon = { Icon(mobileIcons[index], null, modifier = Modifier.size(22.dp)) },
                                label = { Text(title, fontSize = 10.sp, maxLines = 1, fontWeight = if (selectedMobileTab == index) FontWeight.Bold else FontWeight.Medium) },
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = accent(), selectedTextColor = accent(), unselectedIconColor = inkSoft(), unselectedTextColor = inkSoft(), indicatorColor = wash()),
                            )
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.padding(padding).fillMaxSize()) {
                    if (state.demo) DemoStrip(vm)
                    if (tab <= 6) DashboardContent(tab, data, state, vm, Modifier.fillMaxSize())
                    // Сообщения рисует DashboardContent, а «Ещё» живёт вне его:
                    // здесь терялись и «Аккаунт заведения удалён», и отказ удаления.
                    else Box(Modifier.fillMaxSize()) {
                        MoreScreen(data, state, vm, Modifier.fillMaxSize(), onOpen = { tab = it })
                        StatusToast(state)
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileHeader(data: MerchantStateResponse, state: PartnerUiState, vm: PartnerViewModel) {
    // Шапка повторяет витрину: приподнятая светлая подложка и тот же локап,
    // что в покупательском приложении и на сайте. Свой зелёный градиент
    // кабинета делал из одного продукта два разных.
    Surface(color = card(), shadowElevation = 0.dp) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                SarqytWordmark(fontSize = 22, subtitle = false)
                Spacer(Modifier.height(3.dp))
                Text(
                    data.merchant.name,
                    color = inkSoft(),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                onClick = { vm.language(PartnerLanguage.entries[(state.language.ordinal + 1) % PartnerLanguage.entries.size]) },
                color = wash(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    state.language.name,
                    Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                    color = accent(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/**
 * Честная подпись под демонстрационными данными.
 *
 * Кабинет до входа показывает примерное заведение — и человек должен
 * понимать, что цифры не его. Здесь же и вход: он нужен ровно тогда,
 * когда захочется что-то сделать по-настоящему.
 */
@Composable
private fun DemoStrip(vm: PartnerViewModel) {
    Row(
        Modifier.fillMaxWidth().background(wash()).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                pt("Демонстрационное заведение", "Көрсетілім мекемесі", "Demo venue"),
                color = ink(),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                pt("Можно пробовать: изменения только на этом устройстве. Реальных заказов и платежей нет.", "Өзгерістер тек осы құрылғыда. Нақты тапсырыстар мен төлемдер жоқ.", "Try it: changes stay on this device. No real orders or payments."),
                color = inkSoft(),
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
            )
        }
        Spacer(Modifier.width(12.dp))
        Button(
            onClick = vm::openLogin,
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SarqytGreen, contentColor = Color.White),
        ) { Text(pt("Войти", "Кіру", "Sign in"), fontWeight = FontWeight.Bold, fontSize = 14.sp) }
    }
}

@Composable
private fun MoreScreen(data: MerchantStateResponse, state: PartnerUiState, vm: PartnerViewModel, modifier: Modifier, onOpen: (Int) -> Unit) {
    LazyColumn(
        modifier.padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 30.dp),
    ) {
        item { SectionTitle(pt("Ещё", "Тағы", "More"), pt("Финансы, документы и настройки заведения", "Қаржы, құжаттар және мекеме баптаулары", "Finance, documents and venue settings")) }
        item {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = SarqytGreenDarker),
                shape = RoundedCornerShape(24.dp),
            ) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = Color.White, shape = RoundedCornerShape(16.dp)) { PartnerLogo(Modifier.size(54.dp).padding(7.dp)) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(data.merchant.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        Text(data.merchant.address, color = Color.White.copy(alpha = .68f), fontSize = 13.sp, maxLines = 2)
                    }
                }
            }
        }
        item { MoreRow(SqIcons.Payments, pt("Выплаты", "Төлемдер", "Payouts"), pt("Переводы и сверка", "Аударымдар мен салыстыру", "Transfers and reconciliation"), onClick = { onOpen(4) }) }
        item { MoreRow(SqIcons.Shield, pt("Договор", "Шарт", "Contract"), pt("Документы и подписание", "Құжаттар мен қол қою", "Documents and signing"), onClick = { onOpen(5) }) }
        item { MoreRow(SqIcons.Person, pt("Профиль заведения", "Мекеме профилі", "Venue profile"), pt("Фото, адрес и реквизиты", "Фото, мекенжай және деректемелер", "Photo, address and bank details"), onClick = { onOpen(6) }) }
        item {
            OutlinedButton(onClick = vm::refresh, enabled = !state.loading, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
                Text(pt("Обновить данные", "Деректерді жаңарту", "Refresh data"))
            }
        }
        if (state.demo) {
            item { AccountDeletionEntry(state, vm) }
            item { OutlinedButton(onClick = vm::resetDemo, modifier = Modifier.fillMaxWidth()) {
                Text(pt("Сбросить демо", "Демоны қалпына келтіру", "Reset demo"))
            } }
            // Заведения, которого ещё нет в Sarqyt, тут и заявка: до анкеты
            // на сайте из приложения иначе не дойти.
            item {
                MoreRow(
                    SqIcons.Storefront,
                    pt("Стать партнёром", "Серіктес болу", "Become a partner"),
                    pt("Оставьте заявку — ответим в течение дня", "Өтінім қалдырыңыз — күн ішінде жауап береміз", "Leave a request — we reply within a day"),
                    onClick = { openUrl(PARTNER_SITE) },
                )
            }
        } else {
            item {
                TextButton(onClick = vm::logout, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                    Icon(SqIcons.Logout, null, tint = danger(), modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(pt("Выйти из кабинета", "Кабинеттен шығу", "Sign out"), color = danger(), fontWeight = FontWeight.SemiBold)
                }
            }
            item { DeleteAccountButton(state, vm) }
        }
    }
}

/** Ошибка или сообщение внизу экрана — над вкладками кабинета и над «Ещё». */
@Composable
private fun BoxScope.StatusToast(state: PartnerUiState) {
    if (state.error.isNotBlank()) {
        Surface(Modifier.align(Alignment.BottomCenter).padding(18.dp), color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(14.dp), shadowElevation = 6.dp) { Text(state.error, Modifier.padding(horizontal = 18.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.onErrorContainer) }
    } else if (state.notice.isNotBlank()) {
        Surface(Modifier.align(Alignment.BottomCenter).padding(18.dp), color = SarqytGreenDarker, shape = RoundedCornerShape(14.dp), shadowElevation = 6.dp) { Text(state.notice, Modifier.padding(horizontal = 18.dp, vertical = 12.dp), color = Color.White) }
    }
}

@Composable
private fun MoreRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(onClick = onClick, color = card(), shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, line())) {
        Row(Modifier.fillMaxWidth().padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).background(wash()), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = accent(), modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = ink(), fontWeight = FontWeight.Bold)
                Text(subtitle, color = inkSoft(), fontSize = 12.sp)
            }
            Icon(SqIcons.ChevronRight, null, tint = inkSoft(), modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun LanguagePicker(language: PartnerLanguage, onChange: (PartnerLanguage) -> Unit, dark: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PartnerLanguage.entries.forEach { value ->
            val active = value == language
            Surface(onClick = { onChange(value) }, color = if (active) accent() else if (dark) Color.White.copy(alpha = .1f) else wash(), shape = RoundedCornerShape(9.dp)) {
                Text(value.name, Modifier.padding(horizontal = 9.dp, vertical = 5.dp), color = if (active || dark) Color.White else inkSoft(), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PartnerLogo(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(Res.drawable.sarqyt_logo_mark),
        contentDescription = "Sarqyt",
        modifier = modifier,
    )
}

@Composable
private fun DashboardHeader(title: String, state: PartnerUiState) {
    Row(Modifier.fillMaxWidth().background(card()).padding(horizontal = 32.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, color = ink(), fontWeight = FontWeight.Bold, fontSize = 23.sp); Text(pt("Кабинет партнёра", "Серіктес кабинеті", "Partner dashboard"), color = inkSoft(), fontSize = 12.sp) }
        if (state.loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = accent())
    }
    HorizontalDivider(color = line())
}

@Composable
private fun DashboardContent(tab: Int, data: MerchantStateResponse, state: PartnerUiState, vm: PartnerViewModel, modifier: Modifier) {
    // QR заведения показывается поверх любой вкладки: за ним приходят
    // и с «Сегодня», и из заказа, который прямо сейчас выдают.
    state.pickupQr?.let { qr -> PickupQrDialog(qr.url, vm::dismissQr) }
    BoxWithConstraints(modifier) {
        val contentWidth = if (maxWidth > 1000.dp) 920.dp else maxWidth
        val contentModifier = Modifier.width(contentWidth).align(Alignment.TopCenter)
        when (tab) {
            0 -> Today(data, contentModifier, vm, state.loading)
            1 -> Listings(data.listings, contentModifier, vm, state.loading)
            2 -> Orders(data, contentModifier, vm)
            3 -> ReviewsScreen(state, contentModifier, vm)
            4 -> PayoutsScreen(state, contentModifier, vm)
            5 -> ContractScreen(state, contentModifier, vm)
            else -> ProfileScreen(state, contentModifier, vm)
        }
        StatusToast(state)
    }
}

/** QR заведения: гость наводит камеру и закрывает заказ сам. */
@Composable
private fun PickupQrDialog(url: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pt("QR для гостей", "Қонақтарға арналған QR", "Guest QR"), color = ink(), fontWeight = FontWeight.Bold) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Белая подложка обязательна: на тёмной теме QR на
                // фоне карточки не считывается ни одной камерой.
                Box(
                    Modifier.size(260.dp).background(Color.White, RoundedCornerShape(20.dp)).padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    QrCodeImage(payload = url, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    if (url.startsWith("sarqyt-demo:")) pt("Демо-QR: не подтверждает настоящие заказы. Выдачу можно проверить кодом 482731 на вкладке «Сегодня».", "Демо-QR нақты тапсырысты растамайды. «Бүгін» бөлімінде 482731 кодын қолданыңыз.", "Demo QR: cannot confirm real orders. Try pickup code 482731 on Today.") else pt(
                        "Гость сканирует код камерой телефона и подтверждает получение заказа.",
                        "Қонақ кодты телефон камерасымен сканерлеп, тапсырысты алғанын растайды.",
                        "The guest scans the code and confirms collection.",
                    ),
                    color = inkSoft(),
                    textAlign = TextAlign.Center,
                )
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text(pt("Готово", "Дайын", "Done")) } },
    )
}

@Composable
private fun Today(data: MerchantStateResponse, modifier: Modifier, vm: PartnerViewModel, loading: Boolean) {
    val available = data.listings.sumOf { it.bagsLeft }
    val activeOrders = data.orders.count { it.status == OrderStatus.ACTIVE }
    var pickupCode by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val dismissKeyboard = {
        focusManager.clearFocus()
        keyboard?.hide()
    }
    val state by vm.state.collectAsState()
    LaunchedEffect(state.pickupRevision) { if (state.pickupRevision > 0) pickupCode = "" }
    LazyColumn(modifier.padding(horizontal = 28.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
        item { Text(pt("Сегодня", "Бүгін", "Today"), color = ink(), fontWeight = FontWeight.Bold, fontSize = 28.sp) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Metric(pt("Доступно", "Қолжетімді", "Available"), "$available", pt("боксов", "бокс", "boxes"), Modifier.weight(1f))
                Metric(pt("К выдаче", "Беруге", "For pickup"), "$activeOrders", pt("заказов", "тапсырыс", "orders"), Modifier.weight(1f))
            }
        }
        item { SectionTitle(pt("Выдача заказа", "Тапсырысты беру", "Order pickup"), pt("Введите код с экрана гостя", "Қонақ экранындағы кодты енгізіңіз", "Enter the code shown to the guest")) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = card()), shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, line())) {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(18.dp)) {
                    if (maxWidth < 340.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(pickupCode, { pickupCode = it.filter(Char::isDigit).take(CODE_LENGTH) }, label = { Text(pt("Код выдачи", "Беру коды", "Pickup code")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { dismissKeyboard() }), singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                            Button(onClick = { dismissKeyboard(); vm.pickup(pickupCode) }, enabled = pickupCode.length == CODE_LENGTH && !loading, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp)) { Text(pt("Выдать заказ", "Тапсырысты беру", "Hand over order")) }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(pickupCode, { pickupCode = it.filter(Char::isDigit).take(CODE_LENGTH) }, label = { Text(pt("Код выдачи", "Беру коды", "Pickup code")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { dismissKeyboard() }), singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp))
                            Button(onClick = { dismissKeyboard(); vm.pickup(pickupCode) }, enabled = pickupCode.length == CODE_LENGTH && !loading, modifier = Modifier.height(56.dp), shape = RoundedCornerShape(14.dp)) { Text(pt("Выдать", "Беру", "Hand over"), maxLines = 1) }
                        }
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = vm::loadQr, modifier = Modifier.fillMaxWidth()) { Text(pt("Показать QR для гостей", "Қонақ QR-ын көрсету", "Show guest QR")) }
        }
        item { SectionTitle(pt("Ждут выдачи", "Беруді күтуде", "Waiting for pickup"), pt("Сначала ближайшее окно", "Ең жақын уақыт алдымен", "Nearest pickup window first")) }
        val waiting = data.orders.filter { it.status == OrderStatus.ACTIVE }
        if (waiting.isEmpty()) item { EmptyCard(pt("Сейчас никто не ждёт выдачи", "Қазір беруді күтіп тұрғандар жоқ", "No orders are waiting for pickup")) }
        items(waiting, key = { it.id }) { order -> OrderCard(order, vm) }
        item { OutlinedButton(onClick = vm::refresh, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text(pt("Обновить данные", "Деректерді жаңарту", "Refresh data")) } }
    }
}

@Composable private fun Metric(title: String, value: String, suffix: String, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = card()), border = BorderStroke(1.dp, line()), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        // Минимальная высота выравнивает пару карточек в ряду: заголовок
        // в одну строку рядом с заголовком в две иначе даёт разные карточки.
        Column(Modifier.padding(18.dp).defaultMinSize(minHeight = 112.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(accent()))
                Spacer(Modifier.width(8.dp))
                Text(title, color = inkSoft(), fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))
            // Сумма не переносится: «148 500 ₸», разорванное на «14850»
            // и «0 ₸», читается как другое число. Раз ширину карточки
            // менять нельзя, уменьшаем кегль под длину значения.
            val valueSize = when {
                value.length <= 6 -> 32.sp
                value.length <= 9 -> 25.sp
                else -> 20.sp
            }
            Text(
                value,
                color = ink(),
                fontSize = valueSize,
                lineHeight = valueSize * 1.12f,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
            )
            Text(suffix, color = inkSoft(), fontSize = 12.sp)
        }
    }
}

/**
 * Дата в приложении — привычные 02.09.2026, а на сервере — ISO.
 *
 * Партнёр набирает дату руками, и «2026-09-02» он читает как чужой
 * формат: в Казахстане пишут день, месяц, год. Перевод держим в одном
 * месте, чтобы форма и запрос не разошлись.
 */
private fun String.isoDateToHuman(): String =
    split("-").let { if (it.size == 3) "${it[2]}.${it[1]}.${it[0]}" else this }

private fun String.humanDateToIso(): String =
    split(".").let { if (it.size == 3) "${it[2]}-${it[1]}-${it[0]}" else this }

private val HUMAN_DATE = Regex("""\d{2}\.\d{2}\.\d{4}""")

@Composable
private fun Listings(listings: List<Listing>, modifier: Modifier, vm: PartnerViewModel, loading: Boolean) {
    val state by vm.state.collectAsState()
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var photoUrl by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("850") }
    var oldPrice by remember { mutableStateOf("1700") }
    var bags by remember { mutableStateOf("4") }
    var from by remember { mutableStateOf("21:00") }
    var to by remember { mutableStateOf("22:30") }
    var date by remember { mutableStateOf(partnerToday().isoDateToHuman()) }
    var itemKind by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Listing?>(null) }
    var pendingWithdraw by remember { mutableStateOf<Listing?>(null) }
    LaunchedEffect(state.publicationRevision) {
        if (state.publicationRevision > 0) {
            title = ""
            description = ""
            photoUrl = ""
        }
    }
    editing?.let { listing ->
        EditListingDialog(listing, vm, state, onDismiss = { editing = null }) { editedTitle, editedDescription, editedPhoto, editedPrice, editedOldPrice, editedBags, editedFrom, editedTo ->
            vm.updateListing(listing, editedTitle, editedDescription, editedPhoto, editedPrice, editedOldPrice, editedBags, editedFrom, editedTo)
            editing = null
        }
    }
    pendingWithdraw?.let { listing ->
        AlertDialog(
            onDismissRequest = { pendingWithdraw = null },
            title = { Text(pt("Снять позицию?", "Позицияны алып тастау керек пе?", "Withdraw this item?"), color = ink(), fontWeight = FontWeight.Bold) },
            text = { Text(pt("Гости больше не увидят её в приложении. Уже оплаченные заказы останутся действующими.", "Қонақтар оны енді қолданбада көрмейді. Төленген тапсырыстар жарамды болып қалады.", "Guests will no longer see it. Paid orders remain valid.")) },
            confirmButton = {
                Button(onClick = { vm.withdrawListing(listing.id); pendingWithdraw = null }) { Text(pt("Снять", "Алып тастау", "Withdraw")) }
            },
            dismissButton = { TextButton(onClick = { pendingWithdraw = null }) { Text(pt("Отмена", "Болдырмау", "Cancel")) } },
        )
    }
    LazyColumn(modifier.padding(horizontal = 28.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
        item { SectionTitle(pt("Боксы", "Бокстар", "Boxes"), pt("Выставьте то, что иначе уйдёт в мусор к концу смены", "Ауысым соңында ысырап болатын тағамды жариялаңыз", "Publish food that would otherwise go to waste")) }
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = card()), border = BorderStroke(1.dp, line()), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(pt("Выставить позицию", "Позицияны жариялау", "Publish an item"), color = ink(), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    // Цвета чипа заданы явно: у Material по умолчанию выбранный
                    // чип сиреневый (secondaryContainer), и на зелёном экране
                    // он выглядел деталью из чужого приложения.
                    Row {
                        KindChip(!itemKind, pt("Сюрприз-бокс", "Сюрприз-бокс", "Surprise box")) { itemKind = false }
                        Spacer(Modifier.width(8.dp))
                        KindChip(itemKind, pt("Конкретная позиция", "Нақты позиция", "Specific item")) { itemKind = true }
                    }
                    if (itemKind) PartnerField(title, { title = it }, pt("Название позиции", "Позиция атауы", "Item name"))
                    PartnerField(description, { description = it }, pt("Состав (необязательно)", "Құрамы (міндетті емес)", "Contents (optional)"))
                    // Фото обязательно: карточка без него уходит на витрину
                    // с фотографией заведения, и гость видит вывеску вместо
                    // еды — по такой карточке не покупают.
                    PartnerField(photoUrl, { photoUrl = it }, pt("Ссылка на фото", "Фото сілтемесі", "Photo URL"), keyboard = KeyboardType.Uri)
                    OutlinedButton(onClick = { vm.pickAndUploadPhoto { photoUrl = it } }, enabled = !state.photoUploading, modifier = Modifier.fillMaxWidth()) {
                        Text(if (state.photoUploading) pt("Загружаем фото…", "Фото жүктелуде…", "Uploading photo…") else if (photoUrl.isBlank()) pt("Выбрать фото", "Фото таңдау", "Choose photo") else pt("Заменить фото", "Фотоны ауыстыру", "Replace photo"))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PartnerField(price, { price = it.filter(Char::isDigit) }, pt("Цена, ₸", "Бағасы, ₸", "Price, ₸"), Modifier.weight(1f), KeyboardType.Number)
                        PartnerField(oldPrice, { oldPrice = it.filter(Char::isDigit) }, pt("Обычная цена", "Қалыпты баға", "Regular price"), Modifier.weight(1f), KeyboardType.Number)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PartnerField(bags, { bags = it.filter(Char::isDigit) }, pt("Порций", "Порция", "Servings"), Modifier.weight(1f), KeyboardType.Number)
                        PartnerField(date, { input -> date = input.filter { it.isDigit() || it == '.' }.take(10) }, pt("Дата дд.мм.гггг", "Күні кк.аа.жжжж", "Date dd.mm.yyyy"), Modifier.weight(2f), KeyboardType.Number)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PartnerField(from, { from = it }, "С", Modifier.weight(1f))
                        PartnerField(to, { to = it }, "До", Modifier.weight(1f))
                    }
                    val amount = (price.toIntOrNull() ?: 0) * (bags.toIntOrNull() ?: 0)
                    val priceValue = price.toIntOrNull() ?: 0
                    val oldPriceValue = oldPrice.toIntOrNull() ?: 0
                    val bagsValue = bags.toIntOrNull() ?: 0
                    val dateOk = HUMAN_DATE.matches(date)
                    val timeOk = Regex("(?:[01]\\d|2[0-3]):[0-5]\\d").matches(from) && Regex("(?:[01]\\d|2[0-3]):[0-5]\\d").matches(to) && from < to
                    val photoOk = photoUrl.isNotBlank()
                    val formOk = priceValue > 0 && oldPriceValue >= priceValue && bagsValue > 0 && dateOk && timeOk && photoOk && (!itemKind || title.isNotBlank())
                    Text("Вам придёт ${price.ifBlank { "0" }} ₸ с позиции, $amount ₸ если разберут всё.", color = inkSoft(), fontSize = 13.sp)
                    if (!photoOk) Text(
                        pt("Добавьте фото — без него позицию опубликовать нельзя.", "Фото қосыңыз — онсыз позицияны жариялау мүмкін емес.", "Add a photo — an item cannot be published without one."),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                    )
                    if (!formOk && photoOk) Text(
                        pt("Проверьте цену, обычную цену, количество, дату и окно выдачи.", "Бағаны, қалыпты бағаны, санын, күні мен беру уақытын тексеріңіз.", "Check the price, regular price, count, date and pickup window."),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                    )
                    Button(
                        onClick = { vm.publishListing(title, description, photoUrl, priceValue, oldPriceValue, bagsValue, date.humanDateToIso(), from, to, if (itemKind) ListingKind.ITEM else ListingKind.SURPRISE_BOX) },
                        enabled = !loading && formOk,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(pt("Опубликовать", "Жариялау", "Publish")) }
                }
            }
        }
        item { SectionTitle(pt("Опубликованные", "Жарияланған", "Published"), if (state.demo) pt("Локальные примеры — покупателям не видны", "Жергілікті үлгілер — сатып алушыларға көрінбейді", "Local samples — not visible to customers") else pt("Гости видят их в приложении прямо сейчас", "Қонақтар оларды қазір қолданбада көреді", "Guests can see them in the app now")) }
        if (listings.isEmpty()) item { EmptyCard(pt("Сейчас нет опубликованных боксов", "Қазір жарияланған бокстар жоқ", "No published boxes")) }
        items(listings, key = { it.id }) { listing ->
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = card()), border = BorderStroke(1.dp, line()), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
                Column(Modifier.padding(18.dp)) {
                    Text(listing.title.ifBlank { listing.description.ifBlank { "Сюрприз-бокс" } }, color = ink(), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("${listing.price} ₸  •  ${listing.pickupTime}", color = inkSoft())
                    Spacer(Modifier.height(10.dp))
                    Text("Осталось ${listing.bagsLeft} из ${listing.bagsTotal}", color = if (listing.bagsLeft > 0) accent() else MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { editing = listing }) { Text(pt("Изменить", "Өзгерту", "Edit")) }
                        OutlinedButton(onClick = { pendingWithdraw = listing }) { Text(pt("Снять", "Алып тастау", "Withdraw")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun KindChip(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = card(),
            labelColor = inkSoft(),
            selectedContainerColor = wash(),
            selectedLabelColor = accent(),
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = line(),
            selectedBorderColor = accent(),
        ),
    )
}

@Composable
private fun EditListingDialog(
    listing: Listing,
    vm: PartnerViewModel,
    state: PartnerUiState,
    onDismiss: () -> Unit,
    onSave: (String, String, String, Int, Int, Int, String, String) -> Unit,
) {
    val window = listing.pickupTime.replace("–", "-").split("-").map(String::trim)
    var title by remember { mutableStateOf(listing.title) }
    var description by remember { mutableStateOf(listing.description) }
    var photoUrl by remember { mutableStateOf(listing.imageUrl) }
    var price by remember { mutableStateOf(listing.price.toString()) }
    var oldPrice by remember { mutableStateOf(listing.oldPrice.toString()) }
    var bags by remember { mutableStateOf(listing.bagsTotal.toString()) }
    var from by remember { mutableStateOf(window.getOrNull(0).orEmpty()) }
    var to by remember { mutableStateOf(window.getOrNull(1).orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pt("Изменить позицию", "Позицияны өзгерту", "Edit item"), color = ink(), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (listing.kind == ListingKind.ITEM) PartnerField(title, { title = it }, "Название")
                PartnerField(description, { description = it }, "Состав")
                PartnerField(photoUrl, { photoUrl = it }, pt("Ссылка на фото", "Фото сілтемесі", "Photo URL"), keyboard = KeyboardType.Uri)
                OutlinedButton(onClick = { vm.pickAndUploadPhoto { photoUrl = it } }, enabled = !state.photoUploading, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.photoUploading) "Загружаем фото…" else "Выбрать другое фото")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PartnerField(price, { price = it.filter(Char::isDigit) }, "Цена", Modifier.weight(1f), KeyboardType.Number)
                    PartnerField(oldPrice, { oldPrice = it.filter(Char::isDigit) }, "Обычная цена", Modifier.weight(1f), KeyboardType.Number)
                }
                PartnerField(bags, { bags = it.filter(Char::isDigit) }, pt("Всего порций (включая проданные)", "Барлық порция (сатылғанымен)", "Total servings (including sold)"), keyboard = KeyboardType.Number)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PartnerField(from, { from = it }, "С", Modifier.weight(1f))
                    PartnerField(to, { to = it }, "До", Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, description, photoUrl, price.toIntOrNull() ?: 0, oldPrice.toIntOrNull() ?: 0, bags.toIntOrNull() ?: 0, from, to) },
                enabled = !state.loading && (price.toIntOrNull() ?: 0) > 0 && (oldPrice.toIntOrNull() ?: 0) >= (price.toIntOrNull() ?: 0) && (bags.toIntOrNull() ?: 0) > 0 && from < to && photoUrl.isNotBlank(),
            ) { Text(pt("Сохранить", "Сақтау", "Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(pt("Отмена", "Болдырмау", "Cancel")) } },
    )
}

@Composable
private fun Orders(data: MerchantStateResponse, modifier: Modifier, vm: PartnerViewModel) {
    LazyColumn(modifier.padding(horizontal = 28.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 36.dp)) {
        item { Text(pt("Заказы", "Тапсырыстар", "Orders"), color = ink(), fontWeight = FontWeight.Bold, fontSize = 28.sp) }
        if (data.orders.isEmpty()) item { EmptyCard(pt("Новых заказов пока нет", "Жаңа тапсырыстар әлі жоқ", "No new orders yet")) }
        items(data.orders, key = { it.id }) { order -> OrderCard(order, vm) }
    }
}

@Composable
private fun OrderCard(order: MerchantOrderDto, vm: PartnerViewModel) {
    var confirmNoShow by remember(order.id) { mutableStateOf(false) }
    if (confirmNoShow) {
        AlertDialog(
            onDismissRequest = { confirmNoShow = false },
            title = { Text(pt("Гость не пришёл?", "Қонақ келмеді ме?", "Guest did not arrive?"), color = ink(), fontWeight = FontWeight.Bold) },
            text = { Text(pt("Заказ будет закрыт как неявка. Это действие нельзя отменить.", "Тапсырыс келмеді деп жабылады. Бұл әрекетті қайтару мүмкін емес.", "The order will be closed as a no-show. This cannot be undone.")) },
            confirmButton = { Button(onClick = { vm.noShow(order.id); confirmNoShow = false }) { Text(pt("Подтвердить", "Растау", "Confirm")) } },
            dismissButton = { TextButton(onClick = { confirmNoShow = false }) { Text(pt("Отмена", "Болдырмау", "Cancel")) } },
        )
    }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = card()), border = BorderStroke(1.dp, line())) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(order.customer.ifBlank { pt("Гость Sarqyt", "Sarqyt қонағы", "Sarqyt guest") }, color = ink(), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${order.pickupCode}  •  ${order.window}", color = inkSoft())
                    Text(partnerOrderStatus(order.status.name), color = accent(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Text("${order.pricePaid} ₸", color = ink(), fontWeight = FontWeight.Bold)
            }
            if (order.status == OrderStatus.ACTIVE) {
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Выдать заказ можно двумя путями, и оба должны быть
                    // под рукой там, где заказ и лежит: назвать код гостя
                    // или дать ему отсканировать QR заведения.
                    OutlinedButton(onClick = vm::loadQr, modifier = Modifier.weight(1f)) {
                        Icon(SqIcons.QrCode2, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(pt("Показать QR", "QR көрсету", "Show QR"), maxLines = 1)
                    }
                    TextButton(onClick = { confirmNoShow = true }) { Text(pt("Не забрали", "Алып кетпеді", "No-show"), maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun partnerOrderStatus(status: String): String = when (status) {
    "ACTIVE" -> pt("Готов к выдаче", "Беруге дайын", "Ready for pickup")
    "PICKED_UP" -> pt("Выдан", "Берілді", "Picked up")
    "NO_SHOW" -> pt("Не забрали", "Алып кетпеді", "No-show")
    "CANCELLED" -> pt("Отменён", "Бас тартылды", "Cancelled")
    else -> status
}

/**
 * Что о заведении говорят покупатели.
 *
 * Оценку заведение и так видит на витрине цифрой, но цифра не говорит,
 * за что она: «4.2» одинаково значит и «долго ждали», и «бокс оказался
 * пустым». Разбираться с этим можно только по тексту, поэтому кабинету
 * нужен не рейтинг, а сами отзывы.
 *
 * Отвечать здесь нельзя — переписки между заведением и покупателем у
 * нас нет, и делать вид, что она есть, значит обещать несуществующее.
 */
@Composable
private fun ReviewsScreen(state: PartnerUiState, modifier: Modifier, vm: PartnerViewModel) {
    LaunchedEffect(Unit) { if (state.reviews == null) vm.loadReviews() }
    val data = state.reviews
    LazyColumn(modifier.padding(horizontal = 28.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 36.dp)) {
        item {
            SectionTitle(
                pt("Отзывы", "Пікірлер", "Reviews"),
                pt("Оценку ставит тот, кто забрал бокс", "Бағаны бокс алған адам қояды", "Only guests who collected a box can rate you"),
            )
        }
        when {
            data == null -> item { EmptyCard(pt("Загружаем отзывы…", "Пікірлер жүктелуде…", "Loading reviews…")) }

            data.count == 0 -> item {
                EmptyCard(
                    pt(
                        "Отзывов пока нет. Они появятся, когда гости начнут забирать боксы.",
                        "Әзірге пікір жоқ. Қонақтар бокс ала бастағанда пайда болады.",
                        "No reviews yet. They appear once guests start collecting boxes.",
                    ),
                )
            }

            else -> {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Metric(
                            pt("Средняя оценка", "Орташа баға", "Average rating"),
                            data.rating.partnerOneDecimal(),
                            pt("из 5", "5-тен", "out of 5"),
                            Modifier.weight(1f),
                        )
                        Metric(
                            pt("Отзывов", "Пікірлер", "Reviews"),
                            data.count.toString(),
                            pt("за всё время", "барлық уақытта", "all time"),
                            Modifier.weight(1f),
                        )
                    }
                }
                items(data.reviews, key = { it.id }) { review -> PartnerReviewCard(review, vm::replyToReview) }
                item {
                    OutlinedButton(onClick = vm::loadReviews, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
                        Text(pt("Обновить отзывы", "Пікірлерді жаңарту", "Refresh reviews"))
                    }
                }
            }
        }
    }
}

@Composable
private fun PartnerReviewCard(review: Review, onReply: (String, String) -> Unit) {
    var reply by remember(review.id, review.merchantReply) { mutableStateOf(review.merchantReply) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val dismissKeyboard = {
        focusManager.clearFocus()
        keyboard?.hide()
    }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = card()), shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, line())) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(review.authorName, color = ink(), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                PartnerStars(review.rating)
            }
            if (review.text.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(review.text, color = inkSoft(), lineHeight = 21.sp)
            }
            if (review.imageUrl.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                AsyncImage(review.imageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(14.dp)))
            }
            OutlinedTextField(
                value = reply,
                onValueChange = { if (it.length <= 600) reply = it },
                label = { Text(pt("Ответ заведению", "Орын жауабы", "Venue reply")) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                minLines = 2,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { dismissKeyboard() }),
            )
            Button(
                onClick = {
                    dismissKeyboard()
                    onReply(review.id, reply)
                },
                enabled = reply.isNotBlank() && reply != review.merchantReply,
                modifier = Modifier.align(Alignment.End).padding(top = 6.dp),
            ) { Text(pt("Ответить", "Жауап беру", "Reply")) }
            // Что человек забирал: три звезды за круассан и три звезды
            // за бокс — разные сообщения заведению.
            if (review.listingTitle.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(review.listingTitle, color = inkSoft(), fontSize = 12.sp)
            }
        }
    }
}

@Composable private fun PartnerStars(rating: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        REVIEW_RATINGS.forEach { star ->
            Text(if (star <= rating) "★" else "☆", color = if (star <= rating) accent() else line(), fontSize = 15.sp)
        }
    }
}

/** Одна цифра после запятой: `String.format` в общем коде недоступен. */
private fun Float.partnerOneDecimal(): String {
    val scaled = (this * 10).toInt()
    return "${scaled / 10}.${scaled % 10}"
}

@Composable
private fun PayoutsScreen(state: PartnerUiState, modifier: Modifier, vm: PartnerViewModel) {
    LaunchedEffect(Unit) { if (state.payouts == null) vm.loadPayouts() }
    val p = state.payouts
    LazyColumn(modifier.padding(horizontal = 28.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 36.dp)) {
        item { SectionTitle(pt("Выплаты", "Төлемдер", "Payouts"), pt("Каждый вечер переводом на счёт заведения", "Күн сайын кешке мекеме шотына аударылады", "Transferred to the venue account every evening")) }
        if (p == null) item { EmptyCard(pt("Загружаем выплаты…", "Төлемдер жүктелуде…", "Loading payouts…")) } else {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Metric(pt("Ближайший перевод", "Келесі аударым", "Next transfer"), "${p.pending.formatTenge()} ₸", pt("к выплате", "төленеді", "due"), Modifier.weight(1f))
                    Metric(pt("Перечислено", "Аударылды", "Transferred"), "${p.paid.formatTenge()} ₸", pt("за всё время", "барлық уақытта", "all time"), Modifier.weight(1f))
                }
            }
            // Сервисный сбор покупатель платит сверх цены бокса, и «−21 400 ₸»
            // читалось как удержание из денег заведения. Заведению уходит
            // полная цена боксов, поэтому так и написано.
            item { PayoutBreakdown(p) }
            item { SectionTitle(pt("Переводы", "Аударымдар", "Transfers"), pt("Сверяйте с банковской выпиской", "Банк көшірмесімен салыстырыңыз", "Reconcile with your bank statement")) }
            if (p.payouts.isEmpty()) item { EmptyCard(pt("Переводов ещё не было", "Аударымдар әлі болған жоқ", "No transfers yet")) }
            items(p.payouts, key = { it.id }) { payout ->
                Card(colors = CardDefaults.cardColors(containerColor = card()), shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, line())) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(payout.paidAt, color = ink(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                pt("Заказов: ${payout.orders}", "Тапсырыс: ${payout.orders}", "Orders: ${payout.orders}"),
                                color = inkSoft(),
                                fontSize = 13.sp,
                            )
                            if (payout.destination.isNotBlank()) {
                                Text(payout.destination, color = inkSoft(), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text("${payout.amount.formatTenge()} ₸", color = ink(), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

/**
 * Из чего складывается перевод.
 *
 * Сервисный сбор Sarqyt покупатель платит сверх цены бокса, поэтому
 * он не вычитается из денег заведения: заведению уходит полная цена.
 * Прежняя строка «Цена за сервис: −21 400 ₸» читалась ровно наоборот.
 */
@Composable
private fun PayoutBreakdown(p: PayoutsResponse) {
    Card(colors = CardDefaults.cardColors(containerColor = card()), shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, line())) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PayoutLine(
                pt("Ваша выручка за боксы", "Бокстар бойынша түсім", "Your revenue for boxes"),
                "${p.net.formatTenge()} ₸",
                strong = true,
            )
            PayoutLine(pt("Закрытых боксов", "Жабылған бокстар", "Closed boxes"), p.closedOrders.toString())
            HorizontalDivider(color = line())
            PayoutLine(pt("Покупатели заплатили всего", "Сатып алушылар барлығы төледі", "Guests paid in total"), "${p.gross.formatTenge()} ₸")
            PayoutLine(
                pt("Из них сервисный сбор Sarqyt", "Оның ішінде Sarqyt қызмет ақысы", "Of which Sarqyt service fee"),
                "${p.commission.formatTenge()} ₸",
            )
            Text(
                pt(
                    "Сервисный сбор платит покупатель сверх цены бокса — из вашей выручки он не удерживается.",
                    "Қызмет ақысын сатып алушы бокс бағасының үстіне төлейді — сіздің түсіміңізден ұсталмайды.",
                    "The service fee is paid by the guest on top of the box price — it is not deducted from your revenue.",
                ),
                color = inkSoft(),
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
            )
        }
    }
}

@Composable
private fun PayoutLine(title: String, value: String, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            color = if (strong) ink() else inkSoft(),
            fontSize = if (strong) 15.sp else 14.sp,
            fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
            lineHeight = 19.sp,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            color = ink(),
            fontSize = if (strong) 17.sp else 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ContractScreen(state: PartnerUiState, modifier: Modifier, vm: PartnerViewModel) {
    LaunchedEffect(Unit) { vm.loadContract() }
    val contract = state.contract
    LazyColumn(modifier.padding(horizontal = 28.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 36.dp)) {
        item { SectionTitle(pt("Договор", "Шарт", "Contract"), pt("Юридическое основание работы с Sarqyt", "Sarqyt-пен жұмыс істеудің құқықтық негізі", "Legal basis for working with Sarqyt")) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = card()), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(22.dp)) {
                    if (contract == null) {
                        Text(pt("Договор ещё не сформирован", "Шарт әлі жасалмаған", "Contract has not been generated"), color = ink(), fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        Text(pt("Заполните банковские реквизиты в профиле. После этого договор появится автоматически.", "Профильде банк деректерін толтырыңыз. Содан кейін шарт автоматты түрде пайда болады.", "Complete the bank details in your profile; the contract will then appear automatically."), color = inkSoft())
                    } else {
                        Text("Договор ${contract.number}", color = ink(), fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        Text(if (state.demo && contract.status.name == "SIGNED") pt("Демо: подпись смоделирована", "Демо: қол қою үлгісі", "Demo: simulated signature") else if (contract.status.name == "SIGNED") pt("Подписан", "Қол қойылған", "Signed") else pt("Ожидает подписи", "Қол қоюды күтуде", "Waiting for signature"), color = accent(), fontWeight = FontWeight.Bold)
                        Text("Редакция ${contract.templateVersion}\nСоздан: ${contract.createdAt}", color = inkSoft())
                        if (contract.signerName.isNotBlank()) Text("Подписал: ${contract.signerName}", color = ink())
                        Spacer(Modifier.height(14.dp))
                        OutlinedButton(onClick = vm::downloadContract, modifier = Modifier.fillMaxWidth()) { Text(pt("Скачать договор", "Шартты жүктеу", "Download contract")) }
                        if (contract.status.name == "SIGNED") {
                            OutlinedButton(onClick = vm::downloadSignature, modifier = Modifier.fillMaxWidth()) { Text(pt("Скачать подпись (.p7s)", "Қолтаңбаны жүктеу (.p7s)", "Download signature (.p7s)")) }
                        } else {
                            Button(onClick = vm::startMobileSign, enabled = state.mobileSign == null, modifier = Modifier.fillMaxWidth()) {
                                Text(if (state.demo) pt("Проверить демо-подписание", "Демо қол қоюды тексеру", "Try demo signing") else if (state.mobileSign == null) pt("Подписать через eGov Mobile", "eGov Mobile арқылы қол қою", "Sign with eGov Mobile") else pt("Ожидаем подпись…", "Қолтаңба күтілуде…", "Waiting for signature…"))
                            }
                            state.mobileSign?.let { session ->
                                Text("eGov Mobile открыт. Подтвердите подписание — статус обновится автоматически. Ссылка действует до ${session.expiresAt}.", color = inkSoft())
                                TextButton(onClick = { openUrl(session.deeplink) }) { Text(pt("Открыть eGov Mobile ещё раз", "eGov Mobile-ды қайта ашу", "Open eGov Mobile again")) }
                                TextButton(onClick = vm::cancelMobileSign) { Text(pt("Отменить ожидание", "Күтуді тоқтату", "Stop waiting")) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileScreen(state: PartnerUiState, modifier: Modifier, vm: PartnerViewModel) {
    val merchant = state.dashboard?.merchant ?: return
    var name by remember(merchant.id) { mutableStateOf(merchant.name) }
    var address by remember(merchant.id) { mutableStateOf(merchant.address) }
    var image by remember(merchant.id) { mutableStateOf(merchant.imageUrl) }
    var iban by remember(merchant.id) { mutableStateOf(merchant.payoutAccount.iban) }
    var bic by remember(merchant.id) { mutableStateOf(merchant.payoutAccount.bic) }
    var bin by remember(merchant.id) { mutableStateOf(merchant.payoutAccount.bin) }
    var recipient by remember(merchant.id) { mutableStateOf(merchant.payoutAccount.name) }
    LazyColumn(modifier.padding(horizontal = 28.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 36.dp)) {
        item { SectionTitle(pt("Профиль", "Профиль", "Profile"), pt("Так заведение выглядит для покупателя и получает выплаты", "Мекеме сатып алушыға осылай көрінеді және төлем алады", "How guests see the venue and where payouts are sent")) }
        item { AccountDeletionEntry(state, vm) }
        item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = card()), shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, line())) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(pt("Заведение", "Мекеме", "Venue"), color = ink(), fontWeight = FontWeight.Bold, fontSize = 19.sp)
                    PartnerField(name, { name = it }, pt("Название", "Атауы", "Name"))
                    PartnerField(address, { address = it }, pt("Адрес", "Мекенжай", "Address"))
                    PartnerField(image, { image = it }, pt("Ссылка на фото", "Фото сілтемесі", "Photo URL"))
                    OutlinedButton(onClick = { vm.pickAndUploadPhoto { image = it } }, enabled = !state.photoUploading, modifier = Modifier.fillMaxWidth()) {
                        Text(if (state.photoUploading) pt("Загружаем фото…", "Фото жүктелуде…", "Uploading photo…") else pt("Выбрать фото заведения", "Мекеме фотосын таңдау", "Choose venue photo"))
                    }
                    HorizontalDivider(color = line())
                    Text(pt("Куда переводить деньги", "Ақшаны қайда аудару керек", "Payout destination"), color = ink(), fontWeight = FontWeight.Bold, fontSize = 19.sp)
                    PartnerField(iban, { iban = it.uppercase().replace(" ", "").take(20) }, "IBAN")
                    PartnerField(bic, { bic = it.uppercase().take(11) }, pt("БИК банка", "Банк БСК", "Bank BIC"))
                    PartnerField(bin, { bin = it.filter(Char::isDigit).take(12) }, pt("БИН или ИИН", "БСН немесе ЖСН", "BIN or IIN"), keyboard = KeyboardType.Number)
                    PartnerField(recipient, { recipient = it }, pt("Получатель", "Алушы", "Recipient"))
                    Button(onClick = { vm.saveProfile(name, address, image, iban, bic, bin, recipient) }, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text(pt("Сохранить", "Сақтау", "Save")) }
                }
            }
        }
        item { Text("Город: ${merchant.city}\nКатегория: ${merchant.category.name}\nЦена за сервис: $SERVICE_FEE_PERCENT% от цены бокса\nПочта входа: ${merchant.ownerEmail}", color = inkSoft(), lineHeight = 23.sp) }
    }
}

@Composable
private fun AccountDeletionAction(onClick: () -> Unit, enabled: Boolean) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, danger().copy(alpha = if (enabled) .65f else .25f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = danger()),
    ) {
        Icon(SqIcons.DeleteForever, null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(pt("Удалить аккаунт", "Аккаунтты жою", "Delete account"), fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AccountDeletionEntry(state: PartnerUiState, vm: PartnerViewModel) {
    if (state.demo) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AccountDeletionAction(onClick = vm::openLogin, enabled = !state.loading)
            Text(pt("Для удаления своего аккаунта войдите в кабинет. Демо не создаёт аккаунт.",
                "Аккаунтыңызды жою үшін кабинетке кіріңіз. Демо аккаунт жасамайды.",
                "Sign in to delete your account. Demo mode does not create an account."), color = inkSoft())
        }
    } else DeleteAccountButton(state, vm)
}

/**
 * Удаление аккаунта заведения с подтверждением — App Store 5.1.1(v).
 * Стоит и в «Ещё» (телефон), и в «Профиле» (планшет с боковой навигацией).
 */
@Composable
private fun DeleteAccountButton(state: PartnerUiState, vm: PartnerViewModel) {
    var confirm by remember { mutableStateOf(false) }
    AccountDeletionAction(onClick = { confirm = true }, enabled = !state.loading)
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = card(),
            title = { Text(pt("Удалить аккаунт заведения?", "Мекеме аккаунтын жоясыз ба?", "Delete venue account?"), color = ink(), fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    pt(
                        "Заведение исчезнет с витрины, боксы снимутся, а почта и телефон владельца, код входа и QR выдачи будут удалены. " +
                            "Войти в кабинет снова будет нельзя. Договор и история выплат хранятся столько, сколько требует закон; " +
                            "деньги по выданным заказам придут как обычно. Действие необратимо.",
                        "Мекеме витринадан жоғалады, бокстар алынады, ал иесінің поштасы мен телефоны, кіру коды және беру QR-коды өшіріледі. " +
                            "Кабинетке қайта кіру мүмкін болмайды. Шарт пен төлемдер тарихы заң талап ететін мерзімге сақталады; " +
                            "берілген тапсырыстар бойынша ақша әдеттегідей түседі. Әрекет қайтарылмайды.",
                        "The venue disappears from the storefront, its boxes are withdrawn, and the owner email, phone, sign-in code and pickup QR are deleted. " +
                            "You will not be able to sign in again. The contract and payout history are kept only as long as the law requires; " +
                            "money for handed-over orders arrives as usual. This cannot be undone.",
                    ),
                    color = inkSoft(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    vm.deleteAccount()
                }) {
                    Text(pt("Удалить", "Жою", "Delete"), color = danger(), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) {
                    Text(pt("Отмена", "Болдырмау", "Cancel"), color = inkSoft())
                }
            },
        )
    }
}

@Composable private fun SectionTitle(title: String, subtitle: String) { Column(Modifier.padding(vertical = 2.dp)) { Text(title, color = ink(), fontWeight = FontWeight.ExtraBold, fontSize = 27.sp, letterSpacing = (-.5).sp); Spacer(Modifier.height(4.dp)); Text(subtitle, color = inkSoft(), lineHeight = 20.sp) } }

@Composable
private fun PartnerField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier.fillMaxWidth(), keyboard: KeyboardType = KeyboardType.Text) {
    val focusManager = LocalFocusManager.current
    val softwareKeyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value,
        onValueChange,
        label = { Text(label) },
        modifier = modifier,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = {
            focusManager.clearFocus()
            softwareKeyboard?.hide()
        }),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = accent(), unfocusedBorderColor = line(), focusedLabelColor = ink()),
    )
}

@Composable private fun EmptyCard(text: String) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = card()), shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, line())) {
        Text(text, Modifier.fillMaxWidth().padding(32.dp), color = inkSoft(), textAlign = TextAlign.Center)
    }
}
