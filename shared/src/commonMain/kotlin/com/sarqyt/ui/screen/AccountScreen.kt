package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.model.City
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.UserProfile
import com.sarqyt.platform.openUrl
import com.sarqyt.ui.AppConfig
import com.sarqyt.ui.i18n.Lang
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.i18n.title
import com.sarqyt.ui.icons.SqUi
import com.sarqyt.ui.theme.Sq
import com.sarqyt.ui.theme.SqButton
import com.sarqyt.ui.theme.SqMedium
import com.sarqyt.ui.theme.SqMenuRow
import com.sarqyt.ui.theme.SqStatCard
import com.sarqyt.ui.theme.SqTextField
import com.sarqyt.ui.theme.SqTopBar

/** Какая шторка профиля открыта. */
private enum class AccountSheet { NOTIFICATIONS, LANGUAGE, ABOUT }

/**
 * Профиль по макету: имя и почта, две плитки экономии, «Пригласи
 * друга» и меню.
 *
 * Чего в макете нет, но без чего нельзя, спрятано на второй уровень,
 * а не выброшено: удаление аккаунта (его требуют App Store и Google
 * Play), устройства с входом, Face ID и город — в «О приложении»
 * и «Уведомлениях».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    user: UserProfile,
    isGuest: Boolean,
    orders: List<Order>,
    totalSavedMoney: Int,
    language: Lang,
    selectedCity: City,
    notificationsEnabled: Boolean,
    newBoxPushEnabled: Boolean,
    biometricAvailable: Boolean,
    biometricEnabled: Boolean,
    biometricLabel: String,
    supportUnread: Int,
    updateAvailable: Boolean,
    onUpdate: () -> Unit,
    onSignIn: () -> Unit,
    onSaveProfile: (firstName: String, lastName: String, phone: String) -> Unit,
    onNotificationsChange: (Boolean) -> Unit,
    onNewBoxPushChange: (Boolean) -> Unit,
    onBiometricChange: (Boolean) -> Unit,
    onLanguageChange: (Lang) -> Unit,
    onCityClick: () -> Unit,
    onOpenSupport: () -> Unit,
    onOpenSessions: () -> Unit,
    onInvite: () -> Unit,
    onLogout: () -> Unit,
    onDeleteAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var sheet by remember { mutableStateOf<AccountSheet?>(null) }
    var editing by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val portions = remember(orders) {
        orders.count { it.status == OrderStatus.PICKED_UP || it.status == OrderStatus.ACTIVE }
    }

    Column(modifier.fillMaxSize().background(Color.White).statusBarsPadding()) {
        SqTopBar(title = t("Профиль", "Профиль", "Profile"))
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Sq.Gutter),
        ) {
            Spacer(Modifier.height(8.dp))
            if (isGuest) {
                Text(t("Гость", "Қонақ", "Guest"), color = Sq.Ink, fontSize = 20.sp, fontWeight = SqMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    t("Войдите, чтобы оформлять заказы и копить экономию.", "Тапсырыс беру және үнемді жинау үшін кіріңіз.", "Sign in to place orders and track your savings."),
                    color = Sq.Muted, fontSize = 14.sp,
                )
                Spacer(Modifier.height(12.dp))
                SqButton(t("Войти", "Кіру", "Sign in"), onSignIn, Modifier.fillMaxWidth())
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        user.displayName.takeIf { user.firstName.isNotBlank() || user.lastName.isNotBlank() } ?: t("Без имени", "Атсыз", "No name"),
                        color = Sq.Ink, fontSize = 20.sp, fontWeight = SqMedium, modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier.size(32.dp).clickable { editing = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(SqUi.Edit, t("Изменить имя", "Атын өзгерту", "Edit name"), tint = Sq.Muted, modifier = Modifier.size(22.dp))
                    }
                }
                if (user.email.isNotBlank()) {
                    Text(user.email, color = Sq.Muted, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SqStatCard("${totalSavedMoney.formatTenge()} ₸", t("Вы сэкономили", "Сіз үнемдедіңіз", "You saved"), Modifier.weight(1f).height(88.dp))
                SqStatCard(
                    t("$portions ${ruPlural(portions, "порция", "порции", "порций")}", "$portions порция", "$portions ${if (portions == 1) "portion" else "portions"}"),
                    t("Спасено еды", "Құтқарылған тағам", "Food saved"),
                    Modifier.weight(1f).height(88.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(88.dp)
                    .background(Sq.Field, Sq.Shape)
                    .clickable(onClick = onInvite)
                    .padding(16.dp),
            ) {
                Text(
                    t("Пригласи друга\nи спасайте еду вместе", "Досыңды шақыр\nжәне тағамды бірге құтқарыңдар", "Invite a friend\nand save food together"),
                    color = Sq.Ink, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = SqMedium,
                )
            }
            Spacer(Modifier.height(12.dp))
            if (updateAvailable) {
                SqMenuRow(t("Доступно обновление", "Жаңарту бар", "Update available"), onUpdate, color = Sq.GreenText)
            }
            SqMenuRow(t("Уведомления", "Хабарламалар", "Notifications"), { sheet = AccountSheet.NOTIFICATIONS })
            SqMenuRow(
                t("Помощь", "Көмек", "Help") + if (supportUnread > 0) " · $supportUnread" else "",
                onOpenSupport,
            )
            SqMenuRow(t("О приложении", "Қолданба туралы", "About the app"), { sheet = AccountSheet.ABOUT })
            SqMenuRow(t("Условия использования", "Пайдалану шарттары", "Terms of use"), { openUrl("https://sarqytapp.com/legal") })
            SqMenuRow(t("Выбор языка: ", "Тіл: ", "Language: ") + language.code.uppercase(), { sheet = AccountSheet.LANGUAGE })
            if (!isGuest) {
                SqMenuRow(t("Выйти из аккаунта", "Аккаунттан шығу", "Sign out"), { confirmLogout = true })
                // Apple 5.1.1(v): удаление должно находиться без поиска, поэтому
                // оно на самом экране профиля, а не в листе «О приложении».
                SqMenuRow(t("Удалить аккаунт", "Аккаунтты жою", "Delete account"), { confirmDelete = true }, color = Sq.Red, divider = false)
            }
            Spacer(Modifier.height(20.dp))
            CommunityLinks()
            Spacer(Modifier.height(24.dp))
        }
    }

    when (sheet) {
        AccountSheet.NOTIFICATIONS -> AccountBottomSheet(t("Уведомления", "Хабарламалар", "Notifications"), onDismiss = { sheet = null }) {
            SwitchRow(t("Уведомления о заказах", "Тапсырыс хабарламалары", "Order notifications"), t("Напомним, когда пора забирать", "Алатын уақыт келгенде еске саламыз", "We remind you when it's time to pick up"), notificationsEnabled, onNotificationsChange)
            SwitchRow(t("Новые предложения", "Жаңа ұсыныстар", "New offers"), t("Когда в любимых заведениях появятся боксы", "Сүйікті мекемелерде бокс пайда болғанда", "When your favourite venues post boxes"), newBoxPushEnabled, onNewBoxPushChange)
        }
        AccountSheet.LANGUAGE -> AccountBottomSheet(t("Язык приложения", "Қолданба тілі", "App language"), onDismiss = { sheet = null }) {
            Lang.entries.forEach { lang ->
                SqMenuRow(
                    lang.title,
                    { onLanguageChange(lang); sheet = null },
                    color = if (lang == language) Sq.Green else Sq.Ink,
                    trailing = { if (lang == language) Icon(SqUi.CheckCircle, null, tint = Sq.Green, modifier = Modifier.size(20.dp)) },
                )
            }
        }
        AccountSheet.ABOUT -> AccountBottomSheet(t("О приложении", "Қолданба туралы", "About the app"), onDismiss = { sheet = null }) {
            SqMenuRow(t("Город: ", "Қала: ", "City: ") + selectedCity.title(), { sheet = null; onCityClick() })
            if (!isGuest) {
                SqMenuRow(t("Устройства с входом", "Кірген құрылғылар", "Signed-in devices"), { sheet = null; onOpenSessions() })
                if (biometricAvailable) {
                    SwitchRow(t("Вход по $biometricLabel", "$biometricLabel арқылы кіру", "Unlock with $biometricLabel"), null, biometricEnabled, onBiometricChange)
                }
            }
            SqMenuRow(t("Политика конфиденциальности", "Құпиялық саясаты", "Privacy policy"), { openUrl("https://sarqytapp.com/privacy") })
            SqMenuRow(t("Сайт Sarqyt", "Sarqyt сайты", "Sarqyt website"), { openUrl("https://sarqytapp.com") }, divider = false)
            Text(
                "Sarqyt" + if (AppConfig.appVersion.isNotBlank()) " ${AppConfig.appVersion}" else "",
                color = Sq.Muted, fontSize = 12.sp,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        null -> Unit
    }

    if (editing) {
        EditNameDialog(user, onDismiss = { editing = false }, onSave = { first, last, phone ->
            editing = false
            onSaveProfile(first, last, phone)
        })
    }
    if (confirmLogout) {
        ConfirmDialog(
            title = t("Выйти из аккаунта?", "Аккаунттан шығу керек пе?", "Sign out?"),
            body = t("Заказы останутся в аккаунте — войдите снова той же почтой.", "Тапсырыстар аккаунтта қалады — сол поштамен қайта кіріңіз.", "Your orders stay in the account — sign in again with the same email."),
            confirm = t("Выйти", "Шығу", "Sign out"),
            onConfirm = { confirmLogout = false; onLogout() },
            onDismiss = { confirmLogout = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = t("Удалить аккаунт?", "Аккаунтты жою керек пе?", "Delete account?"),
            body = t(
                "Аккаунт, отзывы и переписка с поддержкой будут удалены сразу. Это нельзя отменить.",
                "Аккаунт, пікірлер және қолдаумен хат алмасу бірден өшіріледі. Мұны қайтару мүмкін емес.",
                "Your account, reviews and support chat are deleted immediately. This cannot be undone.",
            ),
            confirm = t("Удалить", "Жою", "Delete"),
            onConfirm = { confirmDelete = false; sheet = null; onDeleteAccount() },
            onDismiss = { confirmDelete = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountBottomSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = Sq.SheetShape,
        containerColor = Color.White,
        scrimColor = Sq.Scrim,
        dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            SqTopBar(title, navIcon = SqUi.Close, onNav = onDismiss, navDescription = t("Закрыть", "Жабу", "Close"), modifier = Modifier.padding(top = 8.dp))
            Column(Modifier.padding(horizontal = Sq.Gutter)) { content() }
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium)
            if (subtitle != null) Text(subtitle, color = Sq.Muted, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Sq.Green, checkedThumbColor = Color.White, uncheckedTrackColor = Sq.Field, uncheckedBorderColor = Sq.Disabled, uncheckedThumbColor = Sq.Muted),
        )
    }
}

@Composable
private fun EditNameDialog(user: UserProfile, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var first by remember { mutableStateOf(user.firstName) }
    var last by remember { mutableStateOf(user.lastName) }
    var phoneDigits by remember { mutableStateOf(kzNationalDigits(user.phone)) }
    // Номер можно оставить пустым только если его и не было; начатый —
    // нужно дописать, иначе сохранится обрубок.
    val phoneOk = phoneDigits.length == KZ_PHONE_DIGITS || (phoneDigits.isEmpty() && user.phone.isBlank())
    val canSave = first.isNotBlank() && phoneOk
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text(t("Мои данные", "Менің деректерім", "My details"), color = Sq.Ink, fontWeight = SqMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SqTextField(first, { first = it.take(40) }, t("Имя", "Аты", "First name"))
                SqTextField(last, { last = it.take(40) }, t("Фамилия", "Тегі", "Last name"))
                KzPhoneField(phoneDigits, onDigits = { phoneDigits = it }, placeholder = t("Телефон", "Телефон", "Phone"))
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(first.trim(), last.trim(), kzPhone(phoneDigits).ifBlank { user.phone }) }, enabled = canSave) {
                Text(t("Сохранить", "Сақтау", "Save"), color = if (canSave) Sq.Green else Sq.Muted, fontWeight = SqMedium)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Отмена", "Бас тарту", "Cancel"), color = Sq.Ink) } },
    )
}

@Composable
private fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text(title, color = Sq.Ink, fontWeight = SqMedium) },
        text = { Text(body, color = Sq.Muted) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = Sq.Red, fontWeight = SqMedium) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Отмена", "Бас тарту", "Cancel"), color = Sq.Ink) } },
    )
}


/**
 * «Мы в соцсетях» — ссылки на наши страницы. Были в профиле прежнего
 * дизайна (сборка 1.2.7) и потерялись при переносе.
 */
@Composable
private fun CommunityLinks() {
    Text(t("Мы в соцсетях", "Әлеуметтік желілерде", "Follow us"), color = Sq.Ink, fontSize = 16.sp, fontWeight = SqMedium)
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(
            com.sarqyt.ui.icons.SocialIcons.Instagram to "https://www.instagram.com/sarqytapp.kz/",
            com.sarqyt.ui.icons.SocialIcons.TikTok to "https://www.tiktok.com/@sarqytapp",
            com.sarqyt.ui.icons.SocialIcons.Telegram to "https://t.me/sarqytapp",
            com.sarqyt.ui.icons.SocialIcons.LinkedIn to "https://www.linkedin.com/in/sarqyt-app-ba298b42b/",
        ).forEach { (icon, url) ->
            Box(
                Modifier.size(48.dp).clip(Sq.Shape).background(Sq.Field).clickable { openUrl(url) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = Sq.Ink, modifier = Modifier.size(24.dp))
            }
        }
    }
}
