package com.sarqyt.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import com.sarqyt.platform.BiometricAuth
import com.sarqyt.platform.BiometricKind
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import sarqyt.shared.generated.resources.Res
import sarqyt.shared.generated.resources.sarqyt_splash_art
import sarqyt.shared.generated.resources.sarqyt_splash_ipad_landscape
import sarqyt.shared.generated.resources.sarqyt_avatar_female
import sarqyt.shared.generated.resources.sarqyt_avatar_male

/**
 * Предельная ширина «читаемой» колонки.
 *
 * На iPad — особенно в горизонтальной ориентации — окно шире, чем нужно
 * тексту и карточкам: растянутая на всю ширину лента читается как ошибка
 * вёрстки. Ленту, шапку и нижнюю навигацию держим на одной и той же
 * ширине, иначе логотип уезжает в угол экрана, а колонка стоит по центру.
 */
private val SarqytReadableWidth = 760.dp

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
    var minimumSplashElapsed by remember { mutableStateOf(false) }
    var splashVisible by remember { mutableStateOf(true) }
    var splashFinished by remember { mutableStateOf(false) }
    val biometricScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        delay(1_600)
        minimumSplashElapsed = true
    }

    LaunchedEffect(uiState.isRestoring, minimumSplashElapsed) {
        if (!uiState.isRestoring && minimumSplashElapsed) {
            splashVisible = false
            delay(450)
            splashFinished = true
        }
    }

    // Проверяем только восстановленную при запуске настройку. Если человек
    // включает Face ID в профиле, подтверждение уже выполнено там и второй
    // системный диалог поверх первого не нужен.
    LaunchedEffect(splashFinished) {
        if (splashFinished) {
            biometricUnlocked = !uiState.biometricEnabled ||
                BiometricAuth.authenticate("Разблокируйте Sarqyt и ваши билеты")
        }
    }

    val darkTheme = when (uiState.themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    // Язык раздаётся всему дереву отсюда: строка сама решает, на каком
    // языке ей показаться, и прокидывать его через каждый экран не нужно.
    SarqytTheme(darkTheme = darkTheme) {
        CompositionLocalProvider(LocalLang provides uiState.language) {
        if (!splashFinished) {
            // Не строим тяжёлое дерево витрины под непрозрачной заставкой:
            // это заметно сокращает работу CPU/GPU на холодном старте обеих ОС.
            AnimatedVisibility(
                visible = splashVisible,
                modifier = Modifier.fillMaxSize(),
                enter = fadeIn(tween(500)) + scaleIn(
                    animationSpec = tween(850),
                    initialScale = 0.96f,
                ),
                exit = fadeOut(tween(450)) + scaleOut(
                    animationSpec = tween(450),
                    targetScale = 1.025f,
                ),
            ) {
                SplashScreen()
            }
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
                AppStage.ONBOARDING -> OnboardingScreen(
                    initialFirstName = uiState.user.firstName,
                    initialPhone = uiState.user.phone,
                    // Код блогера, который приложение уже узнало само:
                    // из ссылки или из Play. Есть — поле промокода
                    // не показывается, спрашивать нечего.
                    knownReferral = Referrals.pending.collectAsStateWithLifecycle().value?.code.orEmpty(),
                    onReferralCode = viewModel::submitReferralCode,
                    onComplete = viewModel::completeOnboarding,
                    onSkip = viewModel::skipOnboarding
                )
                // Гость и вошедший видят одно и то же приложение: разница
                // только в том, что часть действий попросит войти.
                AppStage.GUEST, AppStage.MAIN -> SarqytApp(viewModel)
            }

            uiState.authPrompt?.let { prompt ->
                AuthScreen(
                    isLoading = uiState.isAuthLoading,
                    codeSent = uiState.codeSent,
                    devCode = uiState.devCode,
                    errorMessage = uiState.errorMessage,
                    onRequestCode = viewModel::requestCode,
                    onVerify = viewModel::verifyCode,
                    onChangePhone = viewModel::resetCodeEntry,
                    reason = prompt.reasonText(),
                    onDismiss = viewModel::dismissAuthPrompt,
                )
            }

            }
            if (!uiState.storageNoticeAccepted) {
                StorageNoticeDialog(onAccept = viewModel::acceptStorageNotice)
            }
        }
        }
    }
}

@Composable
private fun SplashScreen() {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val artwork = if (maxWidth > maxHeight) {
            Res.drawable.sarqyt_splash_ipad_landscape
        } else {
            Res.drawable.sarqyt_splash_art
        }
        Image(
            painter = painterResource(artwork),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun BiometricLockScreen(onUnlock: () -> Unit) {
    Box(Modifier.fillMaxSize().sarqytBackground(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Box(Modifier.size(84.dp).clip(CircleShape).background(SarqytGreen.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(SqIcons.Shield, contentDescription = null, tint = sarqytAccent(), modifier = Modifier.size(42.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text(t("Sarqyt защищён", "Sarqyt қорғалған", "Sarqyt is protected"), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(8.dp))
            Text(t("Подтвердите личность, чтобы открыть билеты", "Билеттерді ашу үшін жеке басыңызды растаңыз", "Verify your identity to open tickets"), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            Button(onClick = onUnlock, colors = ButtonDefaults.buttonColors(containerColor = SarqytGreen), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text(t("Разблокировать", "Құлыпты ашу", "Unlock"), color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Подпись «зачем вход» на экране входа. Одна строка на каждое действие, которое упирается в аккаунт. */
@Composable
@ReadOnlyComposable
private fun AuthPrompt.reasonText(): String = when (this) {
    AuthPrompt.ORDER -> t(
        "Чтобы забронировать бокс и получить билет, нужен аккаунт — просмотр витрины остаётся свободным.",
        "Боксты брондап, билет алу үшін аккаунт қажет — витринаны қарау еркін.",
        "An account is needed to reserve a box and get your ticket — browsing stays open.",
    )
    AuthPrompt.TICKETS -> t(
        "Билеты привязаны к аккаунту: войдите, чтобы увидеть свои заказы и коды выдачи.",
        "Билеттер аккаунтқа байланысты: тапсырыстар мен беру кодтарын көру үшін кіріңіз.",
        "Tickets belong to your account: sign in to see your orders and pickup codes.",
    )
    AuthPrompt.PROFILE -> t(
        "Войдите, чтобы синхронизировать заказы и статистику спасений.",
        "Тапсырыстар мен статистиканы синхрондау үшін кіріңіз.",
        "Sign in to sync your orders and savings stats.",
    )
}

@Composable
private fun StorageNoticeDialog(onAccept: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val isDark = LocalDarkTheme.current
    val card = if (isDark) DarkCard else Color(0xFFFFFEFA)
    val text = if (isDark) DarkText else Color(0xFF08251C)
    val muted = if (isDark) DarkTextMuted else Color(0xFF5E625F)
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
            Box(Modifier.size(58.dp).clip(CircleShape).background(SarqytGreen.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
                Icon(SqIcons.Shield, contentDescription = null, tint = SarqytGreen, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text(
                t(
                    "Ваши данные —\nпод защитой",
                    "Деректеріңіз\nқорғалған",
                    "Your data is\nprotected",
                ),
                color = text,
                fontSize = 27.sp,
                lineHeight = 33.sp,
                fontWeight = FontWeight.Medium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                t(
                    "Sarqyt хранит на устройстве только данные входа, настройки и билеты, чтобы приложение работало быстрее и сохраняло код выдачи без сети.",
                    "Sarqyt құрылғыда тек кіру деректерін, баптаулар мен билеттерді сақтайды, сондықтан қолданба жылдам жұмыс істеп, беру коды интернетсіз қолжетімді болады.",
                    "Sarqyt only stores sign-in data, settings and tickets on your device so the app stays fast and your pickup code works offline.",
                ),
                color = muted,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            PrivacyFeature(SqIcons.Shield, t("Без рекламных трекеров", "Жарнамалық трекерлерсіз", "No advertising trackers"), text)
            PrivacyFeature(SqIcons.CheckCircle, t("Данные остаются на устройстве", "Деректер құрылғыда қалады", "Data stays on your device"), text)
            PrivacyFeature(SqIcons.ConfirmationNumber, t("Код выдачи доступен без сети", "Беру коды интернетсіз қолжетімді", "Pickup code works offline"), text)
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onAccept,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SarqytGreen),
            ) {
                Text(t("Понятно", "Түсінікті", "Got it"), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { uriHandler.openUri("https://sarqytapp.com/privacy") }) {
                Text(t("Политика конфиденциальности", "Құпиялық саясаты", "Privacy policy"), color = SarqytGreen)
            }
            }
        }
    }
}

@Composable
private fun PrivacyFeature(icon: ImageVector, label: String, textColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(18.dp))
            .border(1.dp, SarqytGreen.copy(alpha = 0.13f), RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = SarqytGreen, modifier = Modifier.size(22.dp))
        Text(label, color = textColor, fontSize = 14.sp, modifier = Modifier.padding(start = 14.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SarqytApp(viewModel: SarqytViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Пока приложение не на экране (человек ушёл платить в Kaspi или
    // свернул его), модель не опрашивает сервер об оплате. Вернулись —
    // спрашиваем сразу же, не дожидаясь очередного круга.
    LifecycleResumeEffect(viewModel) {
        viewModel.setAppActive(true)
        onPauseOrDispose { viewModel.setAppActive(false) }
    }

    // Гость видит всё, кроме того, что физически привязано к аккаунту:
    // билетов, оформления заказа и личных данных в профиле.
    val isGuest = uiState.isGuest

    var currentTab by remember { mutableStateOf(Tab.FEED) }
    var showProfile by remember { mutableStateOf(false) }
    var ticketToOpen by remember { mutableStateOf<String?>(null) }
    var paidOrderToAnnounce by remember { mutableStateOf<String?>(null) }

    // Sheet states
    var showDetailSheet by remember { mutableStateOf(false) }
    var showPaymentSheet by remember { mutableStateOf(false) }
    var showCitySheet by remember { mutableStateOf(false) }
    val detailSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val paymentSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val citySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showNotifications by remember { mutableStateOf(false) }
    val notificationsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCart by remember { mutableStateOf(false) }
    val cartSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val reviewSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Show detail when listing selected
    LaunchedEffect(uiState.selectedListing) {
        if (uiState.selectedListing != null) {
            showDetailSheet = true
            showPaymentSheet = false
        }
    }

    // Оплата подтвердилась — закрываем шторку и уводим к заказу с кодом
    // выдачи. Раньше это делалось сразу по нажатию «Оплатить», то есть
    // до того, как деньги дошли.
    LaunchedEffect(uiState.orderPlacedEvent) {
        uiState.orderPlacedEvent?.let { orderId ->
            showPaymentSheet = false
            showCart = false
            // Успех должен успеть считаться глазом, а не мелькнуть между
            // закрытием Kaspi и мгновенным переходом к QR билета.
            delay(1_250)
            currentTab = Tab.ORDERS
            ticketToOpen = orderId
            paidOrderToAnnounce = orderId
            viewModel.consumeOrderPlaced()
        }
    }

    // Оплата по ссылке: QR-платёж открывается в Kaspi, дальше человек
    // платит сам, а мы ждём подтверждения. Шторку при этом не закрываем —
    // в неё возвращаются из Kaspi, и на ней видно, что оплата ещё идёт.
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(uiState.checkoutUrlEvent) {
        uiState.checkoutUrlEvent?.let { url ->
            runCatching { uriHandler.openUri(url) }
            viewModel.checkoutUrlOpened()
        }
    }

    // Error snackbar
    val snackbarHostState = remember { SnackbarHostState() }
    val paymentConfirmedText = t(
        "Заказ оплачен — билет готов",
        "Тапсырыс төленді — билет дайын",
        "Order paid — your ticket is ready",
    )
    LaunchedEffect(paidOrderToAnnounce) {
        if (paidOrderToAnnounce != null) {
            snackbarHostState.showSnackbar(paymentConfirmedText)
            paidOrderToAnnounce = null
        }
    }
    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }
    val reviewSentText = t(
        "Спасибо! Отзыв опубликован",
        "Рахмет! Пікір жарияланды",
        "Thank you! Your review is published",
    )
    // Заказ закрылся сканированием — человек должен увидеть подтверждение
    // словами, а не только сменой статуса в билете, который он уже закрыл.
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

    if (showProfile) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { ProfileScreen(
            user = uiState.user,
            selectedCity = uiState.selectedCity,
            onCityClick = { showCitySheet = true },
            language = uiState.language,
            onLanguageChange = viewModel::setLanguage,
            orders = uiState.orders,
            totalSavedMoney = uiState.totalSavedMoney,
            totalSavedCo2 = uiState.totalSavedCo2,
            themeMode = uiState.themeMode,
            notificationsEnabled = uiState.notificationsEnabled,
            biometricEnabled = uiState.biometricEnabled,
            biometricAvailable = BiometricAuth.kind() != BiometricKind.NONE,
            biometricLabel = when (BiometricAuth.kind()) {
                BiometricKind.FACE -> "Face ID"
                BiometricKind.FINGERPRINT -> "Touch ID"
                else -> t("Биометрия", "Биометрия", "Biometrics")
            },
            onThemeModeChange = viewModel::setThemeMode,
            onNotificationsChange = viewModel::setNotificationsEnabled,
            onBiometricChange = viewModel::setBiometricEnabled,
            isGuest = isGuest,
            onSignIn = { viewModel.promptAuth(AuthPrompt.PROFILE) },
            onOpenOrders = {
                showProfile = false
                currentTab = Tab.ORDERS
            },
            onLogout = {
                showProfile = false
                viewModel.logout()
            },
            onDeleteAccount = {
                showProfile = false
                viewModel.deleteAccount()
            },
            onBack = { showProfile = false },
            modifier = Modifier.widthIn(max = SarqytReadableWidth).fillMaxHeight(),
        ) }
        // Шторка города живёт и здесь: выбор города переехал из шапки
        // в профиль, а профиль — отдельный экран, который выходит из
        // composable раньше, чем доходит очередь до шторок ниже.
        if (showCitySheet) {
            CityBottomSheet(
                selectedCity = uiState.selectedCity,
                sheetState = citySheetState,
                onCitySelect = { city ->
                    viewModel.selectCity(city)
                    showCitySheet = false
                },
                onDismiss = { showCitySheet = false },
            )
        }
        return
    }

    SarqytBackground {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            SarqytTopBar(
                user = uiState.user,
                unreadCount = uiState.activeOrderCount,
                // На вкладке билетов поля нет: искать там нечего — свои
                // заказы человек и так видит списком, а обещать поиск,
                // который ничего не меняет на экране, нельзя.
                showSearch = currentTab != Tab.ORDERS,
                query = uiState.query,
                onQueryChange = viewModel::setQuery,
                cartCount = uiState.cartCount,
                onCartClick = { showCart = true },
                onNotificationsClick = { showNotifications = true },
                onProfileClick = { showProfile = true }
            )
        },
        bottomBar = {
            SarqytBottomNav(
                currentTab = currentTab,
                orderCount = uiState.activeOrderCount,
                // Вкладка «Билеты» открывается и гостю: она сама объясняет,
                // что здесь появится, и предлагает войти кнопкой. Выталкивать
                // с вкладки экраном входа — грубее и читается как запрет.
                onTabSelect = { currentTab = it }
            )
        },
        // Фон рисуется под всем экраном, поэтому Scaffold своей заливки
        // не кладёт: иначе свечение оказалось бы под ней и не было видно.
        containerColor = Color.Transparent,
    ) { innerPadding ->
        BoxWithConstraints(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            val readable = Modifier.widthIn(max = SarqytReadableWidth).fillMaxHeight().align(Alignment.TopCenter)
            // Поиск сверху сужает и витрину, и карту: искать заведение и
            // видеть на карте все остальные — значит искать дважды.
            // Названия категорий берём на языке интерфейса, чтобы
            // «bakery» находило выпечку при включённом English.
            val lang = LocalLang.current
            val visibleListings = remember(
                uiState.listings,
                uiState.query,
                uiState.favourites,
                uiState.favouritesOnly,
                lang,
            ) {
                uiState.visibleListings { category -> category.title(lang) }
            }
            when (currentTab) {
                Tab.FEED -> FeedScreen(
                    listings = visibleListings,
                    news = uiState.news,
                    selectedCategory = uiState.selectedCategory,
                    query = uiState.query,
                    isLoading = uiState.isLoading,
                    origin = uiState.origin,
                    hasLocation = uiState.userLocation != null,
                    locating = uiState.locatingUser,
                    favourites = uiState.favourites,
                    favouritesOnly = uiState.favouritesOnly,
                    savedMoney = uiState.totalSavedMoney,
                    savedCo2 = uiState.totalSavedCo2,
                    onCategorySelect = viewModel::selectCategory,
                    onListingClick = { viewModel.selectListing(it) },
                    onToggleFavourite = viewModel::toggleFavourite,
                    onToggleFavouritesOnly = { viewModel.setFavouritesOnly(!uiState.favouritesOnly) },
                    onUseLocation = viewModel::useMyLocation,
                    onAddToCart = {
                        viewModel.addToCart(it)
                        showCart = true
                    },
                    onMapClick = { currentTab = Tab.MAP },
                    onRetry = { viewModel.loadListings() },
                    modifier = readable,
                )
                Tab.MAP -> MapScreen(
                    listings = visibleListings,
                    onListingClick = { viewModel.selectListing(it) }
                )
                Tab.ORDERS -> OrdersScreen(
                    orders = uiState.orders,
                    onCancelOrder = viewModel::cancelOrder,
                    onScanPickupQr = viewModel::scanPickupQr,
                    onRefresh = viewModel::refreshOrders,
                    ticketToOpen = ticketToOpen,
                    onTicketOpened = { ticketToOpen = null },
                    isGuest = isGuest,
                    onSignIn = { viewModel.promptAuth(AuthPrompt.TICKETS) },
                    reviewsByOrder = uiState.reviewsByOrder,
                    onReview = viewModel::startReview,
                    modifier = readable,
                )
            }

            // Про связь говорим только тогда, когда её нет. Постоянная
            // надпись «на связи» сообщала ровно то, что человек и так
            // видит по работающему экрану, и занимала место в шапке.
            ConnectionBanner(uiState.connectionStatus)
        }
    }
    }

    if (showCart) {
        CartBottomSheet(
            lines = uiState.cart,
            total = uiState.cartTotal,
            checkout = uiState.checkout,
            sheetState = cartSheetState,
            onSetQty = viewModel::setCartQty,
            onRemove = viewModel::removeFromCart,
            onClear = viewModel::clearCart,
            onCheckout = {
                if (isGuest) viewModel.promptAuth(AuthPrompt.ORDER) else viewModel.checkoutCart()
            },
            onDismiss = { showCart = false },
        )
    }

    if (showNotifications) {
        NotificationsBottomSheet(
            orders = uiState.orders,
            notificationsEnabled = uiState.notificationsEnabled,
            sheetState = notificationsSheetState,
            onDismiss = { showNotifications = false },
            onOpenOrders = {
                showNotifications = false
                currentTab = Tab.ORDERS
            }
        )
    }

    if (uiState.paymentFlow != PaymentFlow.IDLE) {
        PaymentStatusDialog(
            flow = uiState.paymentFlow,
            invoice = uiState.pendingInvoice,
            progress = uiState.checkout,
            onDismiss = viewModel::dismissPaymentStatus,
        )
    }

    // Detail bottom sheet
    if (showDetailSheet && uiState.selectedListing != null) {
        DetailBottomSheet(
            listing = uiState.selectedListing!!,
            isFavourite = uiState.isFavourite(uiState.selectedListing!!),
            reviews = uiState.venueReviews,
            reviewsLoading = uiState.venueReviewsLoading,
            sheetState = detailSheetState,
            onDismiss = {
                showDetailSheet = false
                viewModel.selectListing(null)
            },
            onReserve = {
                showDetailSheet = false
                // Карточку и цену гость видит целиком; аккаунт нужен ровно
                // на шаг брони — дальше идут деньги и билет на конкретного человека.
                if (isGuest) viewModel.promptAuth(AuthPrompt.ORDER) else showPaymentSheet = true
            },
            onAddToCart = {
                val listing = uiState.selectedListing!!
                showDetailSheet = false
                viewModel.selectListing(null)
                viewModel.addToCart(listing)
                showCart = true
            },
            onToggleFavourite = { viewModel.toggleFavourite(uiState.selectedListing!!) },
            onReportReview = viewModel::reportReview,
        )
    }

    // Окно отзыва: открывается с карточки прошлого заказа и живёт
    // само по себе — витрина и оплата к нему отношения не имеют.
    uiState.reviewTarget?.let { order ->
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

    // Payment bottom sheet
    if (showPaymentSheet && uiState.selectedListing != null) {
        PaymentBottomSheet(
            listing = uiState.selectedListing!!,
            isLoading = uiState.isPaymentLoading,
            // Признак приходит с сервера: он решает, симулировать ли оплату,
            // а не клиент по наличию ссылки в своей сборке.
            demoMode = uiState.paymentsSimulated,
            pendingInvoice = uiState.pendingInvoice,
            sheetState = paymentSheetState,
            onPay = {
                // Резерв бокса, платёж и создание заказа целиком на сервере:
                // заказ появляется только после подтверждённой оплаты.
                //
                // Шторка здесь больше не закрывается: в ручном режиме
                // счёт выставляет человек, и закрыть экран сразу значило бы
                // спрятать номер, на который придёт счёт. Закроется сама,
                // когда сервер подтвердит оплату (orderPlacedEvent).
                viewModel.placeOrder(uiState.selectedListing!!.id)
            },
            onDismiss = {
                showPaymentSheet = false
                viewModel.dismissPendingInvoice()
                viewModel.selectListing(null)
            }
        )
    }

    // City bottom sheet
    if (showCitySheet) {
        CityBottomSheet(
            selectedCity = uiState.selectedCity,
            sheetState = citySheetState,
            onCitySelect = { city ->
                viewModel.selectCity(city)
                showCitySheet = false
            },
            onDismiss = { showCitySheet = false }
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
    onDismiss: () -> Unit,
) {
    val isSuccess = flow == PaymentFlow.SUCCESS
    Dialog(onDismissRequest = { if (!isSuccess) onDismiss() }) {
        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(if (LocalDarkTheme.current) DarkCard else Color(0xFFFFFEFA))
                .padding(horizontal = 28.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(82.dp).clip(CircleShape)
                    .background(SarqytGreen.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                if (isSuccess) {
                    Icon(SqIcons.CheckCircle, null, tint = SarqytGreen, modifier = Modifier.size(46.dp))
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(46.dp),
                        color = SarqytGreen,
                        strokeWidth = 4.dp,
                    )
                    Icon(SqIcons.ConfirmationNumber, null, tint = SarqytGreen, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                if (isSuccess) t("Заказ оплачен!", "Тапсырыс төленді!", "Payment complete!")
                else t("Проверяем оплату", "Төлемді тексеріп жатырмыз", "Checking your payment"),
                fontSize = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    isSuccess -> t("Открываем ваш билет…", "Билетіңізді ашып жатырмыз…", "Opening your ticket…")
                    invoice != null -> t(
                        "Счёт придёт в приложение Kaspi.kz на номер ниже. Оплатите его — билет появится сам.",
                        "Шот төмендегі нөмірге Kaspi.kz қолданбасына келеді. Төлеңіз — билет өзі пайда болады.",
                        "The invoice will arrive in the Kaspi.kz app for the number below. Pay it and the ticket appears on its own.",
                    )
                    else -> t("Вернитесь сюда после Kaspi — билет появится автоматически.", "Kaspi-ден кейін осында оралыңыз — билет автоматты түрде пайда болады.", "Return here after Kaspi — your ticket will appear automatically.")
                },
                color = if (LocalDarkTheme.current) DarkTextMuted else SlateTextMuted,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            if (invoice != null && !isSuccess) {
                Spacer(Modifier.height(14.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (LocalDarkTheme.current) DarkSurfaceAlt else SlateBackground)
                        .padding(vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        invoice.phone,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        "${invoice.amount} ${invoice.currencySymbol}",
                        color = if (LocalDarkTheme.current) DarkTextMuted else SlateTextMuted,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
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
                    color = sarqytAccent(),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (!isSuccess) {
                TextButton(onClick = onDismiss, modifier = Modifier.padding(top = 8.dp)) {
                    Text(t("Свернуть", "Жию", "Minimize"), color = SarqytGreen, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Шапка: знак слева, колокольчик и профиль справа.
 *
 * Города и надписи «на связи» здесь больше нет. Статус связи повторял
 * то, что человек и так видит по работающему экрану, а выбор города
 * переехал в профиль: его меняют раз в жизни, а место в шапке он занимал
 * постоянно — рядом со знаком, то есть на самом видном месте экрана.
 */
@Composable
private fun SarqytTopBar(
    user: UserProfile,
    /** Сколько заказов ждут человека: точка на колокольчике — про них. */
    unreadCount: Int,
    showSearch: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    cartCount: Int,
    onCartClick: () -> Unit,
    onNotificationsClick: () -> Unit,
    onProfileClick: () -> Unit
) {
    val isDark = LocalDarkTheme.current

    Surface(
        // Приподнятая подложка шапки — аналог `--sq-bg-elev` с сайта.
        // Полупрозрачный surface поверх тёмного фона давал грязный
        // серый, а не отделённую панель.
        color = if (isDark) DarkBackgroundElevated else SlateCard,
        shadowElevation = 0.dp
    ) {
        // Подложка шапки остаётся во всю ширину окна, а её содержимое
        // встаёт по центру ровно над колонкой ленты.
        Box(
            modifier = Modifier.fillMaxWidth().statusBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = SarqytReadableWidth)
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SarqytWordmark(fontSize = 25, subtitle = false)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            // Корзина. Счётчик показывается только когда в ней что-то
            // есть: ноль в кружке — сообщение ни о чём.
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (isDark) DarkSurfaceAlt else SlateBackground)
                    .clickable(onClick = onCartClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    SqIcons.ShoppingCart,
                    contentDescription = if (cartCount > 0) {
                        t("Корзина, боксов: $cartCount", "Себет, бокс саны: $cartCount", "Cart, $cartCount boxes")
                    } else {
                        t("Корзина", "Себет", "Cart")
                    },
                    tint = if (cartCount > 0) sarqytAccent() else if (isDark) DarkTextMuted else SlateTextMuted,
                    modifier = Modifier.size(20.dp)
                )
                if (cartCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 4.dp, end = 2.dp)
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(sarqytAccent()),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            cartCount.toString(),
                            color = Color(0xFF04140F),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    // Своя подложка, а не прозрачность: на #0E1A16 полупрозрачный
                    // outline давал грязное пятно вместо круглой кнопки.
                    .background(if (isDark) DarkSurfaceAlt else SlateBackground)
                    .clickable(onClick = onNotificationsClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    SqIcons.NotificationsNone,
                    contentDescription = if (unreadCount > 0) {
                        t("Уведомления, ждут заказов: $unreadCount", "Хабарламалар, күтудегі тапсырыс: $unreadCount", "Notifications, $unreadCount waiting")
                    } else {
                        t("Уведомления", "Хабарламалар", "Notifications")
                    },
                    tint = if (isDark) DarkTextMuted else SlateTextMuted,
                    modifier = Modifier.size(20.dp)
                )
                if (unreadCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 9.dp, end = 9.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(sarqytAccent())
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (isDark) DarkSurfaceAlt else SlateBackground)
                    .clickable(onClick = onProfileClick),
                contentAlignment = Alignment.Center
            ) {
                val avatar = when (user.gender) {
                    Gender.FEMALE -> Res.drawable.sarqyt_avatar_female
                    Gender.MALE -> Res.drawable.sarqyt_avatar_male
                    else -> null
                }
                if (avatar != null) {
                    Image(painterResource(avatar), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                } else if (user.firstName.isNotBlank()) {
                    Text(
                        user.firstName.take(1).uppercase(),
                        color = if (isDark) SarqytGreenBright else SarqytGreenDark,
                        fontWeight = FontWeight.Black,
                        fontSize = 16.sp
                    )
                } else {
                    Icon(
                        SqIcons.Person,
                        contentDescription = t("Профиль", "Профиль", "Profile"),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            }
        }

            if (showSearch) {
                SearchBar(
                    query = query,
                    onQueryChange = onQueryChange,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }
        }
    }
}

/**
 * Панель поиска в шапке — та же, что и на сайте: одно поле на всё, где
 * ищут глазами, — заведение, блюдо, улицу.
 *
 * Своё поле, а не `TextField` из Material: тому нужна метка и подчёркивание,
 * а здесь нужна таблетка ровно такой же формы, как круглые кнопки рядом.
 */
@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalDarkTheme.current
    val text = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val shape = RoundedCornerShape(26.dp)
    val keyboard = LocalSoftwareKeyboardController.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(if (isDark) DarkSurfaceAlt else SlateBackground)
            .border(1.dp, sarqytAccent().copy(alpha = if (query.isBlank()) 0.18f else 0.5f), shape)
            .padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            SqIcons.Search,
            contentDescription = null,
            tint = muted,
            modifier = Modifier.size(20.dp),
        )
        Box(
            modifier = Modifier.weight(1f).padding(start = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    t("Заведение, блюдо или улица", "Мекеме, тағам немесе көше", "Venue, dish or street"),
                    color = muted,
                    fontSize = 15.sp,
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = text, fontSize = 15.sp),
                cursorBrush = SolidColor(sarqytAccent()),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                // Искать по мере набора уже нечего — выдача обновляется на
                // каждую букву. Кнопка на клавиатуре просто убирает её
                // с экрана, чтобы стали видны найденные карточки.
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable {
                        onQueryChange("")
                        keyboard?.hide()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    SqIcons.Close,
                    contentDescription = t("Очистить поиск", "Іздеуді тазалау", "Clear search"),
                    tint = muted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

enum class Tab(val icon: ImageVector, val selectedIcon: ImageVector) {
    FEED(SqIcons.Store, SqIcons.Store),
    MAP(SqIcons.Map, SqIcons.Map),
    ORDERS(SqIcons.Receipt, SqIcons.Receipt)
}

/** Подпись вкладки. Не в самом enum: перевод бывает только внутри composable. */
@Composable
@ReadOnlyComposable
private fun Tab.label(): String = when (this) {
    Tab.FEED -> t("Витрина", "Витрина", "Storefront")
    Tab.MAP -> t("Карта", "Карта", "Map")
    Tab.ORDERS -> t("Билеты", "Билеттер", "Tickets")
}

@Composable
private fun SarqytBottomNav(
    currentTab: Tab,
    orderCount: Int,
    onTabSelect: (Tab) -> Unit
) {
    val isDark = LocalDarkTheme.current
    // Та же приподнятая подложка, что и у шапки: панель должна читаться
    // как отдельный слой над лентой, а не как её продолжение. Цвет лежит
    // на Surface во всю ширину, а сами вкладки — в колонке той же ширины,
    // что лента: на iPad в ландшафте три иконки иначе расходятся по краям
    // экрана и перестают читаться как одна панель.
    Surface(
        color = if (isDark) DarkBackgroundElevated else SlateCard,
        shadowElevation = 0.dp,
    ) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
    val side = ((maxWidth - SarqytReadableWidth) / 2).coerceAtLeast(0.dp)
    NavigationBar(
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        modifier = Modifier.navigationBarsPadding().padding(horizontal = side)
    ) {
        Tab.entries.forEach { tab ->
            val selected = tab == currentTab
            NavigationBarItem(
                selected = selected,
                onClick = { onTabSelect(tab) },
                icon = {
                    BadgedBox(
                        badge = {
                            if (tab == Tab.ORDERS && orderCount > 0) {
                                Badge(containerColor = Color(0xFFEF4444))
                            }
                        }
                    ) {
                        Icon(
                            if (selected) tab.selectedIcon else tab.icon,
                            contentDescription = tab.label(),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                },
                label = {
                    Text(tab.label(), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                },
                colors = NavigationBarItemDefaults.colors(
                    // Мятная плашка со светлой темы на ночном фоне светилась
                    // белым пятном. В тёмной теме подложка — приподнятая
                    // поверхность, а сам акцент светлее брендового.
                    selectedIconColor = if (isDark) SarqytGreenBright else SarqytGreenDark,
                    selectedTextColor = if (isDark) SarqytGreenBright else SarqytGreenDark,
                    unselectedIconColor = if (isDark) DarkTextMuted else SlateTextMuted,
                    unselectedTextColor = if (isDark) DarkTextMuted else SlateTextMuted,
                    indicatorColor = if (isDark) DarkSurfaceAlt else SarqytGreenExtraLight
                )
            )
        }
    }
    }
    }
}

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
