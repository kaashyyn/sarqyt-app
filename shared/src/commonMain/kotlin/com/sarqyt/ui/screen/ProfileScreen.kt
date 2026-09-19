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
import androidx.compose.ui.text.style.TextAlign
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
import com.sarqyt.platform.openUrl
import sarqyt.shared.generated.resources.Res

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
    /** Открыть чат с поддержкой. */
    onOpenSupport: () -> Unit,
    /** Сколько ответов поддержки человек ещё не читал: точка на строке. */
    supportUnread: Int = 0,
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
    /** Фото профиля с устройства и выбор нового по значку камеры. */
    avatar: ByteArray? = null,
    onPickAvatar: () -> Unit = {},
    /** Сохранить имя, фамилию и телефон. */
    onSaveProfile: (String, String, String) -> Unit = { _, _, _ -> },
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

    val accent = sarqytAccent()
    val danger = Color(0xFFEF4444)
    var showLanguageMenu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .then(modifier)
            .fillMaxSize()
            .background(if (isDark) DarkBackground else SlateBackground)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Text(
            t("Профиль", "Профиль", "Profile"),
            fontWeight = FontWeight.ExtraBold,
            fontSize = 20.sp,
            color = onBg,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 18.dp),
        )

        if (isGuest) {
            // Карточка входа вместо аватара: она же объясняет, что именно
            // даёт аккаунт, а не просто требует его.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(SarqytGreenExtraLight, SlateCard)))
                    .border(1.dp, border, RoundedCornerShape(24.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ProfileAvatar()
                Spacer(Modifier.height(14.dp))
                Text(
                    t("Вы смотрите как гость", "Сіз қонақ ретінде қарап отырсыз", "You are browsing as a guest"),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 19.sp,
                    color = onBg,
                    textAlign = TextAlign.Center,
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
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onSignIn,
                    colors = ButtonDefaults.buttonColors(containerColor = SarqytGreenDark),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text(
                        t("Войти или создать аккаунт", "Кіру немесе аккаунт құру", "Sign in or create an account"),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        } else {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                EditableAvatar(avatar = avatar, onPick = onPickAvatar)
                Spacer(Modifier.height(12.dp))
                Text(user.displayName, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = onBg, textAlign = TextAlign.Center)
                val contact = user.email.ifBlank { user.phone }
                if (contact.isNotBlank()) Text(contact, color = muted, fontSize = 15.sp)
            }
            Spacer(Modifier.height(18.dp))

            val picked = orders.count { it.status == OrderStatus.PICKED_UP }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(surface)
                    .border(1.dp, border, RoundedCornerShape(20.dp))
                    .padding(vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileStat(picked.toString(), t("спасённых боксов", "құтқарылған бокс", "boxes saved"), accent, muted, Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(36.dp).background(border))
                ProfileStat("${totalSavedMoney.formatTenge()} ₸", t("сэкономлено", "үнемделді", "saved"), accent, muted, Modifier.weight(1f))
            }

            ProfileSection(t("Мои данные", "Менің деректерім", "My details"), onBg)
            SettingsCard(surface, border) {
                ProfileRow(t("Имя", "Аты", "Name"), user.displayName.ifBlank { "—" }, onBg, muted, onClick = { editing = "name" })
                ProfileDivider(border)
                ProfileRow(t("Телефон", "Телефон", "Phone"), user.phone.ifBlank { "—" }, onBg, muted, onClick = { editing = "phone" })
                ProfileDivider(border)
                ProfileRow("Email", user.email.ifBlank { "—" }, onBg, muted)
            }
        }

        ProfileSection(t("Настройки", "Баптаулар", "Settings"), onBg)
        SettingsCard(surface, border) {
            ProfileSwitchRow(t("Уведомления", "Хабарламалар", "Notifications"), notificationsEnabled, onNotificationsChange, onBg)
            ProfileDivider(border)
            Box {
                ProfileRow(
                    title = t("Язык", "Тіл", "Language"),
                    // Название языка всегда на нём самом: человек, открывший
                    // приложение на незнакомом языке, ищет глазами «Русский».
                    subtitle = language.title,
                    onBg = onBg, muted = muted,
                    onClick = { showLanguageMenu = true },
                )
                DropdownMenu(
                    expanded = showLanguageMenu,
                    onDismissRequest = { showLanguageMenu = false },
                    containerColor = surface,
                ) {
                    Lang.entries.forEach { lang ->
                        DropdownMenuItem(
                            text = { Text(lang.title, color = if (lang == language) accent else onBg, fontWeight = if (lang == language) FontWeight.Bold else FontWeight.Medium) },
                            trailingIcon = { if (lang == language) Icon(SqIcons.Check, null, tint = accent, modifier = Modifier.size(18.dp)) },
                            onClick = { showLanguageMenu = false; onLanguageChange(lang) },
                        )
                    }
                }
            }
            ProfileDivider(border)
            ProfileRow(t("Город", "Қала", "City"), selectedCity.title(), onBg, muted, onClick = onCityClick)
            ProfileDivider(border)
            ProfileSwitchRow(
                t("Тёмная тема", "Қараңғы тақырып", "Dark theme"),
                themeMode == ThemeMode.DARK,
                { onThemeModeChange(if (it) ThemeMode.DARK else ThemeMode.LIGHT) },
                onBg,
            )
            if (biometricAvailable && !isGuest) {
                ProfileDivider(border)
                ProfileSwitchRow(biometricLabel, biometricEnabled, onBiometricChange, onBg)
            }
        }

        ProfileSection(t("Поддержка", "Қолдау", "Support"), onBg)
        SettingsCard(surface, border) {
            // Чат выше почты намеренно: в нём отвечают в тот же день и не надо
            // выходить из приложения.
            ProfileRow(
                title = t("Помощь", "Көмек", "Help"),
                subtitle = if (supportUnread > 0) t("Есть новый ответ", "Жаңа жауап бар", "New reply") else t("Чат с поддержкой", "Қолдау чаты", "Chat with support"),
                onBg = onBg, muted = muted,
                badge = if (supportUnread > 0) supportUnread.toString() else null,
                onClick = onOpenSupport,
            )
            ProfileDivider(border)
            ProfileRow(t("Написать на почту", "Поштаға жазу", "Email us"), "support@sarqytapp.com", onBg, muted, onClick = { openUrl(PROFILE_SUPPORT_EMAIL_URL) })
            ProfileDivider(border)
            ProfileRow(t("О приложении", "Қосымша туралы", "About the app"), "sarqytapp.com", onBg, muted, onClick = { openUrl("https://sarqytapp.com") })
            ProfileDivider(border)
            ProfileRow(t("Условия использования", "Пайдалану шарттары", "Terms of use"), null, onBg, muted, onClick = { openUrl("https://sarqytapp.com/legal") })
            if (!isGuest) {
                ProfileDivider(border)
                // Устройства рядом с выходом: человек с потерянным телефоном
                // первым делом ищет, как отключить именно его.
                ProfileRow(t("Устройства", "Құрылғылар", "Devices"), t("Где выполнен вход", "Қай жерде кірген", "Where you're signed in"), onBg, muted, onClick = onOpenSessions)
            }
        }

        if (!isGuest) {
            Spacer(Modifier.height(20.dp))
            // Выход и удаление — две карточки одного вида: оба действия про
            // аккаунт, и одно не должно выглядеть случайной ссылкой рядом с другим.
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(surface)
                    .border(1.dp, danger.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                    .clickable { showLogoutDialog = true }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(SqIcons.Logout, contentDescription = null, tint = danger, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(t("Выйти из аккаунта", "Аккаунттан шығу", "Sign out"), color = danger, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        t("Заказы и данные сохранятся — войдёте снова в любой момент", "Тапсырыстар сақталады — кез келген уақытта қайта кіресіз", "Your orders stay — sign back in any time"),
                        color = muted, fontSize = 12.sp,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            // Удаление аккаунта: Google Play и App Store требуют, чтобы это
            // можно было сделать из самого приложения, а не письмом.
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(surface)
                    .border(1.dp, danger.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                    .clickable { showDeleteDialog = true }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(SqIcons.DeleteForever, contentDescription = null, tint = danger, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(t("Удалить аккаунт", "Аккаунтты жою", "Delete account"), color = danger, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        t("Профиль и данные будут стёрты навсегда", "Профиль мен деректер біржола өшіріледі", "Your profile and data are erased for good"),
                        color = muted, fontSize = 12.sp,
                    )
                }
            }
        }

        Spacer(Modifier.navigationBarsPadding().height(24.dp))
    }

    editing?.let { field ->
        var first by remember(field) { mutableStateOf(user.firstName) }
        var last by remember(field) { mutableStateOf(user.lastName) }
        var phone by remember(field) { mutableStateOf(user.phone) }
        AlertDialog(
            onDismissRequest = { editing = null },
            containerColor = surface,
            title = {
                Text(
                    if (field == "name") t("Имя", "Аты", "Name") else t("Телефон", "Телефон", "Phone"),
                    fontWeight = FontWeight.Bold, color = onBg,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (field == "name") {
                        OutlinedTextField(first, { first = it }, label = { Text(t("Имя", "Аты", "First name")) }, singleLine = true)
                        OutlinedTextField(last, { last = it }, label = { Text(t("Фамилия", "Тегі", "Last name")) }, singleLine = true)
                    } else {
                        OutlinedTextField(
                            phone, { phone = it },
                            label = { Text("+7 ___ ___ __ __") },
                            singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = if (field == "name") first.isNotBlank() else phone.count { it.isDigit() } >= 10,
                    onClick = { onSaveProfile(first, last, phone); editing = null },
                ) { Text(t("Сохранить", "Сақтау", "Save"), color = accent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) { Text(t("Отмена", "Болдырмау", "Cancel"), color = muted) }
            },
        )
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            containerColor = surface,
            title = { Text(t("Выйти из аккаунта?", "Аккаунттан шығасыз ба?", "Sign out?"), fontWeight = FontWeight.Bold, color = onBg) },
            text = {
                Text(
                    t(
                        "Заказы и данные аккаунта сохранятся. Чтобы снова увидеть их, войдите в тот же аккаунт.",
                        "Тапсырыстар мен аккаунт деректері сақталады. Оларды қайта көру үшін сол аккаунтқа кіріңіз.",
                        "Your orders and account data will be kept. Sign back in to the same account to see them again.",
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

/** Круг с фото и значком камеры, как в макете: нажатие на любой из них меняет фото. */
@Composable
private fun EditableAvatar(avatar: ByteArray?, onPick: () -> Unit) {
    val isDark = LocalDarkTheme.current
    Box(Modifier.size(124.dp)) {
        Box(
            Modifier.fillMaxSize().clip(CircleShape).background(if (isDark) DarkSurfaceAlt else Color(0xFFD9D9D9)).clickable(onClick = onPick),
            contentAlignment = Alignment.Center,
        ) {
            if (avatar != null) {
                coil3.compose.AsyncImage(model = avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(SqIcons.Person, null, tint = Color.White, modifier = Modifier.size(56.dp))
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-4).dp, y = (-6).dp)
                .size(38.dp)
                .clip(CircleShape)
                .background(if (isDark) DarkCard else SlateCard)
                .padding(3.dp)
                .clip(CircleShape)
                .background(SarqytGreenDark)
                .clickable(onClick = onPick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(SqIcons.PhotoCamera, contentDescription = t("Сменить фото", "Фотоны ауыстыру", "Change photo"), tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun ProfileAvatar() {
    val isDark = LocalDarkTheme.current
    Box(
        modifier = Modifier
            .size(112.dp)
            .clip(CircleShape)
            .background(if (isDark) SarqytGreenDarker else SarqytGreenLight)
            .padding(4.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(SarqytGreen, SarqytGreenDark))),
        contentAlignment = Alignment.Center,
    ) {
        // Кружок гостя: у вошедшего человека аватар свой, его рисует
        // EditableAvatar в карточке профиля.
        Icon(SqIcons.Person, null, tint = Color.White, modifier = Modifier.size(48.dp))
    }
}

@Composable
private fun ProfileStat(value: String, label: String, accent: Color, muted: Color, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = accent, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(label, color = muted, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
private fun ProfileSection(text: String, color: Color) {
    Text(
        text,
        color = color,
        fontSize = 18.sp,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.padding(top = 24.dp, bottom = 10.dp),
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
private fun ProfileDivider(border: Color) {
    HorizontalDivider(color = border, modifier = Modifier.padding(horizontal = 16.dp))
}

/** Строка раздела. Стрелка только у того, что открывается: имя и телефон здесь не редактируются. */
@Composable
private fun ProfileRow(
    title: String,
    subtitle: String?,
    onBg: Color,
    muted: Color,
    badge: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = onBg, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) Text(subtitle, color = muted, fontSize = 13.sp)
        }
        if (badge != null) {
            Box(
                Modifier.clip(CircleShape).background(SarqytGreen).padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) { Text(badge, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
        }
        if (onClick != null) Icon(SqIcons.ChevronRight, contentDescription = null, tint = muted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun ProfileSwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, onBg: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = onBg, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = SarqytGreenDark,
                checkedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFF94A3B8),
                uncheckedThumbColor = Color.White,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}
