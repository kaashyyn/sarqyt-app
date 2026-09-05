package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.theme.*
import com.sarqyt.viewmodel.ThemeMode
import com.sarqyt.model.City
import com.sarqyt.ui.i18n.Lang
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.i18n.title
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.UserProfile
import com.sarqyt.model.Gender
import com.sarqyt.platform.openUrl
import org.jetbrains.compose.resources.painterResource
import sarqyt.shared.generated.resources.Res
import sarqyt.shared.generated.resources.sarqyt_avatar_female
import sarqyt.shared.generated.resources.sarqyt_avatar_male

private const val PROFILE_SUPPORT_EMAIL_URL = "mailto:support@sarqytapp.com?subject=Sarqyt%20App%20support"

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
    biometricEnabled: Boolean,
    biometricLabel: String,
    biometricAvailable: Boolean,
    /** Город витрины. Переехал сюда из шапки: его меняют раз в жизни. */
    selectedCity: City,
    onCityClick: () -> Unit,
    /** Язык интерфейса: тремя кнопками, как и тема. */
    language: Lang,
    onLanguageChange: (Lang) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onNotificationsChange: (Boolean) -> Unit,
    onBiometricChange: (Boolean) -> Unit,
    onOpenOrders: () -> Unit,
    /** Открыть список устройств, на которых выполнен вход. */
    onOpenSessions: () -> Unit,
    onLogout: () -> Unit,
    onDeleteAccount: () -> Unit,
    onBack: () -> Unit,
    /**
     * Приложение открыто без входа. Настройки — город, язык, тема — остаются
     * доступны: они живут на устройстве и к аккаунту отношения не имеют.
     * Скрыто только то, чего у гостя нет: имя, статистика, заказы, выход
     * и удаление аккаунта.
     */
    isGuest: Boolean = false,
    onSignIn: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val onBg = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder

    var showLogoutDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .then(modifier)
            .fillMaxSize()
            // Тот же фон, что и на остальных экранах: профиль — не отдельное
            // приложение, и плоская заливка выдавала бы его переходом.
            .sarqytBackground()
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
                Icon(SqIcons.ArrowBack, contentDescription = t("Назад", "Артқа", "Back"), tint = muted, modifier = Modifier.size(18.dp))
            }
            Text(t("Профиль", "Профиль", "Profile"), fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = onBg)
        }

        if (isGuest) {
            // Карточка входа вместо аватара: она же объясняет, что именно
            // даёт аккаунт, а не просто требует его.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(surface)
                    .border(1.dp, border, RoundedCornerShape(24.dp))
                    .padding(20.dp),
            ) {
                Text(
                    t("Вы смотрите как гость", "Сіз қонақ ретінде қарап отырсыз", "You are browsing as a guest"),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 19.sp,
                    color = onBg,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    t(
                        "Витрина, карта и цены открыты без аккаунта. Он нужен только чтобы забронировать бокс и хранить билеты.",
                        "Витрина, карта және бағалар аккаунтсыз ашық. Аккаунт тек боксты брондап, билеттерді сақтау үшін керек.",
                        "The storefront, map and prices are open without an account. You only need one to reserve a box and keep your tickets.",
                    ),
                    color = muted,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onSignIn,
                    colors = ButtonDefaults.buttonColors(containerColor = SarqytGreen),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text(
                        t("Войти или создать аккаунт", "Кіру немесе аккаунт құру", "Sign in or create an account"),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        } else {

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
                val avatar = when (user.gender) {
                    Gender.FEMALE -> Res.drawable.sarqyt_avatar_female
                    Gender.MALE -> Res.drawable.sarqyt_avatar_male
                    else -> null
                }
                if (avatar != null) Image(painterResource(avatar), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Text(user.firstName.take(1).ifBlank { "S" }.uppercase(), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(user.displayName, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = onBg)
                if (user.phone.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(SqIcons.Phone, contentDescription = null, tint = subtle, modifier = Modifier.size(12.dp))
                        Text(user.phone, color = muted, fontSize = 13.sp)
                    }
                }
                if (user.age != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(SqIcons.Cake, contentDescription = null, tint = subtle, modifier = Modifier.size(12.dp))
                        Text(
                            t("${user.age} лет", "${user.age} жаста", "${user.age} years old"),
                            color = muted,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Эко-статистика
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(t("Сэкономлено", "Үнемделді", "Saved"), "${totalSavedMoney.formatTenge()} ₸", surface, border, onBg, subtle, Modifier.weight(1f))
            StatCard(
                t("CO₂ предотвращено", "CO₂ болдырмалды", "CO₂ prevented"),
                t(
                    "${totalSavedCo2.formatOneDecimal()} кг",
                    "${totalSavedCo2.formatOneDecimal()} кг",
                    "${totalSavedCo2.formatOneDecimal()} kg",
                ), surface, border, onBg, subtle, Modifier.weight(1f))
        }

        Spacer(Modifier.height(24.dp))

        // История заказов
        SectionTitle(t("Заказы", "Тапсырыстар", "Orders"), muted)
        SettingsCard(surface, border) {
            val pastCount = orders.count { it.status != OrderStatus.ACTIVE }
            val activeCount = orders.count { it.status == OrderStatus.ACTIVE }
            SettingsRow(
                icon = SqIcons.Receipt,
                title = t("История заказов", "Тапсырыс тарихы", "Order history"),
                subtitle = if (orders.isEmpty()) {
                    t("Пока нет заказов", "Әзірге тапсырыс жоқ", "No orders yet")
                } else {
                    t(
                        "Активных: $activeCount · Завершённых: $pastCount",
                        "Белсенді: $activeCount · Аяқталған: $pastCount",
                        "Active: $activeCount · Completed: $pastCount",
                    )
                },
                onBg = onBg, subtle = subtle,
                onClick = onOpenOrders
            )
        }

        Spacer(Modifier.height(24.dp))
        }

        // Sarqyt App Plus: подписка ещё не запущена. Кнопки оплаты здесь сознательно нет —
        // платная подписка на функции внутри приложения потребует Google Play Billing.
        SectionTitle(t("Подписка", "Жазылым", "Subscription"), muted)
        SettingsCard(surface, border) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    SqIcons.Star,
                    contentDescription = null,
                    tint = SarqytGreen,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sarqyt App Plus", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = onBg)
                    Text(
                        t(
                            "Фиксированные пакеты и ранний доступ — скоро",
                            "Тұрақты бокстар мен ерте қолжетімділік — жақында",
                            "Fixed boxes and early access — coming soon",
                        ),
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
                        t("СКОРО", "ЖАҚЫНДА", "SOON"),
                        color = sarqytAccent(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        // Город
        SectionTitle(t("Город", "Қала", "City"), muted)
        SettingsCard(surface, border) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onCityClick)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(SqIcons.LocationOn, contentDescription = null, tint = sarqytAccent(), modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(selectedCity.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = onBg)
                    Text(
                        t(
                            "Витрина показывает еду этого города",
                            "Витрина осы қаланың тағамын көрсетеді",
                            "The storefront shows food from this city",
                        ),
                        color = subtle,
                        fontSize = 12.sp,
                    )
                }
                Icon(SqIcons.KeyboardArrowRight, contentDescription = null, tint = muted, modifier = Modifier.size(20.dp))
            }
        }

        Spacer(Modifier.height(24.dp))

        // Язык
        SectionTitle(t("Язык", "Тіл", "Language"), muted)
        SettingsCard(surface, border) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Lang.entries.forEach { lang ->
                    val active = lang == language
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (active) {
                                    if (isDark) SarqytGreenDarker.copy(alpha = 0.5f) else SarqytGreenExtraLight
                                } else Color.Transparent,
                            )
                            .clickable { onLanguageChange(lang) }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Название языка всегда на нём самом: человек,
                        // открывший приложение на незнакомом языке, ищет
                        // глазами «Русский», а не перевод этого слова.
                        Text(
                            lang.title,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) sarqytAccent() else muted,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        // Тема
        SectionTitle(t("Тема оформления", "Безендіру тақырыбы", "Appearance"), muted)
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
                            mode.title(),
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) {
                                sarqytAccent()
                            } else subtle
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        // Уведомления
        SectionTitle(t("Уведомления", "Хабарламалар", "Notifications"), muted)
        SettingsCard(surface, border) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(SqIcons.Notifications, contentDescription = null, tint = subtle, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        t("Push-уведомления", "Push-хабарламалар", "Push notifications"),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = onBg,
                    )
                    Text(
                        t(
                            "Новые пакеты и статус заказов",
                            "Жаңа бокстар және тапсырыс күйі",
                            "New boxes and order updates",
                        ),
                        color = subtle,
                        fontSize = 12.sp,
                    )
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

        if (biometricAvailable && !isGuest) {
            SectionTitle(t("Безопасность", "Қауіпсіздік", "Security"), muted)
            SettingsCard(surface, border) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(SqIcons.Shield, contentDescription = null, tint = subtle, modifier = Modifier.size(20.dp))
                    Column(Modifier.weight(1f)) {
                        Text(biometricLabel, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = onBg)
                        Text(t("Защищать билеты при запуске", "Іске қосылғанда билеттерді қорғау", "Protect tickets when opening the app"), color = subtle, fontSize = 12.sp)
                    }
                    Switch(
                        checked = biometricEnabled,
                        onCheckedChange = onBiometricChange,
                        colors = SwitchDefaults.colors(checkedTrackColor = SarqytGreen, checkedThumbColor = Color.White),
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        SettingsCard(surface, border) {
            SettingsRow(
                icon = SqIcons.MailOutline,
                title = t("Связаться с поддержкой", "Қолдау қызметіне жазу", "Contact support"),
                subtitle = "support@sarqytapp.com",
                onBg = onBg,
                subtle = subtle,
                onClick = { openUrl(PROFILE_SUPPORT_EMAIL_URL) },
            )
        }

        Spacer(Modifier.height(24.dp))

        if (!isGuest) {
        // Устройства. Стоит перед выходом намеренно: человек, пришедший
        // сюда из-за потерянного телефона, первым делом видит способ
        // отключить именно его, а не «выйти везде».
        SettingsCard(surface, border) {
            SettingsRow(
                icon = SqIcons.PhoneIphone,
                title = t("Устройства", "Құрылғылар", "Devices"),
                subtitle = t(
                    "Где выполнен вход в аккаунт",
                    "Аккаунтқа қай жерде кірген",
                    "Where your account is signed in",
                ),
                onBg = onBg,
                subtle = subtle,
                onClick = onOpenSessions,
            )
        }

        Spacer(Modifier.height(12.dp))

        // Выход
        SettingsCard(surface, border) {
            SettingsRow(
                icon = SqIcons.Logout,
                title = t("Выйти из аккаунта", "Аккаунттан шығу", "Sign out"),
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
                icon = SqIcons.DeleteForever,
                title = t("Удалить аккаунт", "Аккаунтты жою", "Delete account"),
                subtitle = t(
                    "Профиль и данные будут стёрты без возможности восстановить",
                    "Профиль мен деректер қалпына келтірусіз өшіріледі",
                    "Your profile and data are erased with no way back",
                ),
                onBg = Color(0xFFEF4444), subtle = subtle,
                iconTint = Color(0xFFEF4444),
                onClick = { showDeleteDialog = true }
            )
        }
        }

        Spacer(Modifier.navigationBarsPadding().height(24.dp))
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            containerColor = surface,
            title = { Text(t("Выйти из аккаунта?", "Аккаунттан шығасыз ба?", "Sign out?"), fontWeight = FontWeight.Bold, color = onBg) },
            text = {
                Text(
                    t(
                        "Заказы и статистика хранятся только на этом устройстве и будут удалены при выходе.",
                        "Тапсырыстар мен статистика тек осы құрылғыда сақталады және шыққанда өшіріледі.",
                        "Orders and stats live only on this device and are removed when you sign out.",
                    ),
                    color = muted
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showLogoutDialog = false
                    onLogout()
                }) {
                    Text(t("Выйти", "Шығу", "Sign out"), color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) {
                    Text(t("Отмена", "Болдырмау", "Cancel"), color = muted)
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = surface,
            title = { Text(t("Удалить аккаунт?", "Аккаунтты жоясыз ба?", "Delete account?"), fontWeight = FontWeight.Bold, color = onBg) },
            text = {
                Text(
                    t(
                        "Имя, телефон и профиль будут удалены с сервера, а история заказов обезличена. " +
                            "Действие необратимо: восстановить аккаунт нельзя.",
                        "Аты, телефоны және профилі серверден өшіріледі, тапсырыс тарихы иесіздендіріледі. " +
                            "Әрекет қайтарылмайды: аккаунтты қалпына келтіру мүмкін емес.",
                        "Your name, phone and profile are deleted from the server and order history is anonymised. " +
                            "This cannot be undone.",
                    ),
                    color = muted
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    onDeleteAccount()
                }) {
                    Text(t("Удалить", "Жою", "Delete"), color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(t("Отмена", "Болдырмау", "Cancel"), color = muted)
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
        Text(value, color = sarqytAccent(), fontSize = 20.sp, fontWeight = FontWeight.Black)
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
