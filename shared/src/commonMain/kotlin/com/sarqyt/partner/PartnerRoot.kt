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
import com.sarqyt.data.rememberFormDraft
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sarqyt.api.MerchantStateResponse
import com.sarqyt.api.SERVICE_FEE_PERCENT
import com.sarqyt.api.MerchantDto
import com.sarqyt.api.SavedPosition
import com.sarqyt.api.PublicationHistoryResponse
import com.sarqyt.api.PublishPositionRequest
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
import com.sarqyt.model.AppUpdate
import com.sarqyt.model.StoreApp
import com.sarqyt.model.resolveAppUpdate
import com.sarqyt.platform.PartnerTokenStore
import com.sarqyt.platform.devicePlatform
import com.sarqyt.platform.nowEpochSeconds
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
import com.sarqyt.ui.screen.UpdateAvailableDialog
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
import com.sarqyt.data.SessionLogouts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
    val contractLoaded: Boolean = false,
    val pickupQr: MerchantPickupQrResponse? = null,
    val mobileSign: MobileSignStartResponse? = null,
    val photoUploading: Boolean = false,
    val pickupRevision: Int = 0,
    val publicationRevision: Int = 0,
    val positionRevision: Int = 0,
    val listingEditRevision: Int = 0,
    val publicationHistory: PublicationHistoryResponse? = null,
    val notice: String = "",
    val hasSavedSession: Boolean = false,
    /** Человек сам нажал «Войти» или упёрся в действие, которому нужен аккаунт. */
    val loginOpen: Boolean = false,
    /** Local samples used only by explicit previews and tests. */
    val demo: Boolean = false,
    val language: PartnerLanguage = runCatching { PartnerLanguage.valueOf(loadPartnerLanguage()) }.getOrDefault(PartnerLanguage.RU),
    /** Предложение обновиться; обязательное не закрывается. */
    val appUpdate: AppUpdate? = null,
    /**
     * Сессия открыта кодом из письма на почту владельца. Вход по коду
     * заведения (ALM-…) общий для сотрудников, и сервер не даёт по нему
     * менять реквизиты, профиль, смотреть выплаты и подписывать договор.
     */
    val ownerSession: Boolean = false,
    /** Сервер попросил подтвердить почту владельца заново (вход старше 15 минут). */
    val ownerConfirmNeeded: Boolean = false,
    val ownerCodeRequested: Boolean = false,
    /** На почту записано несколько филиалов — нужен код филиала. */
    val ownerNeedsBranchCode: Boolean = false,
    /** Растёт при каждом подтверждении почты: экраны перезагружают данные владельца. */
    val ownerRevision: Int = 0,
) {
    /** Показывать подтверждение почты владельца вместо действий владельца. */
    val needsOwnerConfirm: Boolean get() = !demo && dashboard != null && (!ownerSession || ownerConfirmNeeded)
}

/**
 * Есть ли в токене подтверждённая почта владельца. Подпись здесь не
 * проверяем — это решает сервер; клиенту нужно лишь понять, показывать
 * форму или сразу предложить подтвердить почту.
 */
/** Сервер просит код филиала: на почту записано несколько заведений или код не подошёл. */
private fun SarqytApiException.isBranchCodeError(): Boolean =
    message.contains("несколько филиалов") || message.contains("Код филиала")

@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
internal fun isOwnerToken(token: String?): Boolean {
    val payload = token?.split('.')?.getOrNull(1) ?: return false
    val padded = payload.replace('-', '+').replace('_', '/').let { it + "=".repeat((4 - it.length % 4) % 4) }
    val json = runCatching { kotlin.io.encoding.Base64.decode(padded).decodeToString() }.getOrNull() ?: return false
    return Regex("\"owner_email\"\\s*:\\s*\"[^\"]+\"").containsMatchIn(json)
}

private fun restoredPartnerToken(): String? {
    val saved = runCatching { PartnerTokenStore.load() }.getOrNull() ?: return null
    if (SessionLogouts.partner.isRejected(saved)) { PartnerTokenStore.clear(); return null }
    return saved
}

class PartnerViewModel(initialToken: String? = restoredPartnerToken(), preview: Boolean = false, apiOverride: SarqytApi? = null) : ViewModel() {
    private var token: String? = initialToken
    private val api = apiOverride ?: SarqytApi(
        baseUrl = AppConfig.apiBaseUrl,
        tokenProvider = { token },
    )
    private val mutable = MutableStateFlow(
        if (preview) partnerDemoState() else PartnerUiState(hasSavedSession = !token.isNullOrBlank(), ownerSession = isOwnerToken(token)),
    )
    val state: StateFlow<PartnerUiState> = mutable.asStateFlow()
    private val appActive = MutableStateFlow(false)
    fun setAppActive(active: Boolean) {
        val resumed = active && !appActive.value
        appActive.value = active
        if (resumed) viewModelScope.launch { retryLogouts() }
    }
    private val accountRequests = mutableSetOf<Job>()
    /** Код заведения, которым вошли: подставляется при подтверждении почты владельца нескольких филиалов. */
    private var venueCode: String? = null
    private val publicationDraft = com.sarqyt.api.ListingPublicationDraft()
    private val demoPublicationDates = mutableMapOf<Int, String>()

    private var lastServerInfo: com.sarqyt.api.ServerInfo? = null
    private var publishedIosRelease: com.sarqyt.model.PublishedIosRelease? = null
    private var dismissedUpdateVersion: String? = null
    private var updateCheckJob: Job? = null
    private var nextUpdateCheckAt = 0L

    init {
        if (!preview && apiOverride == null) viewModelScope.launch {
            retryLogouts()
            while (true) {
                appActive.first { it }
                retryLogouts()
                delay(30_000)
            }
        }
        if (!token.isNullOrBlank()) refresh()
        if (!preview) viewModelScope.launch {
            var synced: Triple<String, String, Boolean>? = null
            while (true) {
                appActive.first { it }
                val session = token
                val push = com.sarqyt.push.PushRegistration.token.value
                if (session != null && push != null && state.value.dashboard != null && !state.value.demo) {
                    val allowed = com.sarqyt.platform.notificationPermissionGranted()
                    val desired = Triple(session, push.value, allowed)
                    if (desired != synced) {
                        try {
                            if (allowed) api.registerPartnerPushToken(push.value, push.platform)
                            else api.unregisterPartnerPushToken(push.value)
                            synced = desired
                        } catch (e: CancellationException) { throw e } catch (_: Exception) { }
                    }
                } else synced = null
                delay(5_000)
            }
        }
    }

    /**
     * Проверка версии кабинета — та же политика, что у покупателя
     * ([resolveAppUpdate]), но со своими минимумами и своей карточкой в сторе.
     * Зовётся при каждом возвращении в приложение, не чаще раза в час.
     */
    fun checkForUpdate() {
        if (updateCheckJob?.isActive == true || nowEpochSeconds() < nextUpdateCheckAt) return
        updateCheckJob = viewModelScope.launch {
            var succeeded = false
            try {
                try {
                    lastServerInfo = api.info()
                    succeeded = true
                } catch (e: CancellationException) { throw e } catch (_: Exception) { }
                if (devicePlatform() == "ios") {
                    try {
                        publishedIosRelease = api.publishedIosRelease(StoreApp.PARTNER)
                    } catch (e: CancellationException) { throw e } catch (_: Exception) {
                        succeeded = false
                    }
                }
                applyAppUpdate()
            } finally {
                nextUpdateCheckAt = nowEpochSeconds() + if (succeeded) 3600L else 60L
            }
        }
    }

    private fun applyAppUpdate() {
        val update = resolveAppUpdate(
            current = AppConfig.appVersion,
            platform = devicePlatform(),
            info = lastServerInfo,
            publishedIos = publishedIosRelease,
            osVersion = AppConfig.osVersion,
            language = mutable.value.language.name.lowercase(),
            app = StoreApp.PARTNER,
        )
        mutable.update { it.copy(appUpdate = update?.takeIf { u -> u.required || u.version != dismissedUpdateVersion }) }
    }

    fun dismissUpdate() {
        val update = mutable.value.appUpdate ?: return
        if (update.required) return
        dismissedUpdateVersion = update.version
        mutable.update { it.copy(appUpdate = null) }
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

    /** Почта и код последней попытки входа — чтобы повторить её с кодом филиала. */
    private var pendingLogin: Pair<String, String>? = null

    fun verify(email: String, code: String) = verify(email, code, "")

    fun verify(email: String, code: String, branchCode: String) = run {
        if (code.length != CODE_LENGTH) {
            mutable.update { it.copy(error = tr(it.language, "Введите код из письма", "Хаттағы кодты енгізіңіз", "Enter the email code")) }
            return@run
        }
        pendingLogin = email to code
        launchRequest(needsAccount = false) {
            val auth = try {
                api.verifyPartner(email.trim(), code, branchCode.trim().uppercase().ifBlank { null })
            } catch (e: SarqytApiException) {
                // Филиал выбирается до того, как гасится код из письма,
                // так что тот же код подойдёт и со вторым заходом.
                if (e.isBranchCodeError()) mutable.update { it.copy(ownerNeedsBranchCode = true) }
                throw e
            }
            token = auth.token
            PartnerTokenStore.save(auth.token)
            val dashboard = api.partnerState()
            mutable.value = PartnerUiState(dashboard = dashboard, hasSavedSession = true, language = state.value.language, ownerSession = isOwnerToken(auth.token))
        }
    }

    fun verifyWithBranch(branchCode: String) {
        val (email, code) = pendingLogin ?: return
        mutable.update { it.copy(ownerNeedsBranchCode = false) }
        verify(email, code, branchCode)
    }

    fun dismissBranchCode() = mutable.update { it.copy(ownerNeedsBranchCode = false) }

    fun loginByVenueCode(value: String) {
        val code = value.trim().uppercase()
        if (code.isBlank()) return
        launchRequest(needsAccount = false) {
            val auth = api.loginPartnerByVenueCode(code)
            token = auth.token
            venueCode = code
            PartnerTokenStore.save(auth.token)
            val dashboard = api.partnerState()
            mutable.value = PartnerUiState(dashboard = dashboard, hasSavedSession = true, language = state.value.language, ownerSession = isOwnerToken(auth.token))
        }
    }

    /**
     * Подтверждение почты владельца без выхода из кабинета: тот же код
     * из письма, что и при входе, но открытый кабинет остаётся на месте.
     */
    fun requestOwnerCode(value: String) {
        val email = value.trim()
        if (!email.contains('@')) {
            mutable.update { it.copy(error = tr(it.language, "Введите почту владельца", "Иесінің поштасын енгізіңіз", "Enter the owner email")) }
            return
        }
        launchRequest {
            val devCode = try {
                api.requestPartnerCode(email).orEmpty()
            } catch (e: SarqytApiException) {
                // Старый сервер отвечал 401 «почта не привязана» — из открытого
                // кабинета из-за этого выкидывать нельзя.
                throw if (e.code == ErrorCode.UNAUTHORIZED) SarqytApiException(ErrorCode.VALIDATION, e.message) else e
            }
            mutable.update { it.copy(ownerCodeRequested = true, devCode = devCode, notice = tr(it.language,
                "Код отправлен на $email. Письмо приходит только на почту владельца, привязанную к заведению. Если его нет — проверьте «Спам».",
                "Код $email поштасына жіберілді. Хат болмаса, «Спам» қалтасын тексеріңіз.",
                "Code sent to $email. If it is not there, check Spam.")) }
        }
    }

    fun cancelOwnerCode() = mutable.update { it.copy(ownerCodeRequested = false, ownerNeedsBranchCode = false, devCode = "", error = "") }

    fun confirmOwner(email: String, code: String, branchCode: String) {
        val digits = code.filter(Char::isDigit)
        if (digits.length != CODE_LENGTH) {
            mutable.update { it.copy(error = tr(it.language, "Введите код из письма", "Хаттағы кодты енгізіңіз", "Enter the email code")) }
            return
        }
        launchRequest {
            val auth = try {
                api.verifyPartner(email.trim(), digits, branchCode.trim().uppercase().ifBlank { venueCode.orEmpty() }.ifBlank { null })
            } catch (e: SarqytApiException) {
                // 401 здесь значит «почта не привязана», а не «сессия истекла»:
                // открытый кабинет из-за этого закрывать нельзя.
                if (e.isBranchCodeError()) mutable.update { it.copy(ownerNeedsBranchCode = true) }
                throw if (e.code == ErrorCode.UNAUTHORIZED) SarqytApiException(ErrorCode.VALIDATION, e.message) else e
            }
            val current = state.value.dashboard?.merchant
            if (current != null && auth.merchant.id != current.id) {
                // Почта владеет другим заведением: сервер выдал бы кабинет
                // чужого филиала. Новую сессию сразу гасим и остаёмся здесь.
                SessionLogouts.partner.enqueue(auth.token, null)
                retryLogouts()
                throw SarqytApiException(ErrorCode.VALIDATION, tr(state.value.language,
                    "Эта почта — владельца другого заведения («${auth.merchant.name}»), а не «${current.name}». Проверьте почту или напишите в поддержку.",
                    "Бұл пошта басқа мекеменің («${auth.merchant.name}») иесіне тиесілі. Поштаны тексеріңіз немесе қолдау қызметіне жазыңыз.",
                    "This email owns another venue (“${auth.merchant.name}”), not “${current.name}”. Check the email or contact support."))
            }
            val previous = token
            token = auth.token
            PartnerTokenStore.save(auth.token)
            // Сессия по общему коду заведения больше не нужна: гасим именно её.
            // Push не трогаем — цикл регистрации перенесёт его на новую сессию.
            if (previous != null && previous != auth.token) {
                runCatching { SessionLogouts.partner.enqueue(previous, null) }
                viewModelScope.launch { retryLogouts() }
            }
            // Права уже есть, даже если кабинет сейчас не перезагрузится.
            val dashboard = runCatching { api.partnerState() }.getOrNull() ?: state.value.dashboard
            // Экраны выплат и договора грузят данные по смене ownerRevision.
            // Пока идёт этот запрос, launchRequest их загрузку отбросит,
            // поэтому ревизию поднимаем, только когда loading снимется.
            viewModelScope.launch {
                state.first { !it.loading }
                mutable.update { it.copy(ownerRevision = it.ownerRevision + 1) }
            }
            mutable.update { it.copy(
                dashboard = dashboard,
                // Сервер проверяет права сам; здесь только открываем разделы.
                // Токен владельца без привычного claim всё равно пускаем:
                // иначе после «подтверждено» разделы остались бы закрытыми.
                ownerSession = true,
                ownerConfirmNeeded = false,
                ownerCodeRequested = false,
                ownerNeedsBranchCode = false,
                devCode = "",
                payouts = null,
                contract = null,
                contractLoaded = false,
                notice = tr(it.language, "Почта владельца подтверждена — можно сохранять реквизиты", "Иесінің поштасы расталды", "Owner email confirmed"),
            ) }
        }
    }

    fun refresh() = launchRequest(demoAction = { it }) {
        val dashboard = api.partnerState()
        // Restoring the dashboard must not depend on the payouts endpoint.
        mutable.update { it.copy(dashboard = dashboard, payouts = null, hasSavedSession = true) }
    }

    fun publishListing(title: String, description: String, photoUrl: String, price: Int, oldPrice: Int, bags: Int, date: String, from: String, to: String, kind: ListingKind) = launchRequest(demoAction = { state ->
        val dashboard = requireNotNull(state.dashboard)
        require(price > 0 && oldPrice >= price && bags in 1..99) { "Проверьте цену и количество" }
        val sample = Listing(
            id = (dashboard.listings.maxOfOrNull { it.id } ?: 100) + 1,
            merchantId = dashboard.merchant.id, name = dashboard.merchant.name,
            category = dashboard.merchant.category, kind = kind, title = title,
            lat = 43.24, lng = 76.92, bagsLeft = bags, bagsTotal = bags,
            price = price, oldPrice = oldPrice, pickupTime = "${date.isoDateToHuman()}, $from – $to",
            address = dashboard.merchant.address, description = description,
            imageUrl = photoUrl.ifBlank { dashboard.merchant.imageUrl },
        )
        demoPublicationDates[sample.id] = date
        state.copy(dashboard = dashboard.copy(listings = dashboard.listings + sample), notice = demoNotice(state))
    }) {
        val published = api.createPartnerListing(publicationDraft.prepare(CreateListingRequest(description, price, oldPrice, bags, date, from, to, kind, title, photoUrl.trim())))
        publicationDraft.complete()
        mutable.update { it.copy(publicationRevision = it.publicationRevision + 1, dashboard = it.dashboard?.let { dashboard -> dashboard.copy(listings = dashboard.listings.filterNot { item -> item.id == published.id } + published) }, notice = tr(it.language, "Позиция опубликована", "Позиция жарияланды", "Item published")) }
    }

    fun savePosition(position: SavedPosition) = launchRequest(demoAction = { state ->
        state.copy(dashboard = state.dashboard?.let { it.copy(positions = it.positions.filterNot { p -> p.id == position.id } + position) }, positionRevision = state.positionRevision + 1)
    }) {
        val saved = api.savePartnerPosition(position)
        state.value.dashboard?.merchant?.id?.let { com.sarqyt.platform.FormDraftStorage.remove("partner.item.$it") }
        mutable.update { state -> state.copy(
            dashboard = state.dashboard?.let { it.copy(positions = it.positions.filterNot { p -> p.id == saved.id } + saved) },
            positionRevision = state.positionRevision + 1,
            notice = tr(state.language, "Позиция сохранена", "Позиция сақталды", "Item saved"),
        ) }
    }

    fun deletePosition(id: String) = launchRequest(demoAction = { state ->
        state.copy(dashboard = state.dashboard?.let { it.copy(positions = it.positions.filterNot { p -> p.id == id }) })
    }) {
        api.deletePartnerPosition(id)
        mutable.update { state -> state.copy(dashboard = state.dashboard?.let { it.copy(positions = it.positions.filterNot { p -> p.id == id }) }) }
    }

    fun publishPosition(position: SavedPosition, bags: Int, date: String) {
        if (state.value.demo) {
            publishListing(position.title, position.description, position.photoUrl, position.price, position.oldPrice, bags, date, position.from, position.to, position.kind)
            if (state.value.error.isBlank()) mutable.update { it.copy(publicationRevision = it.publicationRevision + 1, publicationHistory = null) }
            return
        }
        launchRequest {
            val draft = publicationDraft.prepare(CreateListingRequest(position.description, position.price, position.oldPrice,
                bags, date, position.from, position.to, position.kind, position.title, position.photoUrl,
                morningFrom = position.morningFrom, morningTo = position.morningTo))
            val published = api.publishPartnerPosition(position.id, PublishPositionRequest(bags, draft.date, draft.requestId))
            publicationDraft.complete()
            mutable.update { state -> state.copy(
                publicationRevision = state.publicationRevision + 1,
                publicationHistory = null,
                dashboard = state.dashboard?.let { it.copy(listings = it.listings.filterNot { l -> l.id == published.id } + published) },
                notice = tr(state.language, "Позиция опубликована", "Позиция жарияланды", "Item published"),
            ) }
        }
    }

    /**
     * Сохранить позицию в каталог и сразу выставить её — одним нажатием.
     * Раньше это были два шага (сохранить, потом «Выставить» в каталоге
     * с отдельным окном), и заведения не понимали, что позиция ещё не на
     * витрине.
     */
    fun saveAndPublishPosition(position: SavedPosition, bags: Int, date: String) {
        if (state.value.demo) {
            savePosition(position)
            publishPosition(position, bags, date)
            return
        }
        launchRequest {
            val saved = api.savePartnerPosition(position)
            state.value.dashboard?.merchant?.id?.let { com.sarqyt.platform.FormDraftStorage.remove("partner.item.$it") }
            mutable.update { state -> state.copy(
                dashboard = state.dashboard?.let { it.copy(positions = it.positions.filterNot { p -> p.id == saved.id } + saved) },
            ) }
            val draft = publicationDraft.prepare(CreateListingRequest(saved.description, saved.price, saved.oldPrice,
                bags, date, saved.from, saved.to, saved.kind, saved.title, saved.photoUrl,
                morningFrom = saved.morningFrom, morningTo = saved.morningTo))
            val published = api.publishPartnerPosition(saved.id, PublishPositionRequest(bags, draft.date, draft.requestId))
            publicationDraft.complete()
            mutable.update { state -> state.copy(
                positionRevision = state.positionRevision + 1,
                publicationRevision = state.publicationRevision + 1,
                publicationHistory = null,
                dashboard = state.dashboard?.let { it.copy(listings = it.listings.filterNot { l -> l.id == published.id } + published) },
                notice = tr(state.language, "Позиция выставлена", "Позиция жарияланды", "Item published"),
            ) }
        }
    }

    fun loadPublicationHistory(more: Boolean = false) = launchRequest(demoAction = { state ->
        state.copy(publicationHistory = PublicationHistoryResponse(state.dashboard?.listings.orEmpty().map {
            com.sarqyt.api.PublicationHistoryEntry(it, demoPublicationDates[it.id] ?: partnerToday(), true)
        }))
    }) {
        val previous = mutable.value.publicationHistory
        val page = api.partnerPublicationHistory(if (more) previous?.nextBefore else null)
        mutable.update { it.copy(publicationHistory = if (more && previous != null) page.copy(entries = (previous.entries + page.entries).distinctBy { e -> e.listing.id }) else page) }
    }

    fun withdrawListing(id: Int) = launchRequest(demoAction = { state ->
        state.copy(dashboard = state.dashboard?.let { it.copy(listings = it.listings.filterNot { listing -> listing.id == id }) }, notice = demoNotice(state))
    }) {
        api.withdrawPartnerListing(id)
        mutable.update { state -> state.copy(
            dashboard = state.dashboard?.let { it.copy(listings = it.listings.filterNot { listing -> listing.id == id }) },
            publicationHistory = null,
            notice = tr(state.language, "Позиция снята", "Позиция алынып тасталды", "Item withdrawn"),
        ) }
    }

    fun updateListing(listing: Listing, title: String, description: String, photoUrl: String, price: Int, oldPrice: Int, bags: Int, from: String, to: String) = launchRequest(demoAction = { state ->
        require(price > 0 && oldPrice >= price && bags in 1..99) { "Проверьте цену и количество" }
        state.copy(dashboard = state.dashboard?.let { dashboard -> dashboard.copy(listings = dashboard.listings.map {
            if (it.id == listing.id) it.copy(title = title, description = description,
                imageUrl = photoUrl.ifBlank { dashboard.merchant.imageUrl }, price = price, oldPrice = oldPrice,
                bagsLeft = bags - (listing.bagsTotal - listing.bagsLeft), bagsTotal = bags,
                pickupTime = demoPublicationDates[listing.id]?.let { date -> "${date.isoDateToHuman()}, $from – $to" } ?: "$from – $to") else it
        }) }, listingEditRevision = state.listingEditRevision + 1, publicationHistory = null, notice = demoNotice(state))
    }) {
        val updated = api.updatePartnerListing(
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
        mutable.update { state -> state.copy(
            dashboard = state.dashboard?.let { it.copy(listings = it.listings.map { listing -> if (listing.id == updated.id) updated else listing }) },
            listingEditRevision = state.listingEditRevision + 1,
            publicationHistory = null,
            notice = tr(state.language, "Изменения сохранены", "Өзгерістер сақталды", "Changes saved"),
        ) }
    }

    fun pickup(code: String) = launchRequest(demoAction = { state ->
        val dashboard = requireNotNull(state.dashboard)
        require(dashboard.orders.any { it.pickupCode == code && it.status == OrderStatus.ACTIVE }) { "Активный демо-заказ не найден. Код: 482731 или 613205" }
        state.copy(dashboard = dashboard.copy(orders = dashboard.orders.map {
            if (it.pickupCode == code && it.status == OrderStatus.ACTIVE) it.copy(status = OrderStatus.PICKED_UP) else it
        }), pickupRevision = state.pickupRevision + 1, notice = demoNotice(state))
    }) {
        val order = api.confirmPartnerPickup(code)
        mutable.update { state -> state.copy(
            dashboard = state.dashboard?.let { it.copy(orders = it.orders.filterNot { old -> old.id == order.id } + order) },
            payouts = null,
            pickupRevision = state.pickupRevision + 1,
            notice = tr(state.language, "Заказ выдан", "Тапсырыс берілді", "Order handed over"),
        ) }
    }

    fun noShow(id: String) = launchRequest(demoAction = { state ->
        state.copy(dashboard = state.dashboard?.let { dashboard -> dashboard.copy(orders = dashboard.orders.map {
            if (it.id == id && it.status == OrderStatus.ACTIVE) it.copy(status = OrderStatus.NO_SHOW) else it
        }) }, notice = demoNotice(state))
    }) {
        val order = api.markPartnerNoShow(id)
        mutable.update { state -> state.copy(
            dashboard = state.dashboard?.let { it.copy(orders = it.orders.filterNot { old -> old.id == order.id } + order) },
            payouts = null,
            notice = tr(state.language, "Отмечено: гость не пришёл", "Белгіленді: қонақ келмеді", "Marked as no-show"),
        ) }
    }

    fun loadPayouts() = launchRequest(demoAction = { it }) {
        val payouts = api.partnerPayouts()
        mutable.update { it.copy(payouts = payouts) }
    }
    fun loadReviews() = launchRequest(demoAction = { it }) {
        val reviews = api.partnerReviews()
        mutable.update { it.copy(reviews = reviews) }
    }
    fun replyToReview(reviewId: String, text: String) = launchRequest(demoAction = { state ->
        require(text.isNotBlank()) { "Введите ответ" }
        state.copy(reviews = state.reviews?.let { reviews -> reviews.copy(reviews = reviews.reviews.map {
            if (it.id == reviewId) it.copy(merchantReply = text.trim()) else it
        }) }, notice = demoNotice(state))
    }) {
        val updated = api.replyToReview(reviewId, text)
        mutable.update { state -> state.copy(
            reviews = state.reviews?.let { it.copy(reviews = it.reviews.map { review -> if (review.id == updated.id) updated else review }) },
            notice = tr(state.language, "Ответ опубликован", "Жауап жарияланды", "Reply published"),
        ) }
    }
    fun loadContract() = launchRequest(demoAction = { it.copy(contractLoaded = true) }) {
        mutable.update { it.copy(contractLoaded = false) }
        val contract = api.partnerContract()
        mutable.update { it.copy(contract = contract, contractLoaded = true) }
    }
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
                try {
                    val url = api.uploadPartnerPhoto(bytes, mime)
                    onUploaded(url)
                    mutable.update { it.copy(notice = tr(it.language, "Фото загружено", "Фото жүктелді", "Photo uploaded")) }
                } catch (e: Exception) {
                    mutable.update { it.copy(error = e.partnerMessage(it.language)) }
                } finally {
                    mutable.update { it.copy(photoUploading = false) }
                }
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

    fun startMobileSign() = startMobileSign(useBusiness = false)

    fun startBusinessSign() = startMobileSign(useBusiness = true)

    private fun startMobileSign(useBusiness: Boolean) = launchRequest(demoAction = { state ->
        state.copy(contract = state.contract?.copy(status = com.sarqyt.api.ContractStatus.SIGNED, signerName = "DEMO — sample only"),
            notice = tr(state.language, "Демо-подписание завершено. Юридической силы нет.", "Демо қол қою аяқталды. Заңды күші жоқ.", "Demo signing completed. No legal effect."))
    }) {
        val session = api.startPartnerMobileSign()
        mutable.update { it.copy(mobileSign = session) }
        openUrl(if (useBusiness) session.businessDeeplink.ifBlank { session.deeplink } else session.deeplink)
        pollMobileSign(session.token)
    }

    fun cancelMobileSign() = mutable.update { it.copy(mobileSign = null) }

    private suspend fun pollMobileSign(token: String) {
        while (state.value.mobileSign?.token == token) {
            delay(2_000)
            val answer = try {
                api.partnerMobileSignStatus(token)
            } catch (e: CancellationException) { throw e
            } catch (e: SarqytApiException) {
                // Отказ сервера (нет прав, сессия) повтором не лечится:
                // без этого опрос шёл бесконечно и держал кабинет в загрузке.
                mutable.update { it.copy(mobileSign = null) }
                throw e
            } catch (_: Exception) { continue }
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
        val merchant = api.updatePartnerProfile(UpdateMerchantProfileRequest(name, address, imageUrl, PayoutAccountDto(iban, bic, bin, recipient)))
        mutable.update { state -> state.copy(
            dashboard = state.dashboard?.copy(merchant = merchant),
            payouts = null,
            contract = null,
            contractLoaded = false,
            notice = tr(state.language, "Профиль сохранён", "Профиль сақталды", "Profile saved"),
        ) }
    }

    override fun onCleared() {
        api.close()
        super.onCleared()
    }

    private fun demoNotice(state: PartnerUiState) = tr(state.language,
        "Сохранено только в демо. Покупатели этого не увидят.",
        "Тек демода сақталды. Сатып алушыларға көрінбейді.",
        "Saved in demo only. Not visible to customers.")

    fun dismissStatus() = mutable.update { it.copy(error = "", notice = "") }

    fun resetDemo() {
        if (state.value.demo) {
            demoPublicationDates.clear()
            mutable.value = partnerDemoState().copy(language = state.value.language)
        }
    }

    fun enableNotifications() {
        if (state.value.demo) return
        viewModelScope.launch {
            val granted = com.sarqyt.platform.ensureNotificationPermission()
            mutable.value = state.value.copy(notice = if (granted)
                tr(state.value.language, "Уведомления включены", "Хабарламалар қосылды", "Notifications enabled")
                else tr(state.value.language, "Разрешите уведомления в настройках телефона", "Телефон баптауларында хабарламаларға рұқсат беріңіз", "Allow notifications in phone settings"))
            if (!granted) com.sarqyt.platform.openNotificationSettings()
        }
    }

    private suspend fun retryLogouts() {
        try { SessionLogouts.partner.retry { api.logoutSession(it.token, partner = true, pushToken = it.pushToken) } }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* The protected outbox survives restart. */ }
    }

    fun logout() {
        val current = token
        viewModelScope.launch {
            try {
                if (current != null) SessionLogouts.partner.enqueue(current, com.sarqyt.push.PushRegistration.token.value?.value)
                if (token != current) return@launch
                accountRequests.toList().forEach { it.cancel() }
                token = null
                PartnerTokenStore.clear()
                com.sarqyt.platform.FormDraftStorage.clear("partner.")
                com.sarqyt.platform.FormDraftStorage.remove("auth.email")
                publicationDraft.complete()
                mutable.value = PartnerUiState(language = state.value.language)
                retryLogouts()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                mutable.update { it.copy(error = tr(it.language,
                    "Не удалось завершить выход. Повторите попытку.",
                    "Шығу аяқталмады. Қайталап көріңіз.", "Could not finish signing out. Please try again.")) }
            }
        }
    }

    /**
     * Удаление кабинета (App Store 5.1.1(v)). Сервер может отказать, пока
     * есть оплаченные заказы, — тогда кабинет остаётся и видна причина.
     */
    fun deleteAccount() = launchRequest {
        api.deletePartnerAccount()
        com.sarqyt.platform.FormDraftStorage.clear("partner.")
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
        mutable.update { it.copy(loading = true, error = "", notice = "") }
        val job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                block()
            } catch (failure: CancellationException) { throw failure
            } catch (failure: Exception) {
                if (needsAccount && failure is SarqytApiException && failure.code == ErrorCode.UNAUTHORIZED) {
                    // Expired sessions return to the introduction.
                    token = null
                    PartnerTokenStore.clear()
                    val language = state.value.language
                    mutable.value = PartnerUiState(
                        language = language,
                        error = tr(language, "Сессия истекла — войдите снова", "Сессия аяқталды — қайта кіріңіз", "Session expired — please sign in again"),
                    )
                    return@launch
                }
                if (needsAccount && failure is SarqytApiException && failure.code == ErrorCode.FORBIDDEN && failure.message.contains("почте владельца")) {
                    // Не «выйдите и войдите»: подтверждение почты есть прямо на экране.
                    mutable.update { it.copy(ownerConfirmNeeded = true, error = tr(it.language,
                        "Это действие доступно владельцу. Подтвердите почту владельца кодом из письма — выходить из кабинета не нужно.",
                        "Бұл әрекет иесіне ғана қолжетімді. Иесінің поштасын хаттағы кодпен растаңыз — кабинеттен шығудың қажеті жоқ.",
                        "Only the owner can do this. Confirm the owner email with the emailed code — no need to sign out.")) }
                    return@launch
                }
                mutable.update { it.copy(error = failure.partnerMessage(it.language)) }
            } finally {
                mutable.update { it.copy(loading = false) }
            }
        }
        accountRequests += job
        job.invokeOnCompletion { accountRequests.remove(job) }
        job.start()
    }
}

@Composable
fun PartnerRoot(demoPage: Int = -1, vm: PartnerViewModel = viewModel { PartnerViewModel() }) {
    val state by vm.state.collectAsState()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // demoPage — режим съёмки картинок для магазинов: там полоса «демо»
    // не нужна, снимки должны показывать обычный кабинет.
    val visibleState = if (demoPage >= 0) remember { partnerDemoState().copy(demo = false, ownerSession = true) } else state
    // Заставка — та же, что у покупателя. Кабинет открывался служебным
    // «Возвращаем вас в кабинет», и запуск двух приложений одного сервиса
    // выглядел по-разному. На снимках для магазинов (demoPage) её нет:
    // там нужен сам кабинет.
    val splash = rememberSarqytSplash(
        restoring = visibleState.dashboard == null && visibleState.loading,
        enabled = demoPage < 0,
    )
    // Версию сверяем при каждом возвращении в кабинет: кассир держит его
    // открытым часами, и проверка только на холодном старте опоздала бы.
    if (demoPage < 0) LifecycleResumeEffect(vm) {
        vm.setAppActive(true)
        vm.checkForUpdate()
        onPauseOrDispose { vm.setAppActive(false) }
    }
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
                    visibleState.appUpdate?.let { update ->
                        UpdateAvailableDialog(
                            update = update,
                            onUpdate = { openUrl(update.storeUrl) },
                            onLater = vm::dismissUpdate,
                            partner = true,
                        )
                    }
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
    if (state.ownerNeedsBranchCode) {
        var branch by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = vm::dismissBranchCode,
            containerColor = card(),
            title = { Text(pt("Код филиала", "Филиал коды", "Branch code"), color = ink(), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(pt("На эту почту записано несколько филиалов. Введите код филиала (ALM-…), в кабинет которого хотите войти. Код из письма вводить заново не нужно.",
                        "Бұл поштаға бірнеше филиал тіркелген. Кіргіңіз келетін филиал кодын (ALM-…) енгізіңіз.",
                        "Several branches use this email. Enter the branch code (ALM-…) you want to open. The email code stays valid."), color = inkSoft())
                    // «Код филиала не подходит» иначе остался бы под диалогом.
                    if (state.error.isNotBlank()) Text(state.error, color = danger(), fontSize = 13.sp)
                    PartnerField(branch, { branch = it.trim().uppercase().take(64) }, pt("Код филиала", "Филиал коды", "Branch code"))
                }
            },
            confirmButton = { TextButton(onClick = { vm.verifyWithBranch(branch) }, enabled = branch.isNotBlank()) { Text(pt("Войти", "Кіру", "Sign in"), fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = vm::dismissBranchCode) { Text(pt("Отмена", "Болдырмау", "Cancel"), color = inkSoft()) } },
        )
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
    val tabs = listOf(pt("Сегодня", "Бүгін", "Today"), pt("Позиции", "Позициялар", "Items"), pt("Заказы", "Тапсырыстар", "Orders"), pt("Отзывы", "Пікірлер", "Reviews"), pt("Выплаты", "Төлемдер", "Payouts"), pt("Договор", "Шарт", "Contract"), pt("Профиль", "Профиль", "Profile"))
    val icons = listOf(SqIcons.Storefront, SqIcons.ShoppingBasket, SqIcons.Receipt, SqIcons.Star, SqIcons.Payments, SqIcons.Shield, SqIcons.Person)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // iPad portrait уже получает боковую навигацию: шесть подписей в
        // нижней панели на 834 pt были тесными и плохо читались.
        val desktop = maxWidth >= 720.dp
        // «Ещё» (7) есть только в узком макете: при повороте iPad или
        // Split View индекс оставался 7 и боковой макет падал на tabs[7].
        if (desktop && tab > tabs.lastIndex) tab = 0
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
                        StatusToast(state, vm::dismissStatus)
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
        // Удаление аккаунта отсюда тоже требует владельца: после отказа
        // подтверждение появляется на этом же экране.
        if (state.ownerConfirmNeeded && !state.demo) item { OwnerConfirmCard(state, vm) }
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
                TextButton(onClick = vm::enableNotifications, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                    Text(pt("Включить уведомления", "Хабарламаларды қосу", "Enable notifications"))
                }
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
private fun BoxScope.StatusToast(state: PartnerUiState, onDismiss: () -> Unit) {
    val isError = state.error.isNotBlank()
    val message = if (isError) state.error else state.notice
    if (message.isBlank()) return
    val contentColor = if (isError) MaterialTheme.colorScheme.onErrorContainer else Color.White
    Surface(
        Modifier.align(Alignment.BottomCenter).padding(18.dp).widthIn(max = 520.dp),
        color = if (isError) MaterialTheme.colorScheme.errorContainer else SarqytGreenDarker,
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 6.dp,
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                message,
                Modifier.weight(1f).padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = contentColor,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                Icon(SqIcons.Close, pt("Закрыть сообщение", "Хабарламаны жабу", "Dismiss message"), tint = contentColor)
            }
        }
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
        StatusToast(state, vm::dismissStatus)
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
        items(waiting, key = { it.id }) { order -> OrderCard(order, vm, data.listings) }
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
    val draftKey = "partner.item.${state.dashboard?.merchant?.id.orEmpty()}"
    val formDraft = rememberFormDraft(draftKey, persistent = !state.demo)
    var title by formDraft.string("title")
    var description by formDraft.string("description")
    var photoUrl by formDraft.string("photoUrl")
    var price by formDraft.string("price")
    var oldPrice by formDraft.string("oldPrice")
    var from by formDraft.string("from", "21:00")
    var to by formDraft.string("to", "22:30")
    var itemKind by formDraft.boolean("itemKind", true)
    // Второе окно на следующее утро: вечером не забрали — заберут утром.
    var morning by formDraft.boolean("morning", false)
    var morningFrom by formDraft.string("morningFrom", "08:00")
    var morningTo by formDraft.string("morningTo", "10:00")
    var section by remember { mutableStateOf(0) }
    var formOpen by remember { mutableStateOf(false) }
    val initialPositionId = remember(draftKey) { newPositionId() }
    var positionId by formDraft.string("positionId", initialPositionId)
    var selectedPosition by remember { mutableStateOf<SavedPosition?>(null) }
    // День и количество прямо в форме: заполнили — и сразу на витрину.
    val publishDates = remember { val now = nowEpochSeconds(); listOf(partnerDate(now = now), partnerDate(daysFromToday = 1, now = now)) }
    var publishDate by remember { mutableStateOf(publishDates.first()) }
    var publishQuantity by remember { mutableStateOf("1") }
    var deletePosition by remember { mutableStateOf<SavedPosition?>(null) }
    var handledPositionRevision by remember { mutableIntStateOf(state.positionRevision) }
    LaunchedEffect(state.positionRevision) {
        if (state.positionRevision != handledPositionRevision) {
            handledPositionRevision = state.positionRevision
            formDraft.clear()
            formOpen = false
        }
    }
    LaunchedEffect(state.publicationRevision) { selectedPosition = null }
    LaunchedEffect(section, state.loading) {
        if (section == 2 && state.publicationHistory == null && !state.loading && state.error.isBlank()) vm.loadPublicationHistory()
    }
    selectedPosition?.let { position ->
        PublishPositionDialog(
            position = position,
            // Та же позиция уже на витрине — партнёра надо остановить:
            // 29.11 повторные нажатия выставили «булочки с маком» четыре раза.
            alreadyLive = state.dashboard?.listings?.firstOrNull {
                !it.soldOut && it.kind == position.kind && it.title.trim() == position.title.trim() &&
                    it.price == position.price && it.imageUrl == position.photoUrl
            },
            loading = loading,
            error = state.error,
            onDismiss = { selectedPosition = null },
            onPublish = { quantity, date -> vm.publishPosition(position, quantity, date) },
        )
    }
    deletePosition?.let { position ->
        AlertDialog(
            onDismissRequest = { deletePosition = null },
            title = { Text(pt("Удалить из каталога?", "Каталогтан жою керек пе?", "Remove from catalogue?")) },
            text = { Text(pt("Опубликованные позиции и история сохранятся.", "Жарияланған позициялар мен тарих сақталады.", "Published items and history will be kept.")) },
            confirmButton = { TextButton(onClick = { vm.deletePosition(position.id); deletePosition = null }, enabled = !loading) { Text(pt("Удалить", "Жою", "Remove")) } },
            dismissButton = { TextButton(onClick = { deletePosition = null }) { Text(pt("Отмена", "Болдырмау", "Cancel")) } },
        )
    }
    var editing by remember { mutableStateOf<Listing?>(null) }
    LaunchedEffect(state.listingEditRevision) { editing = null }
    var pendingWithdraw by remember { mutableStateOf<Listing?>(null) }
    editing?.let { listing ->
        EditListingDialog(listing, vm, state, onDismiss = { editing = null }) { editedTitle, editedDescription, editedPhoto, editedPrice, editedOldPrice, editedBags, editedFrom, editedTo ->
            vm.updateListing(listing, editedTitle, editedDescription, editedPhoto, editedPrice, editedOldPrice, editedBags, editedFrom, editedTo)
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
        item { SectionTitle(pt("Позиции", "Позициялар", "Items"), pt("Выберите позицию, день выдачи и количество", "Позицияны, алып кету күнін және санын таңдаңыз", "Choose an item, pickup day and quantity")) }
        item { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KindChip(section == 0, pt("Каталог", "Каталог", "Catalogue")) { section = 0 }
            KindChip(section == 1, pt("Выставлено", "Жарияланған", "Published")) { section = 1 }
            KindChip(section == 2, pt("История", "Тарих", "History")) { section = 2; vm.loadPublicationHistory() }
        } }
        if (section == 0) {
            if (!formOpen) item { OutlinedButton(onClick = {
                if (!formDraft.hasValues) positionId = newPositionId()
                formOpen = true
            }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                Text(if (formDraft.hasValues) pt("Продолжить черновик", "Жобаны жалғастыру", "Continue draft") else pt("Добавить позицию в каталог", "Каталогқа позиция қосу", "Add catalogue item"))
            } }
            if (!formOpen && formDraft.hasValues) item {
                Text(pt("Черновик сохранён на этом устройстве. Продолжите его или удалите, чтобы создать другую позицию.", "Жоба осы құрылғыда сақталды. Басқа позиция жасау үшін оны жалғастырыңыз немесе жойыңыз.", "A draft is saved on this device. Continue or discard it before creating another item."), color = inkSoft(), fontSize = 14.sp)
                TextButton(onClick = { formDraft.clear() }, enabled = !loading) { Text(pt("Удалить черновик", "Жобаны жою", "Discard draft")) }
            }
            if (state.dashboard?.positions.orEmpty().isEmpty() && !formOpen) item {
                EmptyCard(pt("Сохраните название, обе цены, фото и время выдачи один раз. Для публикации выберите день и количество.", "Атауын, екі бағасын, фото мен беру уақытын бір рет сақтаңыз. Жариялау үшін күнді және санын таңдаңыз.", "Save the name, both prices, photo and pickup time once. Then choose the day and quantity to publish."))
            }
            if (!formOpen) items(state.dashboard?.positions.orEmpty(), key = { "position-${it.id}" }, contentType = { "saved-position" }) { position ->
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = card()), border = BorderStroke(1.dp, line())) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AsyncImage(position.photoUrl, position.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp)))
                        Text(position.title, color = ink(), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("${position.price} ₸", color = accent(), fontWeight = FontWeight.Bold)
                        Text(pt("Вместо", "Бұрын", "Was") + " ${position.oldPrice} ₸ • ${position.from} – ${position.to}" +
                            if (position.hasMorning) pt(" и утром", " және таңертең", " and next morning") + " ${position.morningFrom} – ${position.morningTo}" else "", color = inkSoft())
                        Button(onClick = { selectedPosition = position }, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text(pt("Выставить", "Жариялау", "Publish")) }
                        Row {
                            TextButton(onClick = {
                                positionId = position.id; title = position.title; description = position.description
                                photoUrl = position.photoUrl; price = position.price.toString(); oldPrice = position.oldPrice.toString()
                                from = position.from; to = position.to; itemKind = position.kind == ListingKind.ITEM
                                morning = position.hasMorning
                                if (position.hasMorning) { morningFrom = position.morningFrom; morningTo = position.morningTo }
                                formOpen = true
                            }, enabled = !loading && !formDraft.hasValues) { Text(pt("Настроить", "Баптау", "Edit")) }
                            TextButton(onClick = { deletePosition = position }, enabled = !loading) { Text(pt("Удалить", "Жою", "Remove")) }
                        }
                    }
                }
            }
        }
        if (section == 0 && formOpen) item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = card()), border = BorderStroke(1.dp, line()), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(pt("Настройка позиции", "Позицияны баптау", "Item setup"), color = ink(), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    // Цвета чипа заданы явно: у Material по умолчанию выбранный
                    // чип сиреневый (secondaryContainer), и на зелёном экране
                    // он выглядел деталью из чужого приложения.
                    Row {
                        KindChip(!itemKind, pt("Сюрприз-бокс", "Сюрприз-бокс", "Surprise box")) { if (!loading) itemKind = false }
                        Spacer(Modifier.width(8.dp))
                        KindChip(itemKind, pt("Конкретная позиция", "Нақты позиция", "Specific item")) { if (!loading) itemKind = true }
                    }
                    PartnerField(title, { title = it }, pt("Название позиции", "Позиция атауы", "Item name"), enabled = !loading)
                    PartnerField(description, { description = it }, pt("Состав (необязательно)", "Құрамы (міндетті емес)", "Contents (optional)"), enabled = !loading)
                    // Фото обязательно: карточка без него уходит на витрину
                    // с фотографией заведения, и гость видит вывеску вместо
                    // еды — по такой карточке не покупают.
                    if (photoUrl.isNotBlank()) AsyncImage(photoUrl, title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp)))
                    OutlinedButton(onClick = { vm.pickAndUploadPhoto { photoUrl = it } }, enabled = !loading && !state.photoUploading, modifier = Modifier.fillMaxWidth()) {
                        Text(if (state.photoUploading) pt("Загружаем фото…", "Фото жүктелуде…", "Uploading photo…") else if (photoUrl.isBlank()) pt("Выбрать фото", "Фото таңдау", "Choose photo") else pt("Заменить фото", "Фотоны ауыстыру", "Replace photo"))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PartnerField(price, { price = it.filter(Char::isDigit) }, pt("Цена, ₸", "Бағасы, ₸", "Price, ₸"), Modifier.weight(1f), KeyboardType.Number, enabled = !loading)
                        PartnerField(oldPrice, { oldPrice = it.filter(Char::isDigit) }, pt("Обычная цена", "Қалыпты баға", "Regular price"), Modifier.weight(1f), KeyboardType.Number, enabled = !loading)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PartnerField(from, { from = it }, "С", Modifier.weight(1f), enabled = !loading)
                        PartnerField(to, { to = it }, "До", Modifier.weight(1f), enabled = !loading)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(pt("Ещё выдача утром", "Таңертең де беру", "Also next morning"), color = ink(), fontWeight = FontWeight.SemiBold)
                            Text(pt("Еда остаётся на витрине на ночь, забрать можно и вечером, и на следующее утро", "Тағам түнде витринада қалады, кешке де, келесі таңертең де алуға болады", "Stays listed overnight; pickup in the evening or the next morning"), color = inkSoft(), fontSize = 13.sp)
                        }
                        Switch(checked = morning, onCheckedChange = { morning = it }, enabled = !loading)
                    }
                    if (morning) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PartnerField(morningFrom, { morningFrom = it }, pt("Утром с", "Таңертең", "Morning from"), Modifier.weight(1f), enabled = !loading)
                        PartnerField(morningTo, { morningTo = it }, pt("до", "дейін", "to"), Modifier.weight(1f), enabled = !loading)
                    }
                    val priceValue = price.toIntOrNull() ?: 0
                    val oldPriceValue = oldPrice.toIntOrNull() ?: 0
                    val clock = Regex("(?:[01]\\d|2[0-3]):[0-5]\\d")
                    val morningOk = !morning || (clock.matches(morningFrom) && clock.matches(morningTo) && morningFrom < morningTo)
                    val timeOk = clock.matches(from) && clock.matches(to) && from < to && morningOk
                    val photoOk = photoUrl.isNotBlank()
                    val formOk = priceValue > 0 && oldPriceValue > priceValue && timeOk && photoOk && title.trim().length in 2..120
                    Text(pt("Время выдачи будет использоваться при каждой публикации.", "Беру уақыты әр жарияланымда қолданылады.", "This pickup window will be used for each publication."), color = inkSoft(), fontSize = 13.sp)
                    if (!photoOk) Text(
                        pt("Добавьте фото — без него позицию опубликовать нельзя.", "Фото қосыңыз — онсыз позицияны жариялау мүмкін емес.", "Add a photo — an item cannot be published without one."),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                    )
                    if (!formOk && photoOk) Text(
                        pt("Проверьте название, цену со скидкой, обычную цену и время выдачи.", "Атауын, жеңілдік бағасын, қалыпты бағасын және беру уақытын тексеріңіз.", "Check the name, discounted price, regular price and pickup window."),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                    )
                    val formPosition = SavedPosition(positionId, title, description, photoUrl, priceValue, oldPriceValue, from, to, if (itemKind) ListingKind.ITEM else ListingKind.SURPRISE_BOX,
                        morningFrom = if (morning) morningFrom else "", morningTo = if (morning) morningTo else "")
                    val quantityValue = publishQuantity.toIntOrNull()
                    val quantityOk = quantityValue != null && quantityValue in 1..99
                    Text(pt("День выдачи", "Алып кету күні", "Pickup day"), color = ink(), fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KindChip(publishDate == publishDates[0], pt("Сегодня", "Бүгін", "Today"), enabled = !loading, modifier = Modifier.weight(1f)) { publishDate = publishDates[0] }
                        KindChip(publishDate == publishDates[1], pt("Завтра", "Ертең", "Tomorrow"), enabled = !loading, modifier = Modifier.weight(1f)) { publishDate = publishDates[1] }
                    }
                    PartnerField(
                        publishQuantity, { publishQuantity = it.filter(Char::isDigit).take(2) },
                        pt("Количество, от 1 до 99", "Саны, 1-ден 99-ға дейін", "Quantity, 1 to 99"),
                        keyboard = KeyboardType.Number, enabled = !loading,
                        isError = publishQuantity.isNotEmpty() && !quantityOk,
                    )
                    // Та же позиция уже на витрине — предупреждаем, как и в окне
                    // публикации из каталога: иначе повторное нажатие даст дубль.
                    val liveTwin = state.dashboard?.listings?.firstOrNull {
                        !it.soldOut && it.kind == formPosition.kind && it.title.trim() == formPosition.title.trim() &&
                            it.price == formPosition.price && it.imageUrl == formPosition.photoUrl
                    }
                    if (liveTwin != null) Text(
                        pt("Эта позиция уже на витрине — осталось ${liveTwin.bagsLeft}. Нажмите «Выставить», только если нужна ещё одна публикация.",
                            "Бұл позиция витринада тұр — ${liveTwin.bagsLeft} қалды. Тағы бір жарияланым керек болса ғана «Жариялау» басыңыз.",
                            "This item is already live — ${liveTwin.bagsLeft} left. Tap Publish only if you need another publication."),
                        color = MaterialTheme.colorScheme.error, fontSize = 12.sp,
                    )
                    if (state.error.isNotBlank()) Text(state.error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    Button(
                        onClick = { vm.saveAndPublishPosition(formPosition, requireNotNull(quantityValue), publishDate) },
                        enabled = !loading && !state.photoUploading && formOk && quantityOk,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) { Text(if (loading) pt("Выставляем…", "Жариялануда…", "Publishing…") else pt("Выставить", "Жариялау", "Publish")) }
                    OutlinedButton(
                        onClick = { vm.savePosition(formPosition) },
                        enabled = !loading && !state.photoUploading && formOk,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(pt("Только сохранить в каталог", "Тек каталогқа сақтау", "Save to catalogue only")) }
                    Text(pt("Изменения сохраняются автоматически на этом устройстве.", "Өзгерістер осы құрылғыда автоматты түрде сақталады.", "Changes are saved automatically on this device."), color = inkSoft(), fontSize = 14.sp)
                    OutlinedButton(onClick = { formDraft.save(); formOpen = false }, enabled = !loading && !state.photoUploading, modifier = Modifier.fillMaxWidth()) {
                        Text(pt("Сохранить черновик", "Жобаны сақтау", "Save draft"))
                    }
                    TextButton(onClick = { formDraft.clear(); formOpen = false }, enabled = !loading && !state.photoUploading) { Text(pt("Удалить черновик", "Жобаны жою", "Discard draft")) }
                }
            }
        }
        if (section == 1) {
            item { SectionTitle(pt("Опубликованные", "Жарияланған", "Published"), if (state.demo) pt("Локальные примеры — покупателям не видны", "Жергілікті үлгілер — сатып алушыларға көрінбейді", "Local samples — not visible to customers") else pt("Гости видят их в приложении прямо сейчас", "Қонақтар оларды қазір қолданбада көреді", "Guests can see them in the app now")) }
            if (listings.isEmpty()) item { EmptyCard(pt("Сейчас нет опубликованных боксов", "Қазір жарияланған бокстар жоқ", "No published boxes")) }
            items(listings, key = { it.id }, contentType = { "published-listing" }) { listing ->
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = card()), border = BorderStroke(1.dp, line()), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
                    Column(Modifier.padding(18.dp)) {
                        Text(listing.title.ifBlank { listing.description.ifBlank { "Сюрприз-бокс" } }, color = ink(), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("${listing.price} ₸  •  ${listing.pickupTime}", color = inkSoft())
                        Spacer(Modifier.height(10.dp))
                        Text(pt("Осталось ${listing.bagsLeft} из ${listing.bagsTotal}", "${listing.bagsTotal}-тен ${listing.bagsLeft} қалды", "${listing.bagsLeft} of ${listing.bagsTotal} left"), color = if (listing.bagsLeft > 0) accent() else MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                        // Неоплаченный резерв показываем отдельно: иначе брошенная
                        // оплата выглядит как бокс, пропавший из остатка.
                        if (listing.bagsSold > 0 || listing.bagsReserved > 0) {
                            Text(
                                pt("Продано: ${listing.bagsSold}", "Сатылды: ${listing.bagsSold}", "Sold: ${listing.bagsSold}") +
                                    if (listing.bagsReserved > 0) pt(
                                        " · ждут оплаты: ${listing.bagsReserved}",
                                        " · төлем күтуде: ${listing.bagsReserved}",
                                        " · awaiting payment: ${listing.bagsReserved}",
                                    ) else "",
                                color = inkSoft(),
                                fontSize = 13.sp,
                            )
                            if (listing.bagsReserved > 0) Text(
                                pt(
                                    "Если покупатель не оплатит, бокс вернётся на витрину сам",
                                    "Сатып алушы төлемесе, бокс витринаға өзі қайтады",
                                    "If the buyer doesn't pay, the box returns to sale automatically",
                                ),
                                color = inkSoft(),
                                fontSize = 12.sp,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.dismissStatus(); editing = listing }, enabled = !loading) { Text(pt("Изменить", "Өзгерту", "Edit")) }
                            OutlinedButton(onClick = { pendingWithdraw = listing }) { Text(pt("Снять", "Алып тастау", "Withdraw")) }
                        }
                    }
                }
            }
        }
        if (section == 2) {
            val history = state.publicationHistory
            if (history != null && history.entries.isEmpty()) item { EmptyCard(pt("Публикаций пока нет", "Жарияланымдар әзірге жоқ", "No publications yet")) }
            item { TextButton(onClick = { vm.loadPublicationHistory() }, enabled = !loading) { Text(pt("Обновить историю", "Тарихты жаңарту", "Refresh history")) } }
            items(history?.entries.orEmpty(), key = { "history-${it.listing.id}" }, contentType = { "publication-history" }) { entry ->
                val listing = entry.listing
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = card()), border = BorderStroke(1.dp, line())) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(listing.title.ifBlank { listing.description.ifBlank { pt("Сюрприз-бокс", "Сюрприз-бокс", "Surprise box") } }, color = ink(), fontWeight = FontWeight.Bold)
                        Text("${entry.date.isoDateToHuman()} • ${listing.pickupTime}", color = inkSoft())
                        Text("${listing.price} ₸ • " + pt("Выставлено: ${listing.bagsTotal}, остаток: ${listing.bagsLeft}", "Жарияланған: ${listing.bagsTotal}, қалғаны: ${listing.bagsLeft}", "Published: ${listing.bagsTotal}, remaining: ${listing.bagsLeft}"), color = inkSoft())
                        Text(if (listing.isExpiredAt(nowEpochSeconds())) pt("Завершено", "Аяқталды", "Ended") else if (!entry.active) pt("Снято", "Алып тасталды", "Withdrawn") else pt("Опубликовано", "Жарияланған", "Published"), color = accent())
                    }
                }
            }
            if (history?.nextBefore != null) item { OutlinedButton(onClick = { vm.loadPublicationHistory(more = true) }, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text(pt("Показать ещё", "Тағы көрсету", "Load more")) } }
        }
    }
}

@Composable
private fun PublishPositionDialog(
    position: SavedPosition,
    alreadyLive: Listing?,
    loading: Boolean,
    error: String,
    onDismiss: () -> Unit,
    onPublish: (Int, String) -> Unit,
) {
    val dates = remember(position.id) {
        val now = nowEpochSeconds()
        listOf(partnerDate(now = now), partnerDate(daysFromToday = 1, now = now))
    }
    var date by remember(position.id) { mutableStateOf(dates.first()) }
    var quantity by remember(position.id) { mutableStateOf("1") }
    val count = quantity.toIntOrNull()
    val validQuantity = count != null && count in 1..99
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var photoLoaded by remember(position.photoUrl) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        containerColor = card(),
        titleContentColor = ink(),
        textContentColor = ink(),
        tonalElevation = 0.dp,
        title = { Text(pt("Публикация", "Жариялау", "Publish item"), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (alreadyLive != null) {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                        Text(
                            pt(
                                "Эта позиция уже на витрине — осталось ${alreadyLive.bagsLeft}. Чтобы добавить штук, измените количество у опубликованной. Опубликовать ещё одну?",
                                "Бұл позиция витринада тұр — ${alreadyLive.bagsLeft} қалды. Санын көбейту үшін жарияланғанын өзгертіңіз. Тағы біреуін жариялау керек пе?",
                                "This item is already live — ${alreadyLive.bagsLeft} left. To add more, change the quantity of the live one. Publish another one?",
                            ),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(wash()), contentAlignment = Alignment.Center) {
                        if (!photoLoaded) Icon(SqIcons.BoxOutline, null, tint = accent(), modifier = Modifier.size(28.dp))
                        AsyncImage(
                            model = position.photoUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            onSuccess = { photoLoaded = true },
                            onError = { photoLoaded = false },
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(position.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${position.price} ₸", color = accent(), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(pt("вместо", "бұрын", "was") + " ${position.oldPrice} ₸", color = inkSoft(), fontSize = 13.sp)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(pt("День выдачи", "Алып кету күні", "Pickup day"), fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KindChip(date == dates[0], pt("Сегодня", "Бүгін", "Today"), enabled = !loading, modifier = Modifier.weight(1f)) { date = dates[0] }
                        KindChip(date == dates[1], pt("Завтра", "Ертең", "Tomorrow"), enabled = !loading, modifier = Modifier.weight(1f)) { date = dates[1] }
                    }
                    Surface(color = wash(), shape = RoundedCornerShape(12.dp)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(SqIcons.Schedule, null, tint = accent(), modifier = Modifier.size(20.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(date.isoDateToHuman(), color = inkSoft(), fontSize = 13.sp)
                                Text("${position.from} – ${position.to}", color = ink(), fontWeight = FontWeight.SemiBold)
                                if (position.hasMorning) Text(pt("и утром", "және таңертең", "and next morning") + " ${position.morningFrom} – ${position.morningTo}", color = ink(), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedIconButton(
                            onClick = { quantity = ((count ?: 1) - 1).coerceIn(1, 99).toString() },
                            enabled = !loading && count != null && count > 1,
                            modifier = Modifier.size(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (!loading && count != null && count > 1) inkSoft() else line()),
                        ) { Icon(SqIcons.Remove, pt("Уменьшить количество", "Санын азайту", "Decrease quantity")) }
                        PartnerField(
                            quantity, { quantity = it.filter { char -> char in '0'..'9' }.take(2) },
                            pt("Количество", "Саны", "Quantity"),
                            modifier = Modifier.weight(1f), keyboard = KeyboardType.Number, enabled = !loading,
                            isError = quantity.isNotEmpty() && !validQuantity, textAlign = TextAlign.Center,
                        )
                        OutlinedIconButton(
                            onClick = { quantity = ((count ?: 0) + 1).coerceIn(1, 99).toString() },
                            enabled = !loading && (count ?: 0) < 99,
                            modifier = Modifier.size(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (!loading && (count ?: 0) < 99) inkSoft() else line()),
                        ) { Icon(SqIcons.Add, pt("Увеличить количество", "Санын арттыру", "Increase quantity")) }
                    }
                    Text(pt("От 1 до 99", "1-ден 99-ға дейін", "From 1 to 99"),
                        color = if (quantity.isNotEmpty() && !validQuantity) MaterialTheme.colorScheme.error else inkSoft(), fontSize = 13.sp)
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(
                    onClick = {
                        if (validQuantity && !loading) {
                            focus.clearFocus()
                            keyboard?.hide()
                            onPublish(requireNotNull(count), date)
                        }
                    },
                    enabled = !loading && validQuantity,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent(), contentColor = if (LocalDarkTheme.current) DarkBackground else Color.White),
                ) {
                    if (loading) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        when {
                            loading -> pt("Публикуем…", "Жариялануда…", "Publishing…")
                            alreadyLive != null -> pt("Опубликовать ещё одну", "Тағы біреуін жариялау", "Publish another")
                            else -> pt("Выставить", "Жариялау", "Publish")
                        },
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                TextButton(onClick = onDismiss, enabled = !loading, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(pt("Отмена", "Болдырмау", "Cancel"), color = if (loading) inkSoft().copy(alpha = .5f) else inkSoft())
                }
            }
        },
    )
}

private fun newPositionId(): String = List(4) { kotlin.random.Random.nextInt().toUInt().toString(16).padStart(8, '0') }.joinToString("")

@Composable
private fun KindChip(selected: Boolean, label: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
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
            enabled = enabled,
            selected = selected,
            borderColor = inkSoft(),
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
    // У окна с утренней выдачей часы не правятся (сервер их не меняет) —
    // поля времени скрыты, а в запрос уходит что угодно валидное.
    val twoWindows = listing.pauseFrom > 0
    val window = if (twoWindows) listOf("00:00", "00:01")
        else listing.pickupTime.substringAfterLast(",").replace("–", "-").split("-").map(String::trim)
    var title by remember { mutableStateOf(listing.title) }
    var description by remember { mutableStateOf(listing.description) }
    var photoUrl by remember { mutableStateOf(listing.imageUrl) }
    var price by remember { mutableStateOf(listing.price.toString()) }
    var oldPrice by remember { mutableStateOf(listing.oldPrice.toString()) }
    var bags by remember { mutableStateOf(listing.bagsTotal.toString()) }
    var from by remember { mutableStateOf(window.getOrNull(0).orEmpty()) }
    var to by remember { mutableStateOf(window.getOrNull(1).orEmpty()) }
    val busy = state.loading || state.photoUploading
    val count = bags.toIntOrNull()
    val priceValue = price.toIntOrNull() ?: 0
    val oldPriceValue = oldPrice.toIntOrNull() ?: 0
    val sold = (listing.bagsTotal - listing.bagsLeft).coerceAtLeast(0)
    val timePattern = Regex("(?:[01]\\d|2[0-3]):[0-5]\\d")
    val valid = priceValue > 0 && oldPriceValue >= priceValue && count != null && count in maxOf(1, sold)..99 &&
        timePattern.matches(from) && timePattern.matches(to) && from < to && photoUrl.isNotBlank() &&
        (listing.kind != ListingKind.ITEM || title.trim().length in 2..120)
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = card(),
        tonalElevation = 0.dp,
        title = { Text(pt("Изменить позицию", "Позицияны өзгерту", "Edit item"), color = ink(), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (listing.kind == ListingKind.ITEM) PartnerField(title, { title = it }, pt("Название", "Атауы", "Name"), enabled = !busy)
                PartnerField(description, { description = it }, pt("Состав", "Құрамы", "Contents"), enabled = !busy)
                PartnerField(photoUrl, { photoUrl = it }, pt("Ссылка на фото", "Фото сілтемесі", "Photo URL"), keyboard = KeyboardType.Uri, enabled = !busy)
                OutlinedButton(onClick = { vm.pickAndUploadPhoto { photoUrl = it } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.photoUploading) pt("Загружаем фото…", "Фото жүктелуде…", "Uploading photo…") else pt("Выбрать другое фото", "Басқа фото таңдау", "Choose another photo"))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PartnerField(price, { price = it.filter(Char::isDigit) }, pt("Цена", "Бағасы", "Price"), Modifier.weight(1f), KeyboardType.Number, enabled = !busy)
                    PartnerField(oldPrice, { oldPrice = it.filter(Char::isDigit) }, pt("Обычная цена", "Қалыпты баға", "Regular price"), Modifier.weight(1f), KeyboardType.Number, enabled = !busy)
                }
                PartnerField(bags, { bags = it.filter(Char::isDigit).take(2) }, pt("Всего порций (включая проданные)", "Барлық порция (сатылғанымен)", "Total servings (including sold)"), keyboard = KeyboardType.Number, enabled = !busy, isError = count == null || count !in maxOf(1, sold)..99)
                Text(pt("От ${maxOf(1, sold)} до 99. Уже разобрано: $sold", "${maxOf(1, sold)}–99. Алынғаны: $sold", "${maxOf(1, sold)}–99. Already reserved: $sold"), color = inkSoft(), fontSize = 12.sp)
                if (twoWindows) Text(pt("Выдача: ", "Беру: ", "Pickup: ") + listing.pickupTime + pt(". Время такой публикации не меняется — снимите её и выставьте заново.", ". Уақытын өзгерту үшін алып тастап, қайта жариялаңыз.", ". To change the time, withdraw and publish again."), color = inkSoft(), fontSize = 13.sp)
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PartnerField(from, { from = it }, pt("С", "Басталуы", "From"), Modifier.weight(1f), enabled = !busy)
                    PartnerField(to, { to = it }, pt("До", "Аяқталуы", "To"), Modifier.weight(1f), enabled = !busy)
                }
                if (!valid) Text(pt("Проверьте название, цены, количество и время в формате ЧЧ:ММ.", "Атауын, бағаларын, санын және СС:ММ пішіміндегі уақытты тексеріңіз.", "Check the name, prices, quantity and time in HH:MM format."), color = danger(), fontSize = 12.sp)
                if (state.error.isNotBlank()) Text(state.error, color = danger())
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, description, photoUrl, price.toIntOrNull() ?: 0, oldPrice.toIntOrNull() ?: 0, bags.toIntOrNull() ?: 0, from, to) },
                enabled = !busy && valid,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(pt("Сохранить", "Сақтау", "Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text(pt("Отмена", "Болдырмау", "Cancel")) } },
    )
}

@Composable
private fun Orders(data: MerchantStateResponse, modifier: Modifier, vm: PartnerViewModel) {
    LazyColumn(modifier.padding(horizontal = 28.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 36.dp)) {
        item { Text(pt("Заказы", "Тапсырыстар", "Orders"), color = ink(), fontWeight = FontWeight.Bold, fontSize = 28.sp) }
        if (data.orders.isEmpty()) item { EmptyCard(pt("Новых заказов пока нет", "Жаңа тапсырыстар әлі жоқ", "No new orders yet")) }
        items(data.orders, key = { it.id }) { order -> OrderCard(order, vm, data.listings) }
    }
}

@Composable
private fun OrderCard(order: MerchantOrderDto, vm: PartnerViewModel, listings: List<Listing>) {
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
                    Text(orderItemTitle(order, listings), color = ink(), fontWeight = FontWeight.SemiBold)
                    Text("${order.pickupCode}  •  ${order.window}", color = inkSoft())
                    Text(partnerOrderStatus(order.status.name), color = accent(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Text("${order.itemPrice} ₸", color = ink(), fontWeight = FontWeight.Bold)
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

/**
 * Что выдавать по заказу. Сервер до этой версии названия не присылал,
 * поэтому сначала ищем позицию среди своих публикаций.
 */
@Composable
private fun orderItemTitle(order: MerchantOrderDto, listings: List<Listing>): String =
    order.itemTitle.ifBlank { listings.firstOrNull { it.id == order.listingId }?.title.orEmpty() }
        .ifBlank { pt("Сюрприз-бокс", "Сюрприз-бокс", "Surprise box") }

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
 * Заведение может оставить публичный ответ на отзыв гостя.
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
            data == null -> item {
                EmptyCard(if (state.loading)
                    pt("Загружаем отзывы…", "Пікірлер жүктелуде…", "Loading reviews…")
                else
                    pt("Не удалось загрузить отзывы. Попробуйте ещё раз.", "Пікірлер жүктелмеді. Қайталап көріңіз.", "Could not load reviews. Please try again."))
            }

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
                items(data.reviews, key = { it.id }) { review -> PartnerReviewCard(review, state.loading, vm::replyToReview) }
            }
        }
        item {
            OutlinedButton(onClick = vm::loadReviews, enabled = !state.loading, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (data == null) pt("Повторить", "Қайталау", "Try again")
                    else pt("Обновить отзывы", "Пікірлерді жаңарту", "Refresh reviews"))
            }
        }
    }
}

@Composable
private fun PartnerReviewCard(review: Review, loading: Boolean, onReply: (String, String) -> Unit) {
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
                label = { Text(pt("Ответ гостю", "Қонаққа жауап", "Reply to guest")) },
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
                enabled = !loading && reply.isNotBlank() && reply != review.merchantReply,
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
    LaunchedEffect(state.ownerSession, state.ownerRevision) { if (state.payouts == null && !state.needsOwnerConfirm) vm.loadPayouts() }
    val p = state.payouts
    LazyColumn(modifier.padding(horizontal = 28.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 36.dp)) {
        item { SectionTitle(pt("Выплаты", "Төлемдер", "Payouts"), pt("Каждый вечер переводом на счёт заведения", "Күн сайын кешке мекеме шотына аударылады", "Transferred to the venue account every evening")) }
        if (state.needsOwnerConfirm) item { OwnerConfirmCard(state, vm) }
        else if (p == null) item { EmptyCard(if (state.loading)
            pt("Загружаем выплаты…", "Төлемдер жүктелуде…", "Loading payouts…")
        else pt("Не удалось загрузить выплаты. Попробуйте ещё раз.", "Төлемдер жүктелмеді. Қайталап көріңіз.", "Could not load payouts. Please try again.")) } else {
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
        if (!state.needsOwnerConfirm) item {
            OutlinedButton(onClick = vm::loadPayouts, enabled = !state.loading, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (p == null) pt("Повторить", "Қайталау", "Try again")
                    else pt("Обновить выплаты", "Төлемдерді жаңарту", "Refresh payouts"))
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
    LaunchedEffect(state.ownerSession, state.ownerRevision) { if (!state.needsOwnerConfirm) vm.loadContract() }
    val contract = state.contract
    LazyColumn(modifier.padding(horizontal = 28.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 36.dp)) {
        item { SectionTitle(pt("Договор", "Шарт", "Contract"), pt("Юридическое основание работы с Sarqyt", "Sarqyt-пен жұмыс істеудің құқықтық негізі", "Legal basis for working with Sarqyt")) }
        if (state.needsOwnerConfirm) {
            item { OwnerConfirmCard(state, vm) }
            return@LazyColumn
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = card()), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(22.dp)) {
                    if (contract == null && !state.contractLoaded) {
                        Text(if (state.loading)
                            pt("Загружаем договор…", "Шарт жүктелуде…", "Loading contract…")
                        else pt("Не удалось загрузить договор. Попробуйте ещё раз.", "Шарт жүктелмеді. Қайталап көріңіз.", "Could not load the contract. Please try again."), color = ink())
                    } else if (contract == null) {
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
                            if (contract.sigexDocumentUrl.isNotBlank()) {
                                TextButton(onClick = { openUrl(contract.sigexDocumentUrl) }) {
                                    Text(pt("Открыть в SIGEX", "SIGEX-те ашу", "Open in SIGEX"))
                                }
                            }
                        } else {
                            Button(onClick = vm::startMobileSign, enabled = state.mobileSign == null, modifier = Modifier.fillMaxWidth()) {
                                Text(if (state.demo) pt("Проверить демо-подписание", "Демо қол қоюды тексеру", "Try demo signing") else if (state.mobileSign == null) pt("Подписать через eGov Mobile", "eGov Mobile арқылы қол қою", "Sign with eGov Mobile") else pt("Ожидаем подпись…", "Қолтаңба күтілуде…", "Waiting for signature…"))
                            }
                            if (!state.demo && state.mobileSign == null) {
                                OutlinedButton(onClick = vm::startBusinessSign, modifier = Modifier.fillMaxWidth()) {
                                    Text(pt("Подписать через eGov Business", "eGov Business арқылы қол қою", "Sign with eGov Business"))
                                }
                            }
                            state.mobileSign?.let { session ->
                                Text("eGov Mobile открыт. Подтвердите подписание — статус обновится автоматически. Ссылка действует до ${session.expiresAt}.", color = inkSoft())
                                TextButton(onClick = { openUrl(session.deeplink) }) { Text(pt("Открыть eGov Mobile ещё раз", "eGov Mobile-ды қайта ашу", "Open eGov Mobile again")) }
                                if (session.businessDeeplink.isNotBlank()) {
                                    TextButton(onClick = { openUrl(session.businessDeeplink) }) {
                                        Text(pt("Открыть eGov Business", "eGov Business ашу", "Open eGov Business"))
                                    }
                                }
                                TextButton(onClick = vm::cancelMobileSign) { Text(pt("Отменить ожидание", "Күтуді тоқтату", "Stop waiting")) }
                            }
                        }
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = vm::loadContract, enabled = !state.loading, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (!state.contractLoaded && contract == null) pt("Повторить", "Қайталау", "Try again")
                    else pt("Обновить договор", "Шартты жаңарту", "Refresh contract"))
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
        if (state.needsOwnerConfirm) item { OwnerConfirmCard(state, vm) }
        item { AccountDeletionEntry(state, vm) }
        item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = card()), shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, line())) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(pt("Заведение", "Мекеме", "Venue"), color = ink(), fontWeight = FontWeight.Bold, fontSize = 19.sp)
                    PartnerField(name, { name = it }, pt("Название", "Атауы", "Name"))
                    PartnerField(address, { address = it }, pt("Адрес", "Мекенжай", "Address"))
                    PartnerField(image, { image = it }, pt("Ссылка на фото", "Фото сілтемесі", "Photo URL"))
                    OutlinedButton(onClick = { vm.pickAndUploadPhoto { image = it } }, enabled = !state.loading && !state.photoUploading && !state.needsOwnerConfirm, modifier = Modifier.fillMaxWidth()) {
                        Text(if (state.photoUploading) pt("Загружаем фото…", "Фото жүктелуде…", "Uploading photo…") else pt("Выбрать фото заведения", "Мекеме фотосын таңдау", "Choose venue photo"))
                    }
                    // Реквизиты уходят как есть: после первого заполнения их
                    // меняет только поддержка, и сервер сверяет, что они те же.
                    val saved = merchant.payoutAccount
                    Button(onClick = { vm.saveProfile(name, address, image, saved.iban, saved.bic, saved.bin, saved.name) }, enabled = !state.loading && !state.photoUploading && !state.needsOwnerConfirm, modifier = Modifier.fillMaxWidth()) { Text(pt("Сохранить", "Сақтау", "Save")) }
                }
            }
        }
        // Отдельный раздел: реквизиты владелец заполняет один раз, после
        // этого они только для чтения, а менять их — через поддержку.
        item {
            val locked = merchant.payoutAccount.iban.isNotBlank()
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = card()), shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, line())) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(pt("Реквизиты для выплат", "Төлем деректемелері", "Payout details"), color = ink(), fontWeight = FontWeight.Bold, fontSize = 19.sp)
                    if (locked) {
                        val a = merchant.payoutAccount
                        listOf("IBAN" to a.iban, pt("БИК банка", "Банк БСК", "Bank BIC") to a.bic, pt("БИН или ИИН", "БСН немесе ЖСН", "BIN or IIN") to a.bin, pt("Получатель", "Алушы", "Recipient") to a.name)
                            .forEach { (label, value) ->
                                Column {
                                    Text(label, color = inkSoft(), fontSize = 13.sp)
                                    Text(value.ifBlank { "—" }, color = ink(), fontWeight = FontWeight.SemiBold)
                                }
                            }
                        Text(pt("Реквизиты сохранены. Чтобы их изменить, напишите в поддержку Sarqyt.", "Деректемелер сақталды. Өзгерту үшін Sarqyt қолдау қызметіне жазыңыз.", "Details are saved. To change them, contact Sarqyt support."), color = inkSoft(), fontSize = 13.sp)
                    } else if (state.needsOwnerConfirm) {
                        Text(pt("Реквизиты вводит владелец. Подтвердите почту владельца в карточке выше — и здесь появятся поля.", "Деректемелерді иесі енгізеді. Жоғарыда иесінің поштасын растаңыз.", "The owner enters payout details. Confirm the owner email above to unlock these fields."), color = inkSoft(), fontSize = 13.sp)
                    } else {
                        Text(pt("Заполняется один раз владельцем. Потом изменить можно только через поддержку — так выплаты никто не перенаправит.", "Иесі бір рет толтырады. Кейін тек қолдау арқылы өзгертуге болады.", "Filled in once by the owner. Afterwards only support can change them."), color = inkSoft(), fontSize = 13.sp)
                        PartnerField(iban, { iban = it.uppercase().replace(" ", "").take(20) }, "IBAN")
                        PartnerField(bic, { bic = it.uppercase().take(11) }, pt("БИК банка", "Банк БСК", "Bank BIC"))
                        PartnerField(bin, { bin = it.filter(Char::isDigit).take(12) }, pt("БИН или ИИН", "БСН немесе ЖСН", "BIN or IIN"), keyboard = KeyboardType.Number)
                        PartnerField(recipient, { recipient = it }, pt("Получатель", "Алушы", "Recipient"))
                        val filled = iban.length == 20 && bic.length >= 8 && bin.length == 12 && recipient.isNotBlank()
                        Button(onClick = { vm.saveProfile(merchant.name, merchant.address, merchant.imageUrl, iban, bic, bin, recipient) }, enabled = !state.loading && filled, modifier = Modifier.fillMaxWidth()) { Text(pt("Сохранить реквизиты", "Деректемелерді сақтау", "Save details")) }
                    }
                    if (state.error.isNotBlank() && !state.needsOwnerConfirm) Text(state.error, color = danger(), fontSize = 13.sp)
                }
            }
        }
        item { Text("Город: ${merchant.city}\nКатегория: ${merchant.category.name}\nЦена за сервис: $SERVICE_FEE_PERCENT% от цены бокса\nПочта входа: ${merchant.ownerEmail}", color = inkSoft(), lineHeight = 23.sp) }
    }
}

/**
 * Подтверждение почты владельца прямо в кабинете. Раньше после входа
 * по коду заведения форма реквизитов заполнялась целиком и только потом
 * сервер отвечал «выйдите и войдите по почте» — люди решали, что
 * приложение не сохраняет данные.
 */
@Composable
private fun OwnerConfirmCard(state: PartnerUiState, vm: PartnerViewModel) {
    val merchant = state.dashboard?.merchant ?: return
    var email by remember(merchant.id) { mutableStateOf(merchant.ownerEmail) }
    var code by remember(merchant.id, state.ownerCodeRequested) { mutableStateOf("") }
    var branch by remember(merchant.id) { mutableStateOf("") }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = card()), shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, accent().copy(alpha = .6f))) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(pt("Подтвердите почту владельца", "Иесінің поштасын растаңыз", "Confirm the owner email"), color = ink(), fontWeight = FontWeight.Bold, fontSize = 19.sp)
            Text(
                if (state.ownerSession) pt("Для подписи и смены важных данных подтвердите почту ещё раз — с прошлого подтверждения прошло больше 15 минут. Выходить из кабинета не нужно.",
                    "Қол қою үшін поштаны қайта растаңыз — соңғы растаудан 15 минуттан көп уақыт өтті. Кабинеттен шығудың қажеті жоқ.",
                    "To sign or change key details, confirm the email again — more than 15 minutes have passed. No need to sign out.")
                else pt("Вы вошли по коду заведения — им пользуются и сотрудники. Реквизиты, выплаты и договор доступны только владельцу: подтвердите его почту кодом из письма. Выходить из кабинета не нужно.",
                    "Сіз мекеме кодымен кірдіңіз — оны қызметкерлер де пайдаланады. Деректемелер, төлемдер және шарт тек иесіне қолжетімді: поштасын хаттағы кодпен растаңыз.",
                    "You signed in with the venue code, which staff use too. Payout details, payouts and the contract are owner-only: confirm the owner email with the emailed code. No need to sign out."),
                color = inkSoft(), fontSize = 14.sp, lineHeight = 20.sp,
            )
            if (merchant.ownerEmail.isBlank()) {
                Text(pt("К заведению ещё не привязана почта владельца. Напишите в поддержку Sarqyt — привяжем, и сразу можно будет вносить реквизиты.",
                    "Мекемеге иесінің поштасы әлі байланбаған. Sarqyt қолдау қызметіне жазыңыз.",
                    "No owner email is linked to this venue yet. Contact Sarqyt support and we will link it."), color = ink(), fontSize = 14.sp)
            }
            if (merchant.ownerEmail.isBlank()) {
                // Сервер на непривязанную почту молча ничего не шлёт —
                // поле здесь только заставило бы ждать письмо, которого не будет.
            } else if (!state.ownerCodeRequested) {
                PartnerField(email, { email = it.trim() }, pt("Почта владельца", "Иесінің поштасы", "Owner email"), keyboard = KeyboardType.Email)
                Button(onClick = { vm.requestOwnerCode(email) }, enabled = !state.loading && email.contains('@'), modifier = Modifier.fillMaxWidth()) {
                    Text(pt("Получить код на почту", "Поштаға код алу", "Get code by email"))
                }
            } else {
                Text(pt("Код отправлен на $email", "Код $email поштасына жіберілді", "Code sent to $email"), color = ink(), fontSize = 14.sp)
                PartnerField(code, { code = it.filter(Char::isDigit).take(CODE_LENGTH) }, pt("Код из письма", "Хаттағы код", "Email code"), keyboard = KeyboardType.Number)
                if (state.devCode.isNotBlank()) Text("Код: ${state.devCode}", color = inkSoft(), fontSize = 13.sp)
                if (state.ownerNeedsBranchCode) {
                    PartnerField(branch, { branch = it.uppercase().trim() }, pt("Код филиала (ALM-…)", "Филиал коды (ALM-…)", "Branch code (ALM-…)"))
                }
                Button(onClick = { vm.confirmOwner(email, code, branch) }, enabled = !state.loading && code.length == CODE_LENGTH, modifier = Modifier.fillMaxWidth()) {
                    Text(pt("Подтвердить", "Растау", "Confirm"))
                }
                TextButton(onClick = vm::cancelOwnerCode) { Text(pt("Изменить почту или отправить код снова", "Поштаны өзгерту немесе кодты қайта жіберу", "Change email or resend code")) }
            }
            if (state.error.isNotBlank()) Text(state.error, color = danger(), fontSize = 13.sp)
        }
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
private fun PartnerField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier.fillMaxWidth(), keyboard: KeyboardType = KeyboardType.Text, enabled: Boolean = true, isError: Boolean = false, textAlign: TextAlign = TextAlign.Start) {
    val focusManager = LocalFocusManager.current
    val softwareKeyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value,
        onValueChange,
        enabled = enabled,
        isError = isError,
        textStyle = LocalTextStyle.current.copy(textAlign = textAlign),
        label = { Text(label) },
        modifier = modifier,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = {
            focusManager.clearFocus()
            softwareKeyboard?.hide()
        }),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = ink(), unfocusedTextColor = ink(),
            focusedBorderColor = accent(), unfocusedBorderColor = inkSoft(),
            focusedLabelColor = accent(), unfocusedLabelColor = inkSoft(),
            cursorColor = accent(),
        ),
    )
}

@Composable private fun EmptyCard(text: String) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = card()), shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, line())) {
        Text(text, Modifier.fillMaxWidth().padding(32.dp), color = inkSoft(), textAlign = TextAlign.Center)
    }
}
