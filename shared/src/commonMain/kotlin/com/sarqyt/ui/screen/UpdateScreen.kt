package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.theme.*
import com.sarqyt.viewmodel.AppUpdate

/**
 * «Вышло обновление».
 *
 * Два разных экрана в одном: необязательное обновление — предложение,
 * которое закрывается кнопкой «Позже» и жестом «мимо»; обязательное —
 * тупик, из которого выход один, в магазин. Разница только в том, можно
 * ли уйти, поэтому разметка общая: два экрана разошлись бы текстами
 * и отступами через один релиз.
 *
 * Диалог, а не отдельный этап навигации: под ним остаётся живое
 * приложение, и человек, нажавший «Позже», возвращается ровно туда,
 * где стоял, а не на перезагруженную витрину.
 */
@Composable
fun UpdateAvailableDialog(
    update: AppUpdate,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
    /** Кабинет Sarqyt Partner: у кассира нет «боксов», есть кабинет. */
    partner: Boolean = false,
) {
    val isDark = LocalDarkTheme.current
    val card = if (isDark) DarkCard else Color(0xFFFFFEFA)
    val text = if (isDark) DarkText else Color(0xFF08251C)
    val muted = if (isDark) DarkTextMuted else Color(0xFF5E625F)

    Dialog(
        // Обязательное обновление не закрывается ни кнопкой «назад»,
        // ни нажатием мимо окна: сборка объявлена неработающей, и
        // пропустить её вперёд — значит показать человеку экран,
        // который всё равно не сработает.
        onDismissRequest = { if (!update.required) onLater() },
        properties = DialogProperties(
            dismissOnBackPress = !update.required,
            dismissOnClickOutside = !update.required,
            usePlatformDefaultWidth = false,
        ),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight - 32.dp)
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(30.dp))
                    .background(card)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 26.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(74.dp).clip(CircleShape)
                        .background(SarqytGreen.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        SqIcons.ArrowUpward,
                        contentDescription = null,
                        tint = SarqytGreen,
                        modifier = Modifier.size(36.dp),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    if (update.required) {
                        t(
                            "Нужно обновиться",
                            "Жаңарту қажет",
                            "Update required",
                        )
                    } else {
                        t(
                            "Вышло обновление",
                            "Жаңарту қолжетімді",
                            "Update available",
                        )
                    },
                    color = text,
                    fontSize = 25.sp,
                    lineHeight = 30.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (update.required && partner) {
                        t(
                            "Эта версия кабинета больше не поддерживается. Обновите приложение, чтобы продолжить принимать заказы.",
                            "Кабинеттің бұл нұсқасы енді қолдау көрсетілмейді. Тапсырыс қабылдауды жалғастыру үшін қолданбаны жаңартыңыз.",
                            "This version of the dashboard is no longer supported. Update the app to keep receiving orders.",
                        )
                    } else if (update.required) {
                        t(
                            "Эта версия больше не работает с сервером. Обновите приложение, чтобы вернуться к боксам.",
                            "Бұл нұсқа сервермен енді жұмыс істемейді. Бокстарға оралу үшін қолданбаны жаңартыңыз.",
                            "This version no longer works with the server. Update the app to get back to your boxes.",
                        )
                    } else {
                        t(
                            "Версия ${update.version} уже в магазине.",
                            "${update.version} нұсқасы дүкенде.",
                            "Version ${update.version} is in the store.",
                        )
                    },
                    color = muted,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center,
                )

                if (update.notes.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .border(1.dp, SarqytGreen.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            t("ЧТО НОВОГО", "ЖАҢАЛЫҚТАР", "WHAT'S NEW"),
                            color = muted,
                            fontSize = 10.sp,
                            letterSpacing = 1.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                        )
                        update.notes.forEach { note ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    SqIcons.CheckCircle,
                                    contentDescription = null,
                                    tint = SarqytGreen,
                                    modifier = Modifier.size(17.dp).padding(top = 1.dp),
                                )
                                Text(note, color = text, fontSize = 14.sp, lineHeight = 19.sp)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))
                Button(
                    onClick = onUpdate,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SarqytGreen),
                ) {
                    Text(
                        t("Обновить", "Жаңарту", "Update"),
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    )
                }
                if (!update.required) {
                    TextButton(onClick = onLater) {
                        Text(t("Позже", "Кейінірек", "Later"), color = muted, fontSize = 15.sp)
                    }
                }
            }
        }
    }
}
