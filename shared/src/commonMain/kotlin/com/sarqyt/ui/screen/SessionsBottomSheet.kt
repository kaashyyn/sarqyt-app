package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.api.SessionDto
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.theme.*

/**
 * Где выполнен вход.
 *
 * До этого экрана единственным способом убить украденный токен было
 * «выйти из аккаунта» — оно гасит сессии на всех устройствах разом.
 * То есть человек, забывший телефон в такси, обязан был выкинуть себя
 * и с домашнего планшета, а увидеть, где он вообще вошёл, не мог.
 *
 * Названия устройств приходят от самих устройств и потому непроверяемы.
 * Это честно и достаточно: список нужен, чтобы человек узнал своё, —
 * решение всё равно принимает он.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionsBottomSheet(
    sessions: List<SessionDto>,
    isLoading: Boolean,
    sheetState: SheetState,
    onDismiss: () -> Unit,
    onRevoke: (String) -> Unit,
) {
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder
    val danger = Color(0xFFEF4444)

    // Отключение устройства необратимо и делается редко — спрашиваем.
    // Промах по строке в списке не должен выкидывать человека из сессии.
    var pendingRevoke by remember { mutableStateOf<SessionDto?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                t("Устройства", "Құрылғылар", "Devices"),
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                t(
                    "Здесь выполнен вход в ваш аккаунт. Отключите то, которым больше не пользуетесь.",
                    "Мұнда аккаунтыңызға кірген құрылғылар. Қолданбайтынын өшіріңіз.",
                    "These devices are signed in to your account. Disconnect any you no longer use.",
                ),
                color = muted,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(16.dp))

            when {
                isLoading && sessions.isEmpty() -> {
                    Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), Alignment.Center) {
                        CircularProgressIndicator(color = SarqytGreen, strokeWidth = 2.dp)
                    }
                }

                sessions.isEmpty() -> {
                    Text(
                        t(
                            "Список пуст. Так бывает, если вход выполнен давно — тогда устройство появится здесь после следующего входа.",
                            "Тізім бос. Бұл ертеде кірген жағдайда болады — құрылғы келесі кіргенде көрінеді.",
                            "Nothing here yet. If you signed in a while ago, your device will appear after the next sign-in.",
                        ),
                        color = subtle,
                        fontSize = 13.sp,
                    )
                }

                else -> sessions.forEach { session ->
                    SessionRow(
                        session = session,
                        surface = if (isDark) DarkSurfaceAlt else SlateBackground,
                        border = border,
                        onSurface = onSurface,
                        muted = muted,
                        danger = danger,
                        onRevoke = { pendingRevoke = session },
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }

            Spacer(Modifier.navigationBarsPadding().height(8.dp))
        }
    }

    pendingRevoke?.let { session ->
        val isCurrent = session.current
        AlertDialog(
            onDismissRequest = { pendingRevoke = null },
            containerColor = surface,
            title = {
                Text(
                    if (isCurrent) {
                        t("Выйти на этом устройстве?", "Осы құрылғыда шығасыз ба?", "Sign out on this device?")
                    } else {
                        t("Отключить устройство?", "Құрылғыны өшіру керек пе?", "Disconnect device?")
                    },
                    fontWeight = FontWeight.Bold,
                    color = onSurface,
                )
            },
            text = {
                Text(
                    if (isCurrent) {
                        t(
                            "Вы выйдете из аккаунта прямо сейчас. Остальные устройства продолжат работать.",
                            "Сіз қазір аккаунттан шығасыз. Басқа құрылғылар жұмысын жалғастырады.",
                            "You will be signed out right now. Your other devices keep working.",
                        )
                    } else {
                        t(
                            "Устройство «${session.deviceName}» потеряет доступ к аккаунту. Чтобы войти снова, понадобится код с почты.",
                            "«${session.deviceName}» құрылғысы аккаунтқа қол жеткізе алмайды. Қайта кіру үшін поштадағы код қажет.",
                            "“${session.deviceName}” will lose access. Signing in again needs a code from your email.",
                        )
                    },
                    color = muted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRevoke(session.id)
                    pendingRevoke = null
                }) {
                    Text(
                        if (isCurrent) t("Выйти", "Шығу", "Sign out")
                        else t("Отключить", "Өшіру", "Disconnect"),
                        color = danger,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRevoke = null }) {
                    Text(t("Отмена", "Болдырмау", "Cancel"), color = muted)
                }
            },
        )
    }
}

@Composable
private fun SessionRow(
    session: SessionDto,
    surface: Color,
    border: Color,
    onSurface: Color,
    muted: Color,
    danger: Color,
    onRevoke: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(surface)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            SqIcons.PhoneIphone,
            contentDescription = null,
            tint = if (session.suspect) danger else muted,
            modifier = Modifier.size(20.dp),
        )
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    session.deviceName.ifBlank {
                        t("Неизвестное устройство", "Белгісіз құрылғы", "Unknown device")
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = onSurface,
                )
                if (session.current) {
                    Text(
                        t("это устройство", "осы құрылғы", "this device"),
                        fontSize = 11.sp,
                        color = SarqytGreen,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text(
                t("Вход ", "Кірген ", "Signed in ") + shortDate(session.issuedAt),
                color = muted,
                fontSize = 12.sp,
            )
            if (session.suspect) {
                // Отметку показываем владельцу аккаунта, а не прячем в панель:
                // если этот вход не его, признак изменённой системы — ровно
                // то, что должно насторожить.
                Text(
                    t(
                        "Система устройства изменена (root/jailbreak)",
                        "Құрылғы жүйесі өзгертілген (root/jailbreak)",
                        "Device system is modified (root/jailbreak)",
                    ),
                    color = danger,
                    fontSize = 11.sp,
                )
            }
        }
        TextButton(onClick = onRevoke) {
            Text(
                if (session.current) t("Выйти", "Шығу", "Sign out")
                else t("Отключить", "Өшіру", "Disconnect"),
                color = danger,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/**
 * `2026-09-05T14:03:11Z` → `05.09.2026`.
 *
 * Своё, а не через платформенный форматтер: серверная строка всегда
 * ISO-8601, а тянуть ради даты kotlinx-datetime в общий модуль незачем.
 * Не разобралось — показываем как есть, это лучше пустоты.
 */
private fun shortDate(iso: String): String {
    val date = iso.substringBefore('T')
    val parts = date.split('-')
    return if (parts.size == 3) "${parts[2]}.${parts[1]}.${parts[0]}" else iso
}
