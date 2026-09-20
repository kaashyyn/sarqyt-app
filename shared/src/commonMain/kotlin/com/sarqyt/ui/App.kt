package com.sarqyt.ui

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
import com.sarqyt.platform.SarqytBackHandler
import com.sarqyt.platform.pickPhoto
import com.sarqyt.ui.screen.OrderConfirmedScreen
import com.sarqyt.ui.screen.NearbyVenue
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

    val darkTheme = when (uiState.themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> false
    }

    // Язык раздаётся всему дереву отсюда: строка сама решает, на каком
    // языке ей показаться, и прокидывать его через каждый экран не нужно.
    SarqytTheme(darkTheme = darkTheme) {
        CompositionLocalProvider(LocalLang provides uiState.language) {
        if (!splash.finished) {
            // Не строим тяжёлое дерево витрины под непрозрачной заставкой:
            // это заметно сокращает работу CPU/GPU на холодном старте обеих ОС.
            SarqytSplash(splash)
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
                // Вход приходит поверх работающего приложения, и «назад»
                // должен возвращать туда, откуда он позван. Обработчик
                // объявлен последним из полноэкранных слоёв, поэтому
                // перехватывает нажатие раньше вкладок и страницы заведения.
                SarqytBackHandler { viewModel.dismissAuthPrompt() }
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
        PrivacyFeature(SqIcons.CheckCircle, t("Данные остаются на устройстве", "Деректер құрылғыда қалады", "Data stays on your device"), text)
        PrivacyFeature(SqIcons.ConfirmationNumber, t("Код выдачи доступен без сети", "Беру коды интернетсіз қолжетімді", "Pickup code works offline"), text)
        Spacer(Modifier.height(14.dp))
        NoticeButton(t("Понятно", "Түсінікті", "Got it"), onAccept)
        TextButton(onClick = { uriHandler.openUri("https://sarqytapp.com/privacy") }) {
            Text(t("Политика конфиденциальности", "Құпиялық саясаты", "Privacy policy"), color = SarqytGreen)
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
                    Icon(icon, contentDescription = null, tint = SarqytGreen, modifier = Modifier.size(28.dp))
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
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = SarqytGreen),
    ) {
        Text(label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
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

    // Гость видит всё, кроме того, что физически привязано к аккаунту:
    // билетов, оформления заказа и личных данных в профиле.
    val isGuest = uiState.isGuest

    var currentTab by remember { mutableStateOf(Tab.FEED) }
    // С любой вкладки «назад» ведёт на витрину — она здесь главный экран.
    // На самой витрине обработчик выключен, и нажатие уходит системе:
    // свернуть приложение с главного экрана — ровно то, чего человек ждёт.
    SarqytBackHandler(enabled = currentTab != Tab.FEED) { currentTab = Tab.FEED }
    var showProfile by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    var catalogFilter by remember { mutableStateOf(CatalogFilter()) }
    // Чат с поддержкой — отдельный экран поверх профиля, как и сам профиль
    // поверх витрины: это разговор, и место в шторке ему мало.
    var showSupport by remember { mutableStateOf(false) }
    var ticketToOpen by remember { mutableStateOf<String?>(null) }
    // Оплаченный заказ, для которого показываем «Заказ оформлен!».
    var confirmedOrderId by remember { mutableStateOf<String?>(null) }
    var paidOrderToAnnounce by remember { mutableStateOf<String?>(null) }

    // Sheet states
    var showDetailSheet by remember { mutableStateOf(false) }
    var showPaymentSheet by remember { mutableStateOf(false) }
    var showCitySheet by remember { mutableStateOf(false) }
    var showSessionsSheet by remember { mutableStateOf(false) }
    val detailSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val paymentSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val citySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sessionsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showNotifications by remember { mutableStateOf(false) }
    val notificationsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCart by remember { mutableStateOf(false) }
    var returnToCartAfterAuth by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.authPrompt) {
        if (uiState.authPrompt == null && returnToCartAfterAuth) {
            showCart = true
            returnToCartAfterAuth = false
        }
    }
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
            confirmedOrderId = orderId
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

    confirmedOrderId?.let { orderId ->
        SarqytBackHandler { confirmedOrderId = null }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            OrderConfirmedScreen(
                orderId = orderId,
                order = uiState.orders.firstOrNull { it.id == orderId },
                onShowOnMap = {
                    uiState.orders.firstOrNull { it.id == orderId }?.listing?.let { listing ->
                        com.sarqyt.platform.openMap(listing.lat, listing.lng, listing.name)
                    }
                },
                onHome = { confirmedOrderId = null; currentTab = Tab.FEED },
                modifier = Modifier.widthIn(max = SarqytReadableWidth),
            )
        }
        return
    }

    if (showSupport) {
        SarqytBackHandler {
            showSupport = false
            viewModel.closeSupport()
        }
        // Опрос переписки прекращается вместе с экраном: держать его
        // открытым в фоне значит спрашивать сервер каждые пять секунд
        // ради чата, который никто не смотрит.
        DisposableEffect(Unit) { onDispose { viewModel.closeSupport() } }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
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
        return
    }

    if (showProfile) {
        SarqytBackHandler { showProfile = false }
        Scaffold(bottomBar = { SarqytBottomNav(Tab.PROFILE, uiState.activeOrderCount) { if (it != Tab.PROFILE) { showProfile = false; currentTab = it } } }, containerColor = MaterialTheme.colorScheme.background) { profilePadding ->
        Box(Modifier.padding(profilePadding).fillMaxSize(), contentAlignment = Alignment.TopCenter) { ProfileScreen(
            user = uiState.user,
            avatar = uiState.avatar,
            onPickAvatar = { pickPhoto(onResult = { bytes, _ -> viewModel.setAvatar(bytes) }) },
            onSaveProfile = viewModel::updateProfile,
            selectedCity = uiState.selectedCity,
            onCityClick = { showCitySheet = true },
            language = uiState.language,
            onLanguageChange = viewModel::setLanguage,
            orders = uiState.orders,
            totalSavedMoney = uiState.totalSavedMoney,
            totalSavedCo2 = uiState.totalSavedCo2,
            themeMode = uiState.themeMode,
            notificationsEnabled = uiState.notificationsOn,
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
            supportUnread = uiState.supportUnread,
            onOpenSupport = {
                // Гостю модель сама предложит вход и вернёт false —
                // открывать пустой чат, в котором некому ответить, нельзя.
                if (viewModel.openSupport()) {
                    showProfile = false
                    showSupport = true
                }
            },
            onOpenSessions = {
                // Грузим по открытию, а не на старте приложения: экран
                // смотрят редко, а запрос стоит как любой другой.
                viewModel.loadSessions()
                showSessionsSheet = true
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
        }
        // Шторка города живёт и здесь: выбор города переехал из шапки
        // в профиль, а профиль — отдельный экран, который выходит из
        // composable раньше, чем доходит очередь до шторок ниже.
        if (showCitySheet) {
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
        // Так же, как шторка города: профиль выходит из composable раньше,
        // чем доходит очередь до шторок ниже по файлу.
        if (showSessionsSheet) {
            SessionsBottomSheet(
                sessions = uiState.sessions,
                isLoading = uiState.isSessionsLoading,
                sheetState = sessionsSheetState,
                onDismiss = { showSessionsSheet = false },
                onRevoke = { id ->
                    viewModel.revokeSession(id)
                    // Отозвали текущую — ViewModel разлогинит, и профиль
                    // закроется сам. Шторку закрываем в любом случае:
                    // подтверждение уже получено, держать её незачем.
                    showSessionsSheet = false
                },
            )
        }
        return
    }

    // Страница заведения въезжает и уезжает, как слайд в презентации:
    // она сдвигает вкладки целиком, а не ложится поверх них. 0 — страница
    // на месте, 1 — за правым краем. Страница рисуется по [shownVenue],
    // а не по состоянию модели: после closeVenue её ещё надо довезти
    // до края, прежде чем убрать.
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

    SarqytBackground {
    Scaffold(
        modifier = Modifier.graphicsLayer {
            // Вкладки уходят влево, пока страница заведения въезжает справа.
            if (shownVenue != null) translationX = -(1f - venueSlide.value) * size.width
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            // У заказов в макете своя шапка «Мои заказы» — город и поиск там лишние.
            if (currentTab != Tab.ORDERS) SarqytTopBar(
                user = uiState.user,
                unreadCount = uiState.activeOrderCount + uiState.newBoxNotifications.size,
                // На вкладке билетов поля нет: искать там нечего — свои
                // заказы человек и так видит списком, а обещать поиск,
                // который ничего не меняет на экране, нельзя.
                showSearch = currentTab != Tab.ORDERS,
                cityName = uiState.selectedCity.title(),
                address = uiState.userAddress,
                locating = uiState.locatingUser,
                radiusKm = catalogFilter.radiusKm,
                onCityClick = { showCitySheet = true },
                onFilterClick = { showFilters = true },
                filterActive = catalogFilter.isActive,
                query = uiState.query,
                onQueryChange = viewModel::setQuery,
                cartCount = uiState.cartCount,
                onCartClick = { showCart = true },
                onNotificationsClick = { showNotifications = true },
                onProfileClick = { showProfile = true },
                updateAvailable = uiState.availableUpdate != null,
                onUpdateClick = viewModel::showUpdate,
            )
        },
        bottomBar = {
            SarqytBottomNav(
                // «Заведения» — часть «Обзора»: подсвечиваем его, а не пустоту.
                currentTab = if (currentTab == Tab.VENUES) Tab.FEED else currentTab,
                orderCount = uiState.activeOrderCount,
                // Вкладка «Билеты» открывается и гостю: она сама объясняет,
                // что здесь появится, и предлагает войти кнопкой. Выталкивать
                // с вкладки экраном входа — грубее и читается как запрет.
                onTabSelect = { if (it == Tab.PROFILE) showProfile = true else currentTab = it }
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
                uiState.selectedCategory,
                uiState.query,
                uiState.favourites,
                uiState.favouritesOnly,
                lang, catalogFilter, uiState.origin,
            ) {
                catalogFilter.apply(uiState.visibleListings { category -> category.title(lang) }, uiState.origin)
            }
            // Список приходит с сервера и правится в админке. Обещание
            // «скоро» сервер снимает сам, как только заведение одобрили
            // и оно приехало в каталог: иначе оно висело бы рядом
            // с собственной живой карточкой.
            val comingSoon = uiState.comingSoon
            when (currentTab) {
                Tab.FEED -> androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                    isRefreshing = uiState.isLoading,
                    // Обещания перечитываем вместе с витриной: строку могли
                    // снять в панели минуту назад, и держать её до
                    // перезапуска приложения незачем.
                    onRefresh = { viewModel.loadListings(); viewModel.loadComingSoon() },
                    modifier = readable,
                ) { FeedScreen(
                    listings = visibleListings,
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
                    onVenuesClick = { currentTab = Tab.VENUES },
                    radiusKm = catalogFilter.radiusKm,
                    nextRadiusKm = listOf(1, 3, 5, 10).firstOrNull { step -> step > (catalogFilter.radiusKm ?: Int.MAX_VALUE) },
                    onIncreaseRadius = {
                        val current = catalogFilter.radiusKm
                        catalogFilter = catalogFilter.copy(radiusKm = listOf(1, 3, 5, 10).firstOrNull { step -> current != null && step > current })
                    },
                    nearbyVenues = remember(uiState.venues, uiState.listings, uiState.origin) {
                        uiState.venues
                            .sortedBy { distanceKm(uiState.origin, it.asProfile()) }
                            .take(10)
                            .map { venue ->
                                val own = uiState.listings.filter { it.merchantId == venue.id }
                                NearbyVenue(venue, soldOut = own.none { !it.soldOut }, nextBoxAt = usualPickupStart(own))
                            }
                    },
                    onVenueClick = { viewModel.openVenue(it) },
                    comingSoon = comingSoon,
                    notifyOn = uiState.notificationsOn,
                    onNotify = { viewModel.setNotificationsEnabled(!uiState.notificationsOn) },
                    filtersActive = catalogFilter.isActive,
                    onShowVenues = { currentTab = Tab.VENUES },
                    modifier = Modifier.fillMaxSize(),
                ) }
                Tab.VENUES -> {
                    // Список собирается из той же выдачи, что видит витрина:
                    // выбранный город, категория и строка поиска действуют
                    // и здесь. Иначе поиск «пекарня» находил бы её на витрине
                    // и не находил на вкладке, которая как раз про заведения.
                    val venues = remember(uiState.venues, uiState.listings, uiState.query, uiState.selectedCategory, uiState.favourites, uiState.favouritesOnly, lang) {
                        val profiles = uiState.copy(listings = uiState.venues.map { it.asProfile() })
                            .visibleListings { category -> category.title(lang) }
                        if (uiState.venues.isEmpty()) VenueCard.from(visibleListings)
                        else VenueCard.fromProfiles(profiles, uiState.listings)
                    }
                    VenuesScreen(
                        venues = venues,
                        origin = uiState.origin,
                        comingSoon = comingSoon,
                        isLoading = uiState.isLoading,
                        favourites = uiState.favourites,
                        onVenueClick = { viewModel.openVenue(it) },
                        onToggleFavourite = viewModel::toggleFavourite,
                        onShowBoxes = { currentTab = Tab.FEED },
                        modifier = readable,
                    )
                }
                Tab.PROFILE -> Unit
                Tab.MAP -> MapScreen(
                    listings = visibleListings,
                    onListingClick = { viewModel.selectListing(it) }
                )
                Tab.ORDERS -> OrdersScreen(
                    orders = uiState.orders,
                    onBrowse = { currentTab = Tab.VENUES },
                    onSupport = { if (viewModel.openSupport()) showSupport = true },
                    onCart = { showCart = true },
                    cartCount = uiState.cartCount,
                    cart = uiState.cart,
                    onRepeat = { order ->
                        val current = uiState.listings.firstOrNull { it.id == order.listing.id && !it.soldOut }
                        if (current != null) { viewModel.addToCart(current); showCart = true }
                        else { currentTab = Tab.FEED; viewModel.setQuery(order.listing.name) }
                    },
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

    if (showFilters) {
        CatalogFilterSheet(
            value = catalogFilter,
            listings = uiState.visibleListings { it.title(uiState.language) },
            origin = uiState.origin,
            onApply = { catalogFilter = it; showFilters = false },
            onDismiss = { showFilters = false },
        )
    }

    // Страница заведения ложится поверх вкладок непрозрачным экраном.
    //
    // Именно поверх, а не вместо: шторки корзины, оплаты и карточки бокса
    // объявлены ниже по файлу, и вернуть их из composable раньше — как
    // сделано для профиля — значит оставить страницу без кнопки
    // «Забронировать», работающей до конца.
    shownVenue?.let { venue ->
        // Страница лежит поверх вкладок, и «назад» закрывает её, а не
        // приложение. Объявлена ниже обработчика вкладок, поэтому
        // перехватывает нажатие первой.
        SarqytBackHandler(enabled = uiState.selectedVenue != null) { viewModel.closeVenue() }
        val venueListings = remember(uiState.listings, venue.venueKey) {
            uiState.venueListings(venue.venueKey)
        }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = venueSlide.value * size.width }
                .sarqytBackground()
                // Тяга от левого края возвращает к списку — привычный
                // на iOS жест, которого у Compose-слоя своего нет.
                .swipeBackFromLeftEdge(venueSlide, slideScope, enabled = uiState.selectedVenue != null) {
                    viewModel.closeVenue()
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            VenueScreen(
                venue = venue,
                listings = venueListings,
                origin = uiState.origin,
                reviews = uiState.venueReviews,
                reviewsLoading = uiState.venueReviewsLoading,
                isFavourite = uiState.isFavourite(venue),
                isAlerted = uiState.isVenueAlerted(venue.venueKey),
                onBack = viewModel::closeVenue,
                onListingClick = { viewModel.selectListing(it) },
                onToggleFavourite = { viewModel.toggleFavourite(venue) },
                onAlertToggle = { viewModel.toggleVenueAlert(venue.venueKey) },
                onReportReview = viewModel::reportReview,
                reviewReports = uiState.reviewReports,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    if (showCart) {
        CartBottomSheet(
            lines = uiState.cart,
            total = uiState.cartTotal,
            checkout = uiState.checkout,
            sheetState = cartSheetState,
            demoMode = uiState.paymentsSimulated,
            onSetQty = viewModel::setCartQty,
            onRemove = viewModel::removeFromCart,
            onClear = viewModel::clearCart,
            onCheckout = {
                if (isGuest) {
                    showCart = false
                    returnToCartAfterAuth = true
                    viewModel.promptAuth(AuthPrompt.ORDER)
                } else viewModel.checkoutCart()
            },
            onDismiss = { showCart = false },
        )
    }

    if (showNotifications) {
        NotificationsBottomSheet(
            orders = uiState.orders,
            newBoxes = uiState.newBoxNotifications.filter { it.city == uiState.selectedCity.id && !it.isExpiredAt(com.sarqyt.platform.nowEpochSeconds()) },
            notificationsEnabled = uiState.notificationsOn,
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
            cancelling = uiState.isPaymentLoading,
            onDismiss = viewModel::dismissPaymentStatus,
            onCancelPayment = viewModel::cancelPayment,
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
            onAddToCart = { quantity ->
                val listing = uiState.selectedListing!!
                showDetailSheet = false
                viewModel.selectListing(null)
                viewModel.addToCart(listing, quantity)
                showCart = true
            },
            onToggleFavourite = { viewModel.toggleFavourite(uiState.selectedListing!!) },
            onOpenVenue = {
                // Шторка уходит, выбор бокса снимается: на странице заведения
                // этот бокс — одна строка списка среди прочих, и оставленный
                // выбор открыл бы шторку обратно поверх только что открытой
                // страницы. Вернуться в неё можно нажатием на ту же строку.
                showDetailSheet = false
                viewModel.openVenue(uiState.selectedListing!!)
                viewModel.selectListing(null)
            },
            onReportReview = viewModel::reportReview,
                reviewReports = uiState.reviewReports,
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
            onCancelPayment = viewModel::cancelPayment,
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
                onUseLocation = { viewModel.locateNow(); showCitySheet = false },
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
                    isSuccess -> t("Готовим детали заказа…", "Тапсырыс мәліметтерін дайындап жатырмыз…", "Preparing your order details…")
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
                // Передумал — бокс возвращается на витрину сразу, а не когда
                // истечёт срок QR. Свернуть и отменить — разные вещи:
                // свёрнутый платёж продолжает ждать оплату.
                TextButton(onClick = onCancelPayment, enabled = !cancelling) {
                    Text(
                        t("Отменить оплату", "Төлемнен бас тарту", "Cancel payment"),
                        color = if (LocalDarkTheme.current) DarkTextMuted else SlateTextMuted,
                        fontWeight = FontWeight.Bold,
                    )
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
    unreadCount: Int,
    showSearch: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    cartCount: Int,
    onCartClick: () -> Unit,
    onNotificationsClick: () -> Unit,
    onProfileClick: () -> Unit,
    updateAvailable: Boolean,
    onUpdateClick: () -> Unit,
    cityName: String,
    radiusKm: Int?,
    onCityClick: () -> Unit,
    onFilterClick: () -> Unit,
    filterActive: Boolean = false,
    /** Улица и дом, если геопозиция взята и платформа назвала адрес. */
    address: String? = null,
    /** Идёт поиск точки — подпись говорит об этом, а не молчит. */
    locating: Boolean = false,
) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxWidth().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = SarqytReadableWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = onCityClick).padding(vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(SqIcons.LocationOn, null, tint = sarqytAccent(), modifier = Modifier.size(18.dp))
                            Text(
                                if (address != null) "$cityName, $address" else cityName,
                                color = sarqytAccent(), fontWeight = FontWeight.Bold, fontSize = 14.sp,
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 6.dp).weight(1f, fill = false),
                            )
                            Text("⌄", color = sarqytAccent())
                        }
                        Text(if (locating) t("Определяем местоположение…", "Орналасқан жер анықталуда…", "Finding your location…") else if (radiusKm == null && address != null) t("Рядом с вами", "Сіздің жаныңызда", "Near you") else if (radiusKm == null) t("Выбрать местоположение", "Орналасқан жерді таңдау", "Choose location") else t("в радиусе $radiusKm км", "$radiusKm км радиуста", "within $radiusKm km"), fontSize = 11.sp, color = SlateTextMuted, modifier = Modifier.padding(start = 24.dp))
                    }
                    IconButton(onClick = onNotificationsClick) { BadgedBox(badge = { if (unreadCount > 0) Badge() }) { Icon(SqIcons.NotificationsNone, t("Уведомления", "Хабарламалар", "Notifications"), tint = SlateTextMuted, modifier = Modifier.size(20.dp)) } }
                    IconButton(onClick = onCartClick) { BadgedBox(badge = { if (cartCount > 0) Badge { Text(cartCount.toString()) } }) { Icon(SqIcons.ShoppingCart, t("Корзина", "Себет", "Cart"), tint = sarqytAccent(), modifier = Modifier.size(20.dp)) } }
                }
                if (showSearch) SearchBar(query, onQueryChange, onFilterClick = onFilterClick, filterActive = filterActive, modifier = Modifier.padding(top = 6.dp))
                if (updateAvailable) TextButton(onClick = onUpdateClick) { Text(t("Обновить приложение", "Қолданбаны жаңарту", "Update app")) }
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
    onFilterClick: () -> Unit,
    filterActive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalDarkTheme.current
    val text = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val shape = RoundedCornerShape(12.dp)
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
                    t("Поиск еды и заведений", "Тағам мен мекемелерді іздеу", "Search food and venues"),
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
        // Кнопка фильтров: векторная иконка вместо размытой картинки и лёгкое
        // сжатие при нажатии вместо круглой ряби Material во всю высоту поля.
        // Включённый фильтр видно по зелёной кнопке: иначе суженная выдача
        // выглядит как «боксов мало», и человек не догадывается, что сам её сузил.
        val filterInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val filterPressed by filterInteraction.collectIsPressedAsState()
        val filterScale by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (filterPressed) 0.88f else 1f,
            animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 600f),
            label = "filter-press",
        )
        val filterBg by androidx.compose.animation.animateColorAsState(
            targetValue = if (filterActive) SarqytGreenDark else Color.Transparent,
            label = "filter-bg",
        )
        Box(
            modifier = Modifier
                .size(36.dp)
                .graphicsLayer { scaleX = filterScale; scaleY = filterScale }
                .clip(RoundedCornerShape(10.dp))
                .background(filterBg)
                .clickable(interactionSource = filterInteraction, indication = null, onClick = onFilterClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                SqIcons.Tune,
                contentDescription = t("Фильтры", "Сүзгілер", "Filters"),
                tint = if (filterActive) Color.White else muted,
                modifier = Modifier.size(20.dp),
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
    FEED(SqIcons.Explore, SqIcons.Explore),
    // Заведения стоят между витриной и картой намеренно: это тот же город,
    // только сгруппированный по тем, кто спасает еду, а не по самой еде.
    VENUES(SqIcons.Storefront, SqIcons.Storefront),
    MAP(SqIcons.LocationOn, SqIcons.LocationOn),
    ORDERS(SqIcons.ShoppingBasket, SqIcons.ShoppingBasket),
    PROFILE(SqIcons.Person, SqIcons.Person)
}

/** Подпись вкладки. Не в самом enum: перевод бывает только внутри composable. */
@Composable
@ReadOnlyComposable
private fun Tab.label(): String = when (this) {
    Tab.FEED -> t("Обзор", "Шолу", "Discover")
    Tab.VENUES -> t("Заведения", "Мекемелер", "Venues")
    Tab.MAP -> t("Карты", "Карта", "Maps")
    Tab.ORDERS -> t("Заказы", "Тапсырыстар", "Orders")
    Tab.PROFILE -> t("Профиль", "Профиль", "Profile")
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
        // Системный отступ снизу даёт navigationBarsPadding(). Свои отступы
        // NavigationBar начиная с Compose 1.8 на iOS добавлял поверх, и меню
        // висело над полосой пустоты высотой в зону «домой».
        windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        modifier = Modifier.navigationBarsPadding().padding(horizontal = side)
    ) {
        listOf(Tab.FEED, Tab.ORDERS, Tab.MAP, Tab.PROFILE).forEach { tab ->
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
                    // В макете активная вкладка отмечена только цветом, без плашки.
                    indicatorColor = Color.Transparent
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

/** Въезд и уезд страницы заведения. */
private const val VENUE_SLIDE_MS = 320
