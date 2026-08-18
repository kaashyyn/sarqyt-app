package com.sarqyt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sarqyt.ui.screen.*
import com.sarqyt.ui.theme.*
import com.sarqyt.viewmodel.AppStage
import com.sarqyt.viewmodel.ConnectionStatus
import com.sarqyt.viewmodel.SarqytViewModel
import com.sarqyt.viewmodel.ThemeMode
import com.sarqyt.model.City
import com.sarqyt.model.UserProfile
import com.sarqyt.platform.rememberSarqytViewModel

/**
 * Корень приложения, общий для Android и iOS. Платформы отвечают только за то,
 * чтобы дать этому composable окно: Activity на Android, UIViewController на iOS.
 *
 * [onRestoringChange] сообщает хосту, поднялась ли сессия из хранилища — Android
 * держит на это время splash, иначе у залогиненного пользователя на долю секунды
 * мелькает экран входа.
 */
@Composable
fun SarqytRoot(onRestoringChange: (Boolean) -> Unit = {}) {
    val viewModel: SarqytViewModel = rememberSarqytViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.isRestoring) { onRestoringChange(uiState.isRestoring) }

    val darkTheme = when (uiState.themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    SarqytTheme(darkTheme = darkTheme) {
        when (uiState.appStage) {
            AppStage.AUTH -> AuthScreen(
                isLoading = uiState.isAuthLoading,
                codeSent = uiState.codeSent,
                devCode = uiState.devCode,
                onRequestCode = viewModel::requestCode,
                onVerify = viewModel::verifyCode,
                onChangePhone = viewModel::resetCodeEntry
            )
            AppStage.ONBOARDING -> OnboardingScreen(
                initialFirstName = uiState.user.firstName,
                onComplete = viewModel::completeOnboarding,
                onSkip = viewModel::skipOnboarding
            )
            AppStage.MAIN -> SarqytApp(viewModel)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SarqytApp(viewModel: SarqytViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(Tab.FEED) }
    var showProfile by remember { mutableStateOf(false) }

    // Sheet states
    var showDetailSheet by remember { mutableStateOf(false) }
    var showPaymentSheet by remember { mutableStateOf(false) }
    var showCitySheet by remember { mutableStateOf(false) }
    val detailSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val paymentSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val citySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showNotifications by remember { mutableStateOf(false) }
    val notificationsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
        if (uiState.orderPlacedEvent != null) {
            showPaymentSheet = false
            currentTab = Tab.ORDERS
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
    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }

    if (showProfile) {
        ProfileScreen(
            user = uiState.user,
            orders = uiState.orders,
            totalSavedMoney = uiState.totalSavedMoney,
            totalSavedCo2 = uiState.totalSavedCo2,
            themeMode = uiState.themeMode,
            notificationsEnabled = uiState.notificationsEnabled,
            onThemeModeChange = viewModel::setThemeMode,
            onNotificationsChange = viewModel::setNotificationsEnabled,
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
            onBack = { showProfile = false }
        )
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            SarqytTopBar(
                connectionStatus = uiState.connectionStatus,
                selectedCity = uiState.selectedCity,
                user = uiState.user,
                unreadCount = uiState.activeOrderCount,
                onCityClick = { showCitySheet = true },
                onNotificationsClick = { showNotifications = true },
                onProfileClick = { showProfile = true }
            )
        },
        bottomBar = {
            SarqytBottomNav(
                currentTab = currentTab,
                orderCount = uiState.activeOrderCount,
                onTabSelect = { currentTab = it }
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (currentTab) {
                Tab.FEED -> FeedScreen(
                    uiState = uiState,
                    onCategorySelect = viewModel::selectCategory,
                    onListingClick = { viewModel.selectListing(it) },
                    onRetry = viewModel::loadListings
                )
                Tab.MAP -> MapScreen(
                    listings = uiState.listings,
                    onListingClick = { viewModel.selectListing(it) }
                )
                Tab.ORDERS -> OrdersScreen(
                    orders = uiState.orders,
                    onCancelOrder = viewModel::cancelOrder,
                    onRefresh = viewModel::refreshOrders
                )
            }
        }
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

    // Detail bottom sheet
    if (showDetailSheet && uiState.selectedListing != null) {
        DetailBottomSheet(
            listing = uiState.selectedListing!!,
            sheetState = detailSheetState,
            onDismiss = {
                showDetailSheet = false
                viewModel.selectListing(null)
            },
            onReserve = {
                showDetailSheet = false
                showPaymentSheet = true
            }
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
private fun SarqytTopBar(
    connectionStatus: ConnectionStatus,
    selectedCity: City,
    user: UserProfile,
    /** Сколько заказов ждут человека: точка на колокольчике — про них. */
    unreadCount: Int,
    onCityClick: () -> Unit,
    onNotificationsClick: () -> Unit,
    onProfileClick: () -> Unit
) {
    val isDark = LocalDarkTheme.current
    val subtle = if (isDark) DarkTextLight else SlateTextLight

    val dotColor = when (connectionStatus) {
        ConnectionStatus.ONLINE -> SarqytGreen
        ConnectionStatus.LOADING -> Color(0xFFF59E0B)
        ConnectionStatus.OFFLINE -> Color(0xFFEF4444)
    }
    val statusLabel = when (connectionStatus) {
        ConnectionStatus.ONLINE -> "на связи"
        ConnectionStatus.LOADING -> "подключение…"
        ConnectionStatus.OFFLINE -> "нет соединения"
    }

    Surface(
        // Приподнятая подложка шапки — аналог `--sq-bg-elev` с сайта.
        // Полупрозрачный surface поверх тёмного фона давал грязный
        // серый, а не отделённую панель.
        color = if (isDark) DarkBackgroundElevated else SlateCard,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                SarqytWordmark(fontSize = 25, subtitle = false)
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onCityClick)
                ) {
                    Icon(Icons.Default.LocationOn, contentDescription = null, tint = SarqytGreen, modifier = Modifier.size(12.dp))
                    Text(selectedCity.name, color = subtle, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Выбрать город", tint = subtle, modifier = Modifier.size(12.dp))
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(statusLabel, color = subtle, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                    Icons.Default.NotificationsNone,
                    contentDescription = if (unreadCount > 0) {
                        "Уведомления, ждут заказов: $unreadCount"
                    } else {
                        "Уведомления"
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
                if (user.firstName.isNotBlank()) {
                    Text(
                        user.firstName.take(1).uppercase(),
                        color = if (isDark) SarqytGreenBright else SarqytGreenDark,
                        fontWeight = FontWeight.Black,
                        fontSize = 16.sp
                    )
                } else {
                    Icon(
                        Icons.Default.Person,
                        contentDescription = "Профиль",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            }
        }
    }
}

enum class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    FEED("Витрина", Icons.Default.Store, Icons.Default.Store),
    MAP("Карта", Icons.Default.Map, Icons.Default.Map),
    ORDERS("Билеты", Icons.Default.Receipt, Icons.Default.Receipt)
}

@Composable
private fun SarqytBottomNav(
    currentTab: Tab,
    orderCount: Int,
    onTabSelect: (Tab) -> Unit
) {
    val isDark = LocalDarkTheme.current
    NavigationBar(
        // Та же приподнятая подложка, что и у шапки: панель должна читаться
        // как отдельный слой над лентой, а не как её продолжение.
        containerColor = if (isDark) DarkBackgroundElevated else SlateCard,
        tonalElevation = 0.dp,
        modifier = Modifier.navigationBarsPadding()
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
                            contentDescription = tab.label,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                },
                label = {
                    Text(tab.label, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
