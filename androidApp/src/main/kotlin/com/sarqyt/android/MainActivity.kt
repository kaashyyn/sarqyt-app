package com.sarqyt.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sarqyt.android.ui.screen.*
import com.sarqyt.android.ui.theme.*
import com.sarqyt.android.viewmodel.ConnectionStatus
import com.sarqyt.android.viewmodel.SarqytViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SarqytTheme {
                SarqytApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SarqytApp() {
    val viewModel: SarqytViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(Tab.FEED) }

    // Sheet states
    var showDetailSheet by remember { mutableStateOf(false) }
    var showPaymentSheet by remember { mutableStateOf(false) }
    val detailSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val paymentSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            SarqytTopBar(
                connectionStatus = uiState.connectionStatus,
                hasOrders = uiState.orders.isNotEmpty()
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
                Tab.ORDERS -> OrdersScreen(orders = uiState.orders)
                Tab.PLUS -> SarqytPlusScreen(
                    onSubscribe = { /* TODO: handle subscription */ },
                    onDismiss = { currentTab = Tab.FEED }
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
        PaymentBottomSheet(
            listing = uiState.selectedListing!!,
            isLoading = uiState.isPaymentLoading,
            sheetState = paymentSheetState,
            onPay = {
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
}

@Composable
private fun SarqytTopBar(connectionStatus: ConnectionStatus, hasOrders: Boolean) {
    val dotColor = when (connectionStatus) {
        ConnectionStatus.ONLINE -> SarqytGreen
        ConnectionStatus.LOADING -> Color(0xFFF59E0B)
        ConnectionStatus.OFFLINE -> Color(0xFFEF4444)
    }
    val statusLabel = when (connectionStatus) {
        ConnectionStatus.ONLINE -> "GCP · PostgreSQL"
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
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.LocationOn, contentDescription = null, tint = SarqytGreen, modifier = Modifier.size(12.dp))
                    Text("Алматы, Центр", color = SlateTextLight, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(statusLabel, color = SlateTextLight, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Person, contentDescription = "Профиль", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
            }
        }
    }
}

enum class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    FEED("Витрина", Icons.Default.Store, Icons.Default.Store),
    MAP("Карта", Icons.Default.Map, Icons.Default.Map),
    ORDERS("Билеты", Icons.Default.Receipt, Icons.Default.Receipt),
    PLUS("Plus", Icons.Default.Star, Icons.Default.Star)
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
