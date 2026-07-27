package com.sarqyt.android

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sarqyt.android.ui.screen.*
import com.sarqyt.android.ui.theme.*
import com.sarqyt.android.viewmodel.AppStage
import com.sarqyt.android.viewmodel.ConnectionStatus
import com.sarqyt.android.viewmodel.SarqytViewModel
import com.sarqyt.android.viewmodel.ThemeMode
import com.sarqyt.model.City
import com.sarqyt.model.UserProfile

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Держим splash на экране, пока из DataStore не поднимется сохранённая сессия,
        // иначе на долю секунды мелькает экран входа у уже залогиненного пользователя.
        val splash = installSplashScreen()
        var restoring = true
        splash.setKeepOnScreenCondition { restoring }

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: SarqytViewModel = viewModel(
                factory = SarqytViewModel.factory(applicationContext)
            )
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            restoring = uiState.isRestoring

            val darkTheme = when (uiState.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            SarqytTheme(darkTheme = darkTheme) {
                when (uiState.appStage) {
                    AppStage.AUTH -> AuthScreen(
                        isLoading = uiState.isAuthLoading,
                        onLogin = viewModel::login,
                        onRegister = viewModel::register,
                        onGoogleSignIn = viewModel::loginWithGoogle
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

    // Show detail when listing selected
    LaunchedEffect(uiState.selectedListing) {
        if (uiState.selectedListing != null) {
            showDetailSheet = true
            showPaymentSheet = false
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
                onCityClick = { showCitySheet = true },
                onProfileClick = { showProfile = true }
            )
        },
        bottomBar = {
            SarqytBottomNav(
                currentTab = currentTab,
                orderCount = uiState.orders.size,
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
                    onMarkPickedUp = viewModel::markOrderPickedUp,
                    onCancelOrder = viewModel::cancelOrder
                )
            }
        }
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
        val context = LocalContext.current
        val kaspiPayUrl = BuildConfig.KASPI_PAY_URL
        PaymentBottomSheet(
            listing = uiState.selectedListing!!,
            isLoading = uiState.isPaymentLoading,
            demoMode = kaspiPayUrl.isBlank(),
            sheetState = paymentSheetState,
            onPay = {
                // Мерчант настроен — уводим в Kaspi. Иначе бронируем без оплаты (демо).
                if (kaspiPayUrl.isNotBlank()) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(kaspiPayUrl)))
                    }
                }
                viewModel.placeOrder(uiState.selectedListing!!.id)
                showPaymentSheet = false
                currentTab = Tab.ORDERS
            },
            onDismiss = {
                showPaymentSheet = false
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
    onCityClick: () -> Unit,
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
        ConnectionStatus.ONLINE -> "демо-каталог"
        ConnectionStatus.LOADING -> "подключение..."
        ConnectionStatus.OFFLINE -> "нет соединения"
    }

    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "Sarqyt.",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 24.sp,
                    color = SarqytGreenDark
                )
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
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                    .clickable(onClick = onProfileClick),
                contentAlignment = Alignment.Center
            ) {
                if (user.firstName.isNotBlank()) {
                    Text(
                        user.firstName.take(1).uppercase(),
                        color = SarqytGreenDark,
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
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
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
                    selectedIconColor = SarqytGreenDark,
                    selectedTextColor = SarqytGreenDark,
                    unselectedIconColor = SlateTextMuted,
                    unselectedTextColor = SlateTextMuted,
                    indicatorColor = SarqytGreenExtraLight
                )
            )
        }
    }
}
