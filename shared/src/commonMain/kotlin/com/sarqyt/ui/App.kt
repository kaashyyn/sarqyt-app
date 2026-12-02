package com.sarqyt.ui

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sarqyt.referral.Referrals
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.icons.SqUi
import com.sarqyt.platform.shareText
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithContent
import com.sarqyt.ui.screen.*
import com.sarqyt.ui.i18n.LocalLang
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.i18n.title
import com.sarqyt.ui.theme.*
import com.sarqyt.viewmodel.AppStage
import com.sarqyt.viewmodel.AuthPrompt
import com.sarqyt.viewmodel.ConnectionStatus
import com.sarqyt.viewmodel.SarqytViewModel
import com.sarqyt.viewmodel.ThemeMode
import com.sarqyt.viewmodel.PaymentFlow
import com.sarqyt.viewmodel.PendingInvoice
import com.sarqyt.viewmodel.CheckoutProgress
import com.sarqyt.model.Category
import com.sarqyt.model.City
import com.sarqyt.model.UserProfile
import com.sarqyt.model.Gender
import com.sarqyt.platform.rememberSarqytViewModel
import com.sarqyt.platform.SarqytBackHandler
import com.sarqyt.platform.pickPhoto
import com.sarqyt.ui.screen.distanceKm
import com.sarqyt.model.usualPickupStart
import com.sarqyt.platform.BiometricAuth
import com.sarqyt.platform.BiometricKind
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import sarqyt.shared.generated.resources.Res

/**
 * Предельная ширина «читаемой» колонки.
 *
 * На iPad — особенно в горизонтальной ориентации — окно шире, чем нужно
 * тексту и карточкам: растянутая на всю ширину лента читается как ошибка
 * вёрстки. Ленту, шапку и нижнюю навигацию держим на одной и той же
 * ширине, иначе логотип уезжает в угол экрана, а колонка стоит по центру.
 */
internal val SarqytReadableWidth = 760.dp

/**
 * Корень приложения, общий для Android и iOS. Платформы отвечают только за то,
 * чтобы дать этому composable окно: Activity на Android, UIViewController на iOS.
 *
 * Пока поднимается сохранённая сессия, поверх приложения лежит общий красивый
 * splash. Он одинаков на Android и iOS и не даёт экрану входа мелькнуть у уже
 * авторизованного пользователя.
 */
@Composable
fun SarqytRoot() {
    val viewModel: SarqytViewModel = rememberSarqytViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var biometricUnlocked by remember { mutableStateOf(false) }
    val splash = rememberSarqytSplash(restoring = uiState.isRestoring)
    val biometricScope = rememberCoroutineScope()
    LifecycleResumeEffect(viewModel) {
        viewModel.setAppActive(true)
        onPauseOrDispose { viewModel.setAppActive(false) }
    }

    // Кнопка «Обновить» уводит в магазин, и открыть его может только хост.
    val uriHandler = LocalUriHandler.current

    // Проверяем только восстановленную при запуске настройку. Если человек
    // включает Face ID в профиле, подтверждение уже выполнено там и второй
    // системный диалог поверх первого не нужен.
    LaunchedEffect(splash.finished) {
        if (splash.finished) {
            biometricUnlocked = !uiState.biometricEnabled ||
                BiometricAuth.authenticate("Разблокируйте Sarqyt и ваши билеты")
        }
    }

    // Макет редизайна ноября 2026 нарисован только в светлой теме, и
    // экраны собраны под неё: белые листы, зелёная шапка. Тёмная тема
    // вернётся, когда её нарисуют, — настройка в хранилище сохранена.
    val darkTheme = false

    // Язык раздаётся всему дереву отсюда: строка сама решает, на каком
    // языке ей показаться, и прокидывать его через каждый экран не нужно.
    SarqytTheme(darkTheme = darkTheme) {
        CompositionLocalProvider(LocalLang provides uiState.language) {
        if (!splash.finished) {
            // Не строим тяжёлое дерево витрины под непрозрачной заставкой:
            // это заметно сокращает работу CPU/GPU на холодном старте обеих ОС.
            SarqytSplash(splash, artwork = { BrandSplash() })
        } else {
            // Вход больше не стоит на входной двери, поэтому экраны кладём в Box:
            // AuthScreen приходит поверх работающего приложения и уходит, не
            // разрушая ни вкладку, ни корзину под собой.
            Box(Modifier.fillMaxSize()) {
            if (uiState.appStage == AppStage.MAIN && uiState.biometricEnabled && !biometricUnlocked) {
                BiometricLockScreen(onUnlock = {
                    biometricScope.launch {
                        biometricUnlocked = BiometricAuth.authenticate("Разблокируйте Sarqyt и ваши билеты")
                    }
                })
            } else when (uiState.appStage) {
                AppStage.ONBOARDING -> PersonalDataScreen(
                    initialFirstName = uiState.user.firstName,
                    initialPhone = uiState.user.phone,
                    // Код блогера, который приложение уже узнало само:
                    // из ссылки или из Play. Есть — поле промокода не показываем.
                    knownReferral = Referrals.pending.collectAsStateWithLifecycle().value?.code.orEmpty(),
                    onReferralCode = viewModel::submitReferralCode,
                    onComplete = { first, last, age, phone -> viewModel.completeOnboarding(first, last, null, age, phone) },
                    onSkip = viewModel::skipOnboarding,
                )
                // Гость и вошедший видят одно и то же приложение: разница
                // только в том, что часть действий попросит войти.
                AppStage.GUEST, AppStage.MAIN -> SarqytApp(viewModel)
            }

            // Приветствие с котом — гостю при каждом запуске, пока вход не открыт.
            if (uiState.appStage == AppStage.GUEST && !uiState.welcomeSeen && uiState.authPrompt == null) {
                WelcomeScreen(
                    onSignIn = {
                        viewModel.markWelcomeSeen()
                        viewModel.promptAuth(AuthPrompt.PROFILE)
                    },
                    onBrowse = viewModel::markWelcomeSeen,
                )
            }

            uiState.authPrompt?.let {
                val social = com.sarqyt.platform.rememberSocialSignIn()
                SignInScreen(
                    isLoading = uiState.isAuthLoading,
                    codeSent = uiState.codeSent,
                    devCode = uiState.devCode,
                    errorMessage = uiState.errorMessage,
                    onRequestCode = viewModel::requestCode,
                    onVerify = viewModel::verifyCode,
                    onBack = viewModel::resetCodeEntry,
                    onDismiss = viewModel::dismissAuthPrompt,
                    onApple = if (social.appleAvailable) {
                        { viewModel.socialSignIn("apple", social::apple) }
                    } else null,
                    onGoogle = if (social.googleAvailable) {
                        { viewModel.socialSignIn("google", social::google) }
                    } else null,
                    socialPending = when (uiState.socialProvider) {
                        "apple" -> com.sarqyt.ui.screen.SocialPending.APPLE
                        "google" -> com.sarqyt.ui.screen.SocialPending.GOOGLE
                        else -> com.sarqyt.ui.screen.SocialPending.NONE
                    },
                )
                // Вход лежит поверх приложения, и «назад» возвращает туда,
                // откуда он позван: с кода — к адресу, с адреса — в приложение.
                SarqytBackHandler {
                    if (uiState.codeSent) viewModel.resetCodeEntry() else viewModel.dismissAuthPrompt()
                }
            }

            }
            if (!uiState.storageNoticeAccepted) {
                StorageNoticeDialog(onAccept = viewModel::acceptStorageNotice)
            }
            // Карточки первого запуска идут по одной: сначала хранение
            // данных, затем геолокация. Два окна разом не читают.
            val locationPromptDue = uiState.storageNoticeAccepted && !uiState.locationPromptSeen && !uiState.isRestoring
            if (locationPromptDue) {
                LocationPromptDialog(onAnswer = viewModel::answerLocationPrompt)
            }
            // Про обновление говорим после карточек первого запуска:
            // те показываются один раз в жизни установки и должны быть
            // прочитаны, а это приходит на каждый релиз.
            uiState.appUpdate?.let { update ->
                if (uiState.storageNoticeAccepted && !locationPromptDue) {
                    UpdateAvailableDialog(
                        update = update,
                        onUpdate = {
                            runCatching { uriHandler.openUri(update.storeUrl) }
                                .onSuccess { viewModel.updateOpened() }
                        },
                        onLater = viewModel::dismissUpdate,
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun BiometricLockScreen(onUnlock: () -> Unit) {
    Box(Modifier.fillMaxSize().sarqytBackground(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Box(Modifier.size(84.dp).clip(CircleShape).background(Sq.Green.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(SqIcons.Shield, contentDescription = null, tint = Sq.GreenText, modifier = Modifier.size(42.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text(t("Sarqyt защищён", "Sarqyt қорғалған", "Sarqyt is protected"), fontSize = 26.sp, fontWeight = SqMedium)
            Spacer(Modifier.height(8.dp))
            Text(t("Подтвердите личность, чтобы открыть билеты", "Билеттерді ашу үшін жеке басыңызды растаңыз", "Verify your identity to open tickets"), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            Button(onClick = onUnlock, colors = ButtonDefaults.buttonColors(containerColor = Sq.Green), shape = Sq.Shape, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text(t("Разблокировать", "Құлыпты ашу", "Unlock"), color = Color.White, fontWeight = SqMedium)
            }
        }
    }
}

@Composable
private fun StorageNoticeDialog(onAccept: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    NoticeCard(
        icon = SqIcons.Shield,
        title = t("Ваши данные —\nпод защитой", "Деректеріңіз\nқорғалған", "Your data is\nprotected"),
        body = t(
            "Sarqyt хранит на устройстве только данные входа, настройки и билеты, чтобы приложение работало быстрее и сохраняло код выдачи без сети.",
            "Sarqyt құрылғыда тек кіру деректерін, баптаулар мен билеттерді сақтайды, сондықтан қолданба жылдам жұмыс істеп, беру коды интернетсіз қолжетімді болады.",
            "Sarqyt only stores sign-in data, settings and tickets on your device so the app stays fast and your pickup code works offline.",
        ),
    ) { text ->
        PrivacyFeature(SqIcons.Shield, t("Без рекламных трекеров", "Жарнамалық трекерлерсіз", "No advertising trackers"), text)
        PrivacyFeature(SqIcons.CheckCircle, t("База данных — в Казахстане", "Дерекқор — Қазақстанда", "Database stored in Kazakhstan"), text)
        PrivacyFeature(SqIcons.ConfirmationNumber, t("Код выдачи доступен без сети", "Беру коды интернетсіз қолжетімді", "Pickup code works offline"), text)
        Spacer(Modifier.height(14.dp))
        NoticeButton(t("Понятно", "Түсінікті", "Got it"), onAccept)
        TextButton(onClick = { uriHandler.openUri("https://sarqytapp.com/privacy") }) {
            Text(t("Политика конфиденциальности", "Құпиялық саясаты", "Privacy policy"), color = Sq.Green)
        }
    }
}

/**
 * Геолокация при первом запуске: сначала объясняем, зачем она, и только
 * по «Разрешить» зовём системный диалог — см. [SarqytViewModel.answerLocationPrompt].
 */
@Composable
private fun LocationPromptDialog(onAnswer: (allow: Boolean) -> Unit) {
    NoticeCard(
        icon = SqIcons.LocationOn,
        title = t("Покажем боксы\nрядом с вами", "Жаныңыздағы\nбокстарды көрсетеміз", "See boxes\nnear you"),
        body = t(
            "Разрешите доступ к геолокации — витрина отсортируется по расстоянию, и вы увидите, до какого заведения идти ближе всего. Точку мы используем только для этого.",
            "Геолокацияға рұқсат беріңіз — витрина қашықтық бойынша сұрыпталады және қай мекемеге бару жақын екенін көресіз. Орынды тек осы үшін қолданамыз.",
            "Allow location access to sort the feed by distance and see which venue is closest. We use your location only for this.",
        ),
    ) { text ->
        Spacer(Modifier.height(4.dp))
        NoticeButton(t("Разрешить", "Рұқсат беру", "Allow"), onClick = { onAnswer(true) })
        TextButton(onClick = { onAnswer(false) }) {
            Text(t("Не сейчас", "Қазір емес", "Not now"), color = text.copy(alpha = 0.6f))
        }
    }
}

/**
 * Карточка поверх приложения при первом запуске: значок, заголовок,
 * пояснение и кнопки из [actions]. Закрыть её мимо кнопок нельзя —
 * ответ на неё запоминается.
 *
 * В [actions] приходит цвет основного текста — для строк-пунктов.
 */
@Composable
private fun NoticeCard(
    icon: ImageVector,
    title: String,
    body: String,
    actions: @Composable ColumnScope.(text: Color) -> Unit,
) {
    val isDark = LocalDarkTheme.current
    val card = if (isDark) DarkCard else Color.White
    val text = if (isDark) DarkText else Sq.Ink
    val muted = if (isDark) DarkTextMuted else Sq.Muted
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight - 32.dp)
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(topStart = 38.dp, topEnd = 38.dp, bottomStart = 28.dp, bottomEnd = 28.dp))
                    .background(card)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.width(54.dp).height(5.dp).clip(CircleShape).background(muted.copy(alpha = 0.25f)))
                Spacer(Modifier.height(16.dp))
                Box(Modifier.size(58.dp).clip(CircleShape).background(Sq.Green.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = Sq.Green, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    title,
                    color = text,
                    fontSize = 27.sp,
                    lineHeight = 33.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    body,
                    color = muted,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Spacer(Modifier.height(14.dp))
                actions(text)
            }
        }
    }
}

@Composable
private fun NoticeButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = Sq.Shape,
        colors = ButtonDefaults.buttonColors(containerColor = Sq.Green),
    ) {
        Text(label, color = Color.White, fontSize = 17.sp, fontWeight = SqMedium)
    }
}

@Composable
private fun PrivacyFeature(icon: ImageVector, label: String, textColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(Sq.Shape)
            .border(1.dp, Sq.Green.copy(alpha = 0.13f), Sq.Shape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Sq.Green, modifier = Modifier.size(22.dp))
        Text(label, color = textColor, fontSize = 14.sp, modifier = Modifier.padding(start = 14.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SarqytApp(viewModel: SarqytViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Гость видит всё, кроме того, что физически привязано к аккаунту:
    // билетов, оформления заказа и личных данных в профиле.
    val isGuest = uiState.isGuest

    var currentTab by rememberSaveable { mutableStateOf(Tab.FEED) }
    // С любой вкладки «назад» ведёт на главную. На самой главной нажатие
    // уходит системе — свернуть приложение с главного экрана.
    SarqytBackHandler(enabled = currentTab != Tab.FEED) { currentTab = Tab.FEED }

    var showSupport by rememberSaveable { mutableStateOf(false) }
    var showMap by rememberSaveable { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchAutoFocus by remember { mutableStateOf(true) }
    var searchMode by remember { mutableStateOf(SearchMode.ALL) }
    var showFilters by remember { mutableStateOf(false) }
    var catalogFilter by remember { mutableStateOf(CatalogFilter()) }
    var quickFilter by rememberSaveable { mutableStateOf<QuickFilter?>(null) }
    var openOrderId by rememberSaveable { mutableStateOf<String?>(null) }
    // Оплата прошла — поверх приложения экран «Заказ оформлен».
    var orderPlaced by rememberSaveable { mutableStateOf(false) }

    var showCheckout by remember { mutableStateOf(false) }
    var showCitySheet by remember { mutableStateOf(false) }
    var showSessionsSheet by remember { mutableStateOf(false) }
    var returnToCheckoutAfterAuth by remember { mutableStateOf(false) }
    // Состояния шторок создаются внутри их `if`, а не здесь: шторка, которую
    // убрали из композиции открытой (крестик, выбор города, оплата), иначе
    // оставляла состояние «открыта», и следующее открытие появлялось за один
    // кадр без анимации выезда.

    // Гостя отправили входить с «Оформить заказ» — после входа
    // возвращаем его ровно туда, а не на главную.
    LaunchedEffect(uiState.authPrompt, uiState.appStage) {
        if (uiState.authPrompt == null && returnToCheckoutAfterAuth && !uiState.isGuest) {
            currentTab = Tab.CART
            showCheckout = true
            returnToCheckoutAfterAuth = false
        } else if (uiState.authPrompt == null && uiState.isGuest) {
            returnToCheckoutAfterAuth = false
        }
    }

    // Оплата подтвердилась: закрываем оформление и показываем «Заказ
    // оформлен». Пауза — чтобы «Заказ оплачен!» успели прочитать.
    LaunchedEffect(uiState.orderPlacedEvent) {
        uiState.orderPlacedEvent?.let {
            showCheckout = false
            delay(1_250)
            orderPlaced = true
            viewModel.consumeOrderPlaced()
        }
    }

    // Оплата по ссылке: QR-платёж открывается в Kaspi, а мы ждём подтверждения.
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(uiState.checkoutUrlEvent) {
        uiState.checkoutUrlEvent?.let { url ->
            runCatching { uriHandler.openUri(url) }
            viewModel.checkoutUrlOpened()
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }
    val reviewSentText = t("Спасибо за оценку!", "Бағаңызға рахмет!", "Thanks for rating!")
    val pickupDoneText = t("Заказ выдан — приятного аппетита!", "Тапсырыс берілді — ас болсын!", "Order collected — enjoy your meal!")
    LaunchedEffect(uiState.pickupConfirmedAt) {
        if (uiState.pickupConfirmedAt != null) {
            snackbarHostState.showSnackbar(pickupDoneText)
            viewModel.consumePickupConfirmed()
        }
    }
    LaunchedEffect(uiState.reviewSentEvent) {
        if (uiState.reviewSentEvent) {
            snackbarHostState.showSnackbar(reviewSentText)
            viewModel.consumeReviewSent()
        }
    }

    // ── Данные для экранов ──
    val lang = LocalLang.current
    // Улицы филиалов для названий вида «Luma coffee на Желтоксан».
    LaunchedEffect(uiState.venues) { com.sarqyt.ui.screen.VenueStreets.update(uiState.venues) }
    val venueImages = remember(uiState.venues) {
        uiState.venues.filter { it.imageUrl.isNotBlank() }.associate { it.id to it.imageUrl }
    }
    // Каталог после фильтров шторки и плитки на главной. Поиск сужает
    // его ещё и строкой — но только пока открыт экран поиска.
    val catalog = remember(
        uiState.listings, uiState.selectedCategory, uiState.query, uiState.favourites,
        uiState.favouritesOnly, lang, catalogFilter, uiState.origin, quickFilter,
    ) {
        val base = catalogFilter.apply(uiState.visibleListings { category -> category.title(lang) }, uiState.origin)
        val quick = quickFilter
        if (quick == null) base else base.filter { quick.matches(it, uiState::isFavourite) }
    }
    val hasLocation = uiState.userLocation != null
    // Сколько штук позиции уже в корзине — для кнопки на карточках сетки.
    val cartQty: (com.sarqyt.model.Listing) -> Int = { listing -> uiState.cart.firstOrNull { it.listing.id == listing.id }?.qty ?: 0 }
    // Все заведения города, включая те, у кого сегодня боксов нет: их
    // показывает «Все» у подборки «Заведения рядом». На главной — первые 20.
    val allVenues = remember(uiState.venues, uiState.listings, uiState.origin, hasLocation) {
        val byVenue = uiState.listings.groupBy { it.merchantId }
        val venues = uiState.venues.map { venue ->
            val own = byVenue[venue.id].orEmpty()
            val live = own.filter { !it.soldOut }
            HomeVenue(
                id = venue.id,
                name = venue.name,
                logoUrl = venue.imageUrl,
                coverUrl = venue.imageUrl,
                category = venue.category,
                rating = venue.rating,
                reviewCount = venue.reviewCount,
                lat = venue.lat,
                lng = venue.lng,
                anyListing = live.firstOrNull() ?: own.firstOrNull() ?: venue.asProfile(),
                boxesLeft = live.sumOf { it.bagsLeft.coerceAtLeast(0) },
            )
        }
        // С боксами — первыми. Дальше ближние, а без геолокации — по
        // оценке: расстояние до центра города ничего не говорит.
        if (hasLocation) {
            nearbyAvailableFirst(venues, uiState.origin, { it.anyListing.copy(lat = it.lat, lng = it.lng) }, { it.boxesLeft > 0 })
        } else {
            venues.sortedWith(
                compareBy<HomeVenue> { it.boxesLeft <= 0 }
                    .thenByDescending { if (it.reviewCount > 0) it.rating else 0f }
                    .thenByDescending { it.reviewCount },
            )
        }
    }
    val homeVenues = remember(allVenues) { allVenues.take(20) }
    val searchVenues = remember(allVenues, uiState.query, lang) {
        val q = uiState.query.trim()
        if (q.isBlank()) allVenues
        else allVenues.filter { it.name.contains(q, ignoreCase = true) || it.category.title(lang).contains(q, ignoreCase = true) }
    }
    val address = uiState.userAddress ?: uiState.selectedCity.title()

    // Страница заведения въезжает справа поверх вкладок.
    val venueSlide = remember { Animatable(1f) }
    val slideScope = rememberCoroutineScope()
    var shownVenue by remember { mutableStateOf<com.sarqyt.model.Listing?>(null) }
    LaunchedEffect(uiState.selectedVenue) {
        val venue = uiState.selectedVenue
        if (venue != null) {
            if (shownVenue == null) venueSlide.snapTo(1f)
            shownVenue = venue
            venueSlide.animateTo(0f, tween(VENUE_SLIDE_MS, easing = FastOutSlowInEasing))
        } else if (shownVenue != null) {
            venueSlide.animateTo(1f, tween(VENUE_SLIDE_MS, easing = FastOutSlowInEasing))
            shownVenue = null
        }
    }

    val shareCartText = t("Смотри, что я нашёл в Sarqyt", "Sarqyt-тан не таптым, қара", "Look what I found on Sarqyt")
    val inviteText = t(
        "Спасаю еду со скидкой до 66% в Sarqyt — присоединяйся: https://sarqytapp.com",
        "Sarqyt-та тағамды 66%-ға дейін жеңілдікпен құтқарамын — қосыл: https://sarqytapp.com",
        "I rescue food at up to 66% off with Sarqyt — join me: https://sarqytapp.com",
    )
    val sortLabel = when (catalogFilter.sort) {
        CatalogSort.POPULAR -> t("Сортировка", "Сұрыптау", "Sort")
        CatalogSort.RATING -> t("По рейтингу", "Рейтингі", "Rating")
        CatalogSort.PRICE_ASC -> t("Дешевле", "Арзанырақ", "Cheapest")
        CatalogSort.PRICE_DESC -> t("Дороже", "Қымбатырақ", "Priciest")
        CatalogSort.DISTANCE -> t("Ближе", "Жақынырақ", "Nearest")
    }

    fun openSearch(sort: CatalogSort?, focus: Boolean, mode: SearchMode = SearchMode.ALL) {
        if (sort != null) catalogFilter = catalogFilter.copy(sort = sort)
        searchMode = mode
        searchAutoFocus = focus
        showSearch = true
    }
    fun closeSearch() {
        showSearch = false
        viewModel.setQuery("")
    }

    // Вкладку заказов открыли — перечитываем: статус мог смениться на
    // кассе, пока человек смотрел витрину. Раньше это делал свайп вниз
    // на старом экране заказов.
    LaunchedEffect(currentTab) {
        if (currentTab == Tab.ORDERS && !isGuest) viewModel.refreshOrders()
        // Новости — при каждом возвращении на главную: так пост из админки
        // доходит до уже запущенного приложения, как и обещает админка.
        if (currentTab == Tab.FEED) viewModel.loadNews()
    }
    if (uiState.phoneRequired) {
        PhoneRequiredDialog(
            initial = uiState.user.phone,
            onSave = viewModel::savePhoneAndRetry,
            onDismiss = viewModel::dismissPhoneRequired,
        )
    }

    Box(Modifier.fillMaxSize().background(Color.White)) {
        // Слои, закрытые целиком, не рисуем: вкладки под поиском или картой
        // и всё, что под полностью открытым заведением. Раньше главная со
        // всеми картинками и тенями рисовалась каждый кадр, хотя её не видно.
        val tabsCovered = showSearch || showMap
        val venueCovers = { shownVenue != null && venueSlide.value == 0f }
        Scaffold(
            modifier = Modifier
                .graphicsLayer {
                    if (shownVenue != null) translationX = -(1f - venueSlide.value) * size.width
                }
                .drawWithContent { if (!tabsCovered && !venueCovers()) drawContent() },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                SarqytBottomNav(
                    currentTab = currentTab,
                    orderCount = uiState.activeOrderCount,
                    cartCount = uiState.cartCount,
                    onTabSelect = { currentTab = it },
                )
            },
            containerColor = Color.White,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { innerPadding ->
            BoxWithConstraints(Modifier.padding(innerPadding).fillMaxSize()) {
                val readable = Modifier.widthIn(max = SarqytReadableWidth).fillMaxHeight().align(Alignment.TopCenter)
                when (currentTab) {
                    Tab.FEED -> HomeScreen(
                        cartQty = cartQty,
                        onAddToCart = { viewModel.addToCart(it) },
                        onOpenCart = { currentTab = Tab.CART },
                        isRefreshing = uiState.isLoading && uiState.listings.isNotEmpty(),
                        onRefresh = { viewModel.loadListings(); viewModel.loadComingSoon(); viewModel.loadNews() },
                        listings = catalog,
                        venueImages = venueImages,
                        venues = homeVenues,
                        news = uiState.news,
                        comingSoon = uiState.comingSoon,
                        origin = uiState.origin,
                        hasLocation = hasLocation,
                        address = address,
                        locating = uiState.locatingUser,
                        isLoading = uiState.isLoading,
                        quickFilter = quickFilter,
                        notifyOn = uiState.notificationsOn,
                        onAddressClick = { showCitySheet = true },
                        onSearchClick = { openSearch(null, focus = true) },
                        onQuickFilter = { quickFilter = it },
                        onListingClick = { viewModel.selectListing(it) },
                        onSeeAll = { section ->
                            // «Заведения рядом → Все» — список заведений, а не
                            // боксов: вечером боксов может не быть ни у кого.
                            if (section == HomeSection.NEARBY) {
                                openSearch(CatalogSort.DISTANCE, focus = false, mode = SearchMode.VENUES)
                            } else {
                                openSearch(CatalogSort.POPULAR, focus = false)
                            }
                        },
                        onVenueClick = { viewModel.openVenue(it) },
                        onMapClick = { showMap = true },
                        onNotify = { viewModel.setNotificationsEnabled(true) },
                    )
                    Tab.ORDERS -> MyOrdersScreen(
                        orders = uiState.orders,
                        venueImages = venueImages,
                        isGuest = isGuest,
                        reviewsByOrder = uiState.reviewsByOrder,
                        onSignIn = { viewModel.promptAuth(AuthPrompt.TICKETS) },
                        onOpen = { openOrderId = it.id },
                        onRepeat = { order ->
                            val current = uiState.listings.firstOrNull { it.id == order.listing.id && !it.soldOut }
                                ?: uiState.listings.firstOrNull { it.venueKey == order.listing.venueKey && !it.soldOut }
                            if (current != null) {
                                viewModel.addToCart(current)
                                currentTab = Tab.CART
                            } else {
                                currentTab = Tab.FEED
                                openSearch(null, focus = false)
                                viewModel.setQuery(order.listing.name)
                            }
                        },
                        onReview = viewModel::startReview,
                        onBrowse = { currentTab = Tab.FEED },
                        modifier = readable,
                    )
                    Tab.CART -> CartScreen(
                        lines = uiState.cart,
                        total = uiState.cartTotal,
                        venueImages = venueImages,
                        onSetQty = viewModel::setCartQty,
                        onClear = viewModel::clearCart,
                        onShare = {
                            val lines = uiState.cart.joinToString("\n") { "• ${it.listing.title.ifBlank { it.listing.name }} — ${it.listing.name}" }
                            shareText("$shareCartText:\n$lines\nhttps://sarqytapp.com")
                        },
                        onOpenListing = { viewModel.selectListing(it) },
                        onCheckout = {
                            if (isGuest) {
                                returnToCheckoutAfterAuth = true
                                viewModel.promptAuth(AuthPrompt.ORDER)
                            } else {
                                showCheckout = true
                            }
                        },
                        onBrowse = { currentTab = Tab.FEED },
                        modifier = readable,
                    )
                    Tab.PROFILE -> AccountScreen(
                        user = uiState.user,
                        isGuest = isGuest,
                        orders = uiState.orders,
                        totalSavedMoney = uiState.totalSavedMoney,
                        language = uiState.language,
                        selectedCity = uiState.selectedCity,
                        notificationsEnabled = uiState.notificationsOn,
                        newBoxPushEnabled = uiState.newBoxPushEnabled,
                        biometricAvailable = BiometricAuth.kind() != BiometricKind.NONE,
                        biometricEnabled = uiState.biometricEnabled,
                        biometricLabel = when (BiometricAuth.kind()) {
                            BiometricKind.FACE -> "Face ID"
                            BiometricKind.FINGERPRINT -> "Touch ID"
                            else -> t("биометрии", "биометрия", "biometrics")
                        },
                        supportUnread = uiState.supportUnread,
                        updateAvailable = uiState.availableUpdate != null,
                        onUpdate = viewModel::showUpdate,
                        onSignIn = { viewModel.promptAuth(AuthPrompt.PROFILE) },
                        onSaveProfile = viewModel::updateProfile,
                        onNotificationsChange = viewModel::setNotificationsEnabled,
                        onNewBoxPushChange = viewModel::setNewBoxPushEnabled,
                        onBiometricChange = viewModel::setBiometricEnabled,
                        onLanguageChange = viewModel::setLanguage,
                        onCityClick = { showCitySheet = true },
                        onOpenSupport = { if (viewModel.openSupport()) showSupport = true },
                        onOpenSessions = {
                            viewModel.loadSessions()
                            showSessionsSheet = true
                        },
                        onInvite = { shareText(inviteText) },
                        onLogout = {
                            currentTab = Tab.FEED
                            viewModel.logout()
                        },
                        onDeleteAccount = {
                            currentTab = Tab.FEED
                            viewModel.deleteAccount()
                        },
                        modifier = readable,
                    )
                }
                // Про связь говорим только тогда, когда её нет.
                ConnectionBanner(uiState.connectionStatus)
                // Окно оплаты свернули, а платёж ещё ждёт денег — плашка
                // возвращает к нему: там номер для счёта и отмена.
                if (uiState.paymentFlow == PaymentFlow.IDLE && (uiState.awaitingPayment || uiState.pendingInvoice != null || uiState.checkout != null)) {
                    PendingPaymentPill(
                        onClick = viewModel::reopenPaymentStatus,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                    )
                }
            }
        }

        // ── Полноэкранные слои поверх вкладок ──
        // Слои, а не ранний выход из функции: шторки ниже (карточка товара,
        // оформление) должны открываться и над поиском, и над картой.
        // Поиск и карта остаются под страницей заведения и уезжают влево
        // вместе с ней. Раньше они скрывались, пока заведение открыто, и
        // на въезде и выезде под ним мелькала главная.
        val underVenue = Modifier
            .graphicsLayer {
                if (shownVenue != null) translationX = -(1f - venueSlide.value) * size.width
            }
            .drawWithContent { if (!venueCovers()) drawContent() }
        if (showSearch) {
            SarqytBackHandler(enabled = shownVenue == null) { closeSearch() }
            SearchScreen(
                query = uiState.query,
                onQueryChange = viewModel::setQuery,
                listings = catalog,
                venues = searchVenues,
                venueImages = venueImages,
                origin = uiState.origin,
                hasLocation = uiState.userLocation != null,
                mode = searchMode,
                onModeChange = { searchMode = it },
                filtersActive = catalogFilter.copy(sort = CatalogSort.POPULAR).isActive,
                onOpenFilters = { showFilters = true },
                onOpenSort = { showFilters = true },
                sortLabel = sortLabel,
                autoFocus = searchAutoFocus,
                onListingClick = { viewModel.selectListing(it) },
                onVenueClick = { viewModel.openVenue(it) },
                onClose = { closeSearch() },
                modifier = underVenue,
                cartQty = cartQty,
                onAddToCart = { viewModel.addToCart(it) },
                onOpenCart = {
                    closeSearch()
                    currentTab = Tab.CART
                },
            )
        }

        if (showMap) {
            SarqytBackHandler(enabled = shownVenue == null) { showMap = false }
            Box(underVenue.fillMaxSize().background(Color.White)) {
                MapScreen(listings = catalog, onListingClick = { viewModel.selectListing(it) })
                Box(
                    Modifier
                        .statusBarsPadding()
                        .padding(16.dp)
                        .size(40.dp)
                        .shadow(8.dp, RoundedCornerShape(10.dp))
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .clickable { showMap = false },
                    contentAlignment = Alignment.Center,
                ) {
                    SqChevron(rotation = -90f, tint = Sq.Ink)
                }
            }
        }

        shownVenue?.let { venue ->
            SarqytBackHandler(enabled = uiState.selectedVenue != null) { viewModel.closeVenue() }
            val venueListings = remember(uiState.listings, venue.venueKey) { uiState.venueListings(venue.venueKey) }
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationX = venueSlide.value * size.width }
                    .background(Color.White)
                    .swipeBackFromLeftEdge(venueSlide, slideScope, enabled = uiState.selectedVenue != null) {
                        viewModel.closeVenue()
                    },
                contentAlignment = Alignment.TopCenter,
            ) {
                VenueScreen(
                    venue = venue,
                    logoUrl = venueImages[venue.merchantId],
                    listings = venueListings,
                    origin = uiState.origin,
                    reviews = uiState.venueReviews,
                    isFavourite = uiState.isFavourite(venue),
                    isAlerted = uiState.isVenueAlerted(venue.venueKey),
                    onBack = viewModel::closeVenue,
                    onListingClick = { viewModel.selectListing(it) },
                    onToggleFavourite = { viewModel.toggleFavourite(venue) },
                    onAlertToggle = { viewModel.toggleVenueAlert(venue.venueKey) },
                    modifier = Modifier.fillMaxSize(),
                    cartQty = cartQty,
                    onAddToCart = { viewModel.addToCart(it) },
                    onOpenCart = {
                        viewModel.closeVenue()
                        currentTab = Tab.CART
                    },
                )
            }
        }

        openOrderId?.let { id ->
            val order = uiState.orders.firstOrNull { it.id == id }
            if (order == null) {
                LaunchedEffect(id) { openOrderId = null }
            } else {
                SarqytBackHandler { openOrderId = null }
                ActiveOrderScreen(
                    order = order,
                    venueImage = venueImages[order.listing.merchantId],
                    onBack = { openOrderId = null },
                    onSupport = { if (viewModel.openSupport()) showSupport = true },
                    onScanVenueQr = viewModel::scanPickupQr,
                )
            }
        }

        if (orderPlaced) {
            val goToOrders = {
                orderPlaced = false
                currentTab = Tab.ORDERS
            }
            SarqytBackHandler { goToOrders() }
            OrderPlacedScreen(
                orders = uiState.orders.filter { it.status == com.sarqyt.model.OrderStatus.ACTIVE },
                venueImages = venueImages,
                onClose = goToOrders,
                onOpenOrders = goToOrders,
            )
        }

        if (showSupport) {
            SarqytBackHandler {
                showSupport = false
                viewModel.closeSupport()
            }
            // Опрос переписки прекращается вместе с экраном.
            DisposableEffect(Unit) { onDispose { viewModel.closeSupport() } }
            Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.TopCenter) {
                SupportScreen(
                    thread = uiState.supportThread,
                    isLoading = uiState.supportLoading,
                    isSending = uiState.supportSending,
                    onSend = viewModel::sendSupportMessage,
                    onBack = {
                        showSupport = false
                        viewModel.closeSupport()
                    },
                    modifier = Modifier.widthIn(max = SarqytReadableWidth).fillMaxHeight(),
                )
            }
        }
    }

    // ── Шторки ──
    if (showFilters) {
        CatalogFilterSheet(
            value = catalogFilter,
            listings = uiState.visibleListings { it.title(uiState.language) },
            origin = uiState.origin,
            onApply = { catalogFilter = it; showFilters = false },
            onDismiss = { showFilters = false },
        )
    }

    // Карточка открыта, пока выбран товар: без промежуточного флага через
    // LaunchedEffect шторка начинает выезжать в том же кадре, что и касание.
    uiState.selectedListing?.let { listing ->
        val detailSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ItemSheet(
            listing = listing,
            venueImage = venueImages[listing.merchantId],
            inCart = uiState.cart.firstOrNull { it.listing.id == listing.id }?.qty ?: 0,
            sheetState = detailSheetState,
            onDismiss = {
                viewModel.selectListing(null)
            },
            onAddToCart = { quantity ->
                viewModel.selectListing(null)
                viewModel.addToCart(listing, quantity)
                // Добавили — показываем корзину: следующий шаг всё равно там.
                showSearch = false
                showMap = false
                viewModel.closeVenue()
                currentTab = Tab.CART
            },
            onOpenVenue = {
                viewModel.openVenue(listing)
                viewModel.selectListing(null)
            },
        )
    }

    if (showCheckout && uiState.cart.isNotEmpty()) {
        val checkoutSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        CheckoutSheet(
            lines = uiState.cart,
            venueImages = venueImages,
            checkout = uiState.checkout,
            demoMode = uiState.paymentsSimulated,
            sheetState = checkoutSheetState,
            onPay = viewModel::checkoutCart,
            onDismiss = { showCheckout = false },
        )
    }

    uiState.reviewTarget?.let { order ->
        val reviewSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ReviewBottomSheet(
            order = order,
            sending = uiState.reviewSending,
            photoUrl = uiState.reviewPhotoUrl,
            photoUploading = uiState.reviewPhotoUploading,
            onPickPhoto = viewModel::pickReviewPhoto,
            onDismiss = viewModel::dismissReview,
            onSubmit = viewModel::submitReview,
            sheetState = reviewSheetState,
        )
    }

    if (uiState.paymentFlow != PaymentFlow.IDLE) {
        PaymentStatusDialog(
            flow = uiState.paymentFlow,
            invoice = uiState.pendingInvoice,
            progress = uiState.checkout,
            cancelling = uiState.isPaymentLoading,
            onDismiss = viewModel::dismissPaymentStatus,
            onCancelPayment = viewModel::cancelPayment,
        )
    }

    if (showCitySheet) {
        val citySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        CityBottomSheet(
            selectedCity = uiState.selectedCity,
            sheetState = citySheetState,
            onUseLocation = { viewModel.locateNow(); showCitySheet = false },
            onCitySelect = { city ->
                viewModel.selectCity(city)
                showCitySheet = false
            },
            onDismiss = { showCitySheet = false },
        )
    }

    if (showSessionsSheet) {
        val sessionsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        SessionsBottomSheet(
            sessions = uiState.sessions,
            isLoading = uiState.isSessionsLoading,
            sheetState = sessionsSheetState,
            onDismiss = { showSessionsSheet = false },
            onRevoke = { id ->
                viewModel.revokeSession(id)
                showSessionsSheet = false
            },
        )
    }
}

@Composable
private fun PaymentStatusDialog(
    flow: PaymentFlow,
    /**
     * Счёт выставляет человек из заведения — тогда номер, на который он
     * придёт, показываем прямо здесь. Раньше он жил только на шторке
     * оплаты, а этот диалог её закрывал; при оформлении корзины шторки
     * нет вовсе, и номер было негде увидеть.
     */
    invoice: PendingInvoice?,
    /** Оформление корзины: какой бокс из скольких оплачивается сейчас. */
    progress: CheckoutProgress?,
    /** Идёт запрос отмены — кнопка не нажимается второй раз. */
    cancelling: Boolean,
    onDismiss: () -> Unit,
    onCancelPayment: () -> Unit,
) {
    val isSuccess = flow == PaymentFlow.SUCCESS
    Dialog(onDismissRequest = { if (!isSuccess) onDismiss() }) {
        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Color.White)
                .padding(horizontal = 28.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(82.dp).clip(CircleShape)
                    .background(Sq.Green.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                if (isSuccess) {
                    Icon(SqIcons.CheckCircle, null, tint = Sq.Green, modifier = Modifier.size(46.dp))
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(46.dp),
                        color = Sq.Green,
                        strokeWidth = 4.dp,
                    )
                    Icon(SqIcons.ConfirmationNumber, null, tint = Sq.Green, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                if (isSuccess) t("Заказ оплачен!", "Тапсырыс төленді!", "Payment complete!")
                else t("Проверяем оплату", "Төлемді тексеріп жатырмыз", "Checking your payment"),
                fontSize = 21.sp,
                fontWeight = SqMedium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    isSuccess -> t("Готовим детали заказа…", "Тапсырыс мәліметтерін дайындап жатырмыз…", "Preparing your order details…")
                    invoice != null -> t(
                        "Счёт придёт в приложение Kaspi.kz на номер ниже. Оплатите его — билет появится сам.",
                        "Шот төмендегі нөмірге Kaspi.kz қолданбасына келеді. Төлеңіз — билет өзі пайда болады.",
                        "The invoice will arrive in the Kaspi.kz app for the number below. Pay it and the ticket appears on its own.",
                    )
                    else -> t("Вернитесь сюда после Kaspi — билет появится автоматически.", "Kaspi-ден кейін осында оралыңыз — билет автоматты түрде пайда болады.", "Return here after Kaspi — your ticket will appear automatically.")
                },
                color = Sq.Muted,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            if (invoice != null && !isSuccess) {
                Spacer(Modifier.height(14.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(Sq.Shape)
                        .background(Sq.Field)
                        .padding(vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        invoice.phone,
                        fontSize = 20.sp,
                        fontWeight = SqMedium,
                    )
                    Text(
                        "${invoice.amount} ${invoice.currencySymbol}",
                        color = Sq.Muted,
                        fontSize = 14.sp,
                        fontWeight = SqMedium,
                    )
                }
            }
            if (progress != null && !isSuccess) {
                Spacer(Modifier.height(12.dp))
                Text(
                    t(
                        "Бокс ${progress.done + 1} из ${progress.total}",
                        "${progress.total} ішінен ${progress.done + 1}-бокс",
                        "Box ${progress.done + 1} of ${progress.total}",
                    ),
                    color = Sq.GreenText,
                    fontSize = 13.sp,
                    fontWeight = SqMedium,
                )
            }
            if (!isSuccess) {
                TextButton(onClick = onDismiss, modifier = Modifier.padding(top = 8.dp)) {
                    Text(t("Свернуть", "Жию", "Minimize"), color = Sq.Green, fontWeight = SqMedium)
                }
                // Передумал — бокс возвращается на витрину сразу, а не когда
                // истечёт срок QR. Свернуть и отменить — разные вещи:
                // свёрнутый платёж продолжает ждать оплату.
                TextButton(onClick = onCancelPayment, enabled = !cancelling) {
                    Text(
                        t("Отменить оплату", "Төлемнен бас тарту", "Cancel payment"),
                        color = Sq.Muted,
                        fontWeight = SqMedium,
                    )
                }
            }
        }
    }
}

enum class Tab(val icon: ImageVector) {
    FEED(SqUi.Home),
    ORDERS(SqUi.Orders),
    CART(SqUi.Basket),
    PROFILE(SqUi.User),
}

/** Подпись вкладки. Не в самом enum: перевод бывает только внутри composable. */
@Composable
@ReadOnlyComposable
private fun Tab.label(): String = when (this) {
    Tab.FEED -> t("Обзор", "Шолу", "Discover")
    Tab.ORDERS -> t("Заказы", "Тапсырыстар", "Orders")
    Tab.CART -> t("Корзина", "Себет", "Cart")
    Tab.PROFILE -> t("Профиль", "Профиль", "Profile")
}

/**
 * Нижняя навигация: плавающая белая «таблетка» с «линзой» в духе iOS 26.
 *
 * Выбранную вкладку отмечает мятная линза. Касание её приподнимает и
 * увеличивает (может выйти за края панели), зажал и ведёшь — линза едет
 * за пальцем, вкладка под ней окрашивается в зелёный, отпустил — линза
 * пружиной садится на ближайшую вкладку и открывает её. Настоящее стекло
 * с преломлением рисует только UIKit; здесь та же механика своими силами.
 *
 * Цвета плашек не анимируются: переход «мятный → прозрачный» шёл через
 * серый, и при переключении мигали серые пятна. Панель прижата к полоске
 * «домой». У корзины — число товаров, у заказов — точка, пока есть активный.
 */
@Composable
private fun SarqytBottomNav(
    currentTab: Tab,
    orderCount: Int,
    cartCount: Int,
    onTabSelect: (Tab) -> Unit,
) {
    val barShape = RoundedCornerShape(28.dp)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val inset = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    // На iPhone полоска «домой» занимает 34 dp; панели хватает половины.
    val bottom = if (inset > 0.dp) (inset - 16.dp).coerceAtLeast(6.dp) else 8.dp
    val tabs = Tab.entries
    val selectedIndex = tabs.indexOf(currentTab)
    val currentSelect by rememberUpdatedState(onTabSelect)
    val scope = rememberCoroutineScope()

    Box(
        Modifier
            .fillMaxWidth()
            .background(Color.White)
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottom),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(Modifier.widthIn(max = SarqytReadableWidth).fillMaxWidth()) {
            // Фон панели — отдельным слоем: линза поверх не обрезается его
            // скруглением и при нажатии выходит за края, как в iOS.
            Box(
                Modifier
                    .matchParentSize()
                    .shadow(16.dp, barShape, ambientColor = Sq.SoftShadow, spotColor = Sq.SoftShadow)
                    .clip(barShape)
                    .background(Color.White)
                    .border(1.dp, Sq.BarBorder, barShape),
            )
            val innerWidth = maxWidth - 12.dp
            val slot = innerWidth / tabs.size
            val slotPx = with(density) { slot.toPx() }
            val lens = remember { androidx.compose.animation.core.Animatable(selectedIndex * slotPx) }
            var pressed by remember { mutableStateOf(false) }
            val lift by androidx.compose.animation.core.animateFloatAsState(
                if (pressed) 1f else 0f,
                androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 600f),
                label = "lensLift",
            )
            // Вкладку переключили не пальцем (например, «В корзину») —
            // линза переезжает туда сама.
            LaunchedEffect(selectedIndex, slotPx) {
                if (!pressed) lens.animateTo(selectedIndex * slotPx, LensSpring)
            }
            // Какая вкладка сейчас под центром линзы — её и красим.
            val hovered = ((lens.value + slotPx / 2) / slotPx).toInt().coerceIn(0, tabs.lastIndex)
            LaunchedEffect(hovered) {
                if (pressed) haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
            }

            Box(
                Modifier
                    .padding(6.dp)
                    .fillMaxWidth()
                    .height(TabItemHeight)
                    .pointerInput(slotPx) {
                        val maxLeft = slotPx * (tabs.size - 1)
                        fun leftFor(x: Float) = (x - slotPx / 2).coerceIn(0f, maxLeft)
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            pressed = true
                            var lastX = down.position.x
                            scope.launch { lens.animateTo(leftFor(lastX), LensFollow) }
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                lastX = change.position.x
                                scope.launch { lens.snapTo(leftFor(lastX)) }
                                change.consume()
                            }
                            pressed = false
                            val index = (lastX / slotPx).toInt().coerceIn(0, tabs.lastIndex)
                            scope.launch { lens.animateTo(index * slotPx, LensSpring) }
                            currentSelect(tabs[index])
                        }
                    },
            ) {
                // Линза.
                Box(
                    Modifier
                        .offset { androidx.compose.ui.unit.IntOffset(lens.value.toInt(), 0) }
                        .width(slot)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = 1f + 0.16f * lift
                            scaleY = 1f + 0.22f * lift
                            translationY = -3.dp.toPx() * lift
                        }
                        .shadow((10 * lift).dp, RoundedCornerShape(22.dp), ambientColor = Sq.SoftShadow, spotColor = Sq.SoftShadow)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.35f + 0.4f * lift), Sq.Mint, Sq.Mint),
                            ),
                        )
                        .border(
                            1.dp,
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(Color.White, Sq.Green.copy(alpha = 0.12f + 0.18f * lift)),
                            ),
                            RoundedCornerShape(22.dp),
                        ),
                )
                Row(Modifier.fillMaxSize()) {
                    tabs.forEachIndexed { index, tab ->
                        val tint = if (index == hovered) Sq.GreenText else Sq.TabIdle
                        val label = tab.label()
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    val s = if (index == hovered) 1f + 0.08f * lift else 1f
                                    scaleX = s
                                    scaleY = s
                                }
                                .semantics(mergeDescendants = true) {
                                    role = androidx.compose.ui.semantics.Role.Tab
                                    selected = tab == currentTab
                                    onClick(label) { currentSelect(tab); true }
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                        ) {
                            BadgedBox(
                                badge = {
                                    when {
                                        tab == Tab.CART && cartCount > 0 -> Badge(containerColor = Sq.Green) {
                                            Text(cartCount.coerceAtMost(99).toString(), color = Color.White, fontSize = 10.sp)
                                        }
                                        tab == Tab.ORDERS && orderCount > 0 -> Badge(containerColor = Sq.Red)
                                    }
                                },
                            ) {
                                Icon(tab.icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                            }
                            // Вес шрифта одинаковый у всех: жирная подпись у
                            // выбранной вкладки меняла ширину, и текст прыгал.
                            Text(label, color = tint, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = SqMedium, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** Линза садится на вкладку с лёгким перелётом, как в iOS. */
private val LensSpring = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.62f, stiffness = 420f)

/** Линза догоняет палец при касании — быстро и без перелёта. */
private val LensFollow = androidx.compose.animation.core.spring<Float>(dampingRatio = 1f, stiffness = 1400f)

/**
 * Полоска о потерянной связи.
 *
 * Показывается только тогда, когда есть о чём сказать. Пока всё работает,
 * человеку не нужно сообщать, что всё работает: он это видит. А вот
 * пустая лента без объяснения выглядит как «еды рядом нет» — хотя дело
 * в сети.
 */
@Composable
private fun BoxScope.ConnectionBanner(status: ConnectionStatus) {
    if (status == ConnectionStatus.ONLINE) return

    val isDark = LocalDarkTheme.current
    val (dot, label) = when (status) {
        ConnectionStatus.LOADING -> Color(0xFFF59E0B) to t("Подключаемся…", "Қосылудамыз…", "Connecting…")
        else -> Color(0xFFEF4444) to t(
            "Нет соединения — показываем, что успели загрузить",
            "Байланыс жоқ — жүктелгенін көрсетіп тұрмыз",
            "No connection — showing what we already loaded",
        )
    }

    Row(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isDark) DarkBackgroundElevated else SlateCard)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dot))
        Text(
            label,
            color = if (isDark) DarkTextMuted else SlateTextMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** Высота вкладки и бегущей под ней плашки. */
private val TabItemHeight = 56.dp

/** Въезд и уезд страницы заведения. */
private const val VENUE_SLIDE_MS = 320

/**
 * Заставка покупательского приложения после редизайна: зелёное поле,
 * надпись «Sarqyt» и слоган — то же, что на приветствии, но без кота,
 * чтобы переход на приветствие и на главную был одинаково спокойным.
 */
@Composable
private fun BrandSplash() {
    Box(Modifier.fillMaxSize().background(Sq.Green), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                SqUi.Wordmark,
                contentDescription = "Sarqyt",
                tint = Color.White,
                modifier = Modifier.widthIn(max = 340.dp).fillMaxWidth(0.72f).aspectRatio(337f / 102f),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                t("Спасай еду. Экономь до 66%.", "Тағамды құтқар. 66%-ға дейін үнемде.", "Save food. Save up to 66%."),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = SqMedium,
            )
        }
    }
}


/** «Ждём оплату в Kaspi» — возвращает к свёрнутому окну оплаты. */
@Composable
private fun PendingPaymentPill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .shadow(8.dp, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .background(Sq.Ink)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
        Text(
            t("Ждём оплату в Kaspi · открыть", "Kaspi төлемін күтудеміз · ашу", "Waiting for Kaspi payment · open"),
            color = Color.White, fontSize = 14.sp, fontWeight = SqMedium,
        )
    }
}


/**
 * «Нужен номер телефона» — сервер отказал в оплате без него: запасной
 * способ оплаты, счёт Kaspi, выставляется на номер.
 */
@Composable
private fun PhoneRequiredDialog(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var digits by remember { mutableStateOf(com.sarqyt.ui.screen.kzNationalDigits(initial)) }
    val ready = digits.length == com.sarqyt.ui.screen.KZ_PHONE_DIGITS
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text(t("Нужен номер телефона", "Телефон нөмірі керек", "Phone number needed"), color = Sq.Ink, fontWeight = SqMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    t(
                        "На него придёт счёт в Kaspi.kz. После сохранения оплата продолжится сама.",
                        "Kaspi.kz шоты осы нөмірге келеді. Сақтағаннан кейін төлем өзі жалғасады.",
                        "The Kaspi.kz invoice is sent to it. Payment continues once you save.",
                    ),
                    color = Sq.Muted, fontSize = 14.sp, lineHeight = 20.sp,
                )
                com.sarqyt.ui.screen.KzPhoneField(digits, onDigits = { digits = it }, placeholder = "707 123 45 67")
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(com.sarqyt.ui.screen.kzPhone(digits)) }, enabled = ready) {
                Text(t("Сохранить и оплатить", "Сақтау және төлеу", "Save and pay"), color = if (ready) Sq.Green else Sq.Muted, fontWeight = SqMedium)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Отмена", "Бас тарту", "Cancel"), color = Sq.Ink) } },
    )
}
