package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.theme.*
import com.sarqyt.viewmodel.ThemeMode
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.UserProfile

/**
 * Профиль пользователя (спроектирован с нуля, см. UIUX ТЗ §3.4):
 * аватар + имя, статистика спасений, история заказов, тема, уведомления, выход.
 */
@Composable
fun ProfileScreen(
    user: UserProfile,
    orders: List<Order>,
    totalSavedMoney: Int,
    totalSavedCo2: Float,
    themeMode: ThemeMode,
    notificationsEnabled: Boolean,
    onThemeModeChange: (ThemeMode) -> Unit,
    onNotificationsChange: (Boolean) -> Unit,
    onOpenOrders: () -> Unit,
    onLogout: () -> Unit,
    onDeleteAccount: () -> Unit,
    onBack: () -> Unit
) {
    val isDark = LocalDarkTheme.current
    val bg = if (isDark) DarkBackground else SlateBackground
    val surface = if (isDark) DarkCard else SlateCard
    val onBg = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder

    var showLogoutDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        // Хедер
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(surface)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = muted, modifier = Modifier.size(18.dp))
            }
            Text("Профиль", fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = onBg)
        }

        // Аватар + имя
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(surface)
                .border(1.dp, border, RoundedCornerShape(24.dp))
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(SarqytGreen, SarqytGreenDark))),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    user.firstName.take(1).ifBlank { "S" }.uppercase(),
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Black
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(user.displayName, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = onBg)
                if (user.phone.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Default.Phone, contentDescription = null, tint = subtle, modifier = Modifier.size(12.dp))
                        Text(user.phone, color = muted, fontSize = 13.sp)
                    }
                }
                if (user.age != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Default.Cake, contentDescription = null, tint = subtle, modifier = Modifier.size(12.dp))
                        Text("${user.age} лет", color = muted, fontSize = 13.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Эко-статистика
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("Сэкономлено", "${totalSavedMoney.formatTenge()} ₸", surface, border, onBg, subtle, Modifier.weight(1f))
            StatCard("CO₂ предотвращено", "${totalSavedCo2.formatOneDecimal()} кг", surface, border, onBg, subtle, Modifier.weight(1f))
        }

        Spacer(Modifier.height(24.dp))

        // История заказов
        SectionTitle("Заказы", muted)
        SettingsCard(surface, border) {
            val pastCount = orders.count { it.status != OrderStatus.ACTIVE }
            val activeCount = orders.count { it.status == OrderStatus.ACTIVE }
            SettingsRow(
                icon = Icons.Default.Receipt,
                title = "История заказов",
                subtitle = if (orders.isEmpty()) "Пока нет заказов"
                else "Активных: $activeCount · Завершённых: $pastCount",
                onBg = onBg, subtle = subtle,
                onClick = onOpenOrders
            )
        }

        Spacer(Modifier.height(24.dp))

        // Sarqyt App Plus: подписка ещё не запущена. Кнопки оплаты здесь сознательно нет —
        // платная подписка на функции внутри приложения потребует Google Play Billing.
        SectionTitle("Подписка", muted)
        SettingsCard(surface, border) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    Icons.Default.Star,
                    contentDescription = null,
                    tint = SarqytGreen,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sarqyt App Plus", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = onBg)
                    Text(
                        "Фиксированные пакеты и ранний доступ — скоро",
                        color = subtle,
                        fontSize = 12.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(SarqytGreen.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        "СКОРО",
                        color = SarqytGreenDark,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        // Тема
        SectionTitle("Тема оформления", muted)
        SettingsCard(surface, border) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    val active = mode == themeMode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (active) {
                                    if (isDark) SarqytGreenDarker.copy(alpha = 0.5f) else SarqytGreenExtraLight
                                } else Color.Transparent
                            )
                            .clickable { onThemeModeChange(mode) }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            mode.displayName,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) {
                                if (isDark) SarqytGreen else SarqytGreenDark
                            } else subtle
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        // Уведомления
        SectionTitle("Уведомления", muted)
        SettingsCard(surface, border) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.Notifications, contentDescription = null, tint = subtle, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Push-уведомления", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = onBg)
                    Text("Новые пакеты и статус заказов", color = subtle, fontSize = 12.sp)
                }
                Switch(
                    checked = notificationsEnabled,
                    onCheckedChange = onNotificationsChange,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = SarqytGreen,
                        checkedThumbColor = Color.White
                    )
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        // Выход
        SettingsCard(surface, border) {
            SettingsRow(
                icon = Icons.AutoMirrored.Filled.Logout,
                title = "Выйти из аккаунта",
                subtitle = null,
                onBg = Color(0xFFEF4444), subtle = subtle,
                iconTint = Color(0xFFEF4444),
                onClick = { showLogoutDialog = true }
            )
        }

        Spacer(Modifier.height(12.dp))

        // Удаление аккаунта: Google Play требует, чтобы это можно было
        // сделать из самого приложения, а не письмом в поддержку.
        SettingsCard(surface, border) {
            SettingsRow(
                icon = Icons.Filled.DeleteForever,
                title = "Удалить аккаунт",
                subtitle = "Профиль и данные будут стёрты без возможности восстановить",
                onBg = Color(0xFFEF4444), subtle = subtle,
                iconTint = Color(0xFFEF4444),
                onClick = { showDeleteDialog = true }
            )
        }

        Spacer(Modifier.navigationBarsPadding().height(24.dp))
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            containerColor = surface,
            title = { Text("Выйти из аккаунта?", fontWeight = FontWeight.Bold, color = onBg) },
            text = {
                Text(
                    "Заказы и статистика хранятся только на этом устройстве и будут удалены при выходе.",
                    color = muted
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showLogoutDialog = false
                    onLogout()
                }) {
                    Text("Выйти", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) {
                    Text("Отмена", color = muted)
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = surface,
            title = { Text("Удалить аккаунт?", fontWeight = FontWeight.Bold, color = onBg) },
            text = {
                Text(
                    "Имя, телефон и профиль будут удалены с сервера, а история заказов " +
                        "обезличена. Действие необратимо: восстановить аккаунт нельзя.",
                    color = muted
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    onDeleteAccount()
                }) {
                    Text("Удалить", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Отмена", color = muted)
                }
            }
        )
    }
}

// ── Вспомогательные компоненты ──

@Composable
private fun StatCard(
    label: String,
    value: String,
    surface: Color,
    border: Color,
    onBg: Color,
    subtle: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(surface)
            .border(1.dp, border, RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Text(label.uppercase(), color = subtle, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
        Spacer(Modifier.height(4.dp))
        Text(value, color = SarqytGreenDark, fontSize = 20.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun SectionTitle(text: String, color: Color) {
    Text(
        text.uppercase(),
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(bottom = 8.dp, start = 4.dp)
    )
}

@Composable
private fun SettingsCard(surface: Color, border: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(surface)
            .border(1.dp, border, RoundedCornerShape(20.dp)),
        content = content
    )
}

@Composable
private fun SettingsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String?,
    onBg: Color,
    subtle: Color,
    iconTint: Color = subtle,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = onBg)
            if (subtitle != null) {
                Text(subtitle, color = subtle, fontSize = 12.sp)
            }
        }
    }
}
