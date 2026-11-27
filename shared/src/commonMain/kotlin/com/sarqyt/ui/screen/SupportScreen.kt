package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.sarqyt.data.rememberFormDraft
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.api.SUPPORT_MESSAGE_MAX
import com.sarqyt.api.SupportAuthor
import com.sarqyt.api.SupportMessageDto
import com.sarqyt.api.SupportThreadResponse
import com.sarqyt.platform.nowEpochSeconds
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.theme.*

/**
 * Чат с поддержкой.
 *
 * Именно переписка, а не форма обращения: человек пишет и видит ответ
 * на том же экране, как в Wolt или Glovo. Письмо на почту, которое здесь
 * было раньше, уводило из приложения и отвечало через день — а вопрос
 * к поддержке почти всегда про заказ, который прямо сейчас.
 *
 * Разговор один на аккаунт, поэтому ни списка обращений, ни их номеров
 * на экране нет: человек открывает чат, а не заводит заявку.
 */
@Composable
fun SupportScreen(
    thread: SupportThreadResponse?,
    isLoading: Boolean,
    isSending: Boolean,
    onSend: (String, () -> Unit) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val onBg = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight

    val formDraft = rememberFormDraft("consumer.support")
    var draft by formDraft.string("message")
    val messages = thread?.messages.orEmpty()
    val listState = rememberLazyListState()

    // Свежая реплика должна быть видна без прокрутки — и своя, и чужая:
    // ответ поддержки приходит сам, пока экран открыт.
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Column(
        modifier = Modifier
            .then(modifier)
            .fillMaxSize()
            .sarqytBackground()
            .statusBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(surface)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    SqIcons.ArrowBack,
                    contentDescription = t("Назад", "Артқа", "Back"),
                    tint = muted,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    t("Поддержка", "Қолдау қызметі", "Support"),
                    color = onBg,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    // Обещать «ответим за минуту» нельзя: отвечает человек,
                    // и ночью он спит. Честная формулировка бережёт доверие
                    // сильнее, чем красивая.
                    t(
                        "Отвечаем с 09:00 до 22:00",
                        "09:00-ден 22:00-ге дейін жауап береміз",
                        "We reply between 09:00 and 22:00",
                    ),
                    color = subtle,
                    fontSize = 12.sp,
                )
            }
            if (isLoading) CircularProgressIndicator(Modifier.size(18.dp), color = SarqytGreen, strokeWidth = 2.dp)
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty()) {
                SupportGreeting(onBg = onBg, muted = muted, surface = surface)
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(messages, key = { it.id }) { message ->
                        MessageBubble(message = message, isDark = isDark, subtle = subtle)
                    }
                }
            }
        }

        if (draft.isNotBlank()) Text(
            t("Черновик сохраняется автоматически", "Жоба автоматты түрде сақталады", "Draft is saved automatically"),
            color = muted,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { if (it.length <= SUPPORT_MESSAGE_MAX) draft = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        t("Напишите сообщение", "Хабарлама жазыңыз", "Write a message"),
                        color = subtle,
                        fontSize = 14.sp,
                    )
                },
                // Многострочное поле без ограничения высоты растянулось бы
                // на весь экран у того, кто описывает историю с заказом.
                maxLines = 5,
                shape = RoundedCornerShape(22.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = sarqytAccent(),
                    unfocusedBorderColor = if (isDark) DarkBorder else SlateBorder,
                    focusedTextColor = onBg,
                    unfocusedTextColor = onBg,
                ),
            )

            val canSend = draft.isNotBlank() && !isSending
            Box(
                modifier = Modifier
                    .padding(bottom = 4.dp)
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(if (canSend) SarqytGreen else (if (isDark) DarkSurfaceAlt else SlateSurfaceAlt))
                    .clickable(enabled = canSend) {
                        val sentDraft = draft
                        onSend(sentDraft) { if (draft == sentDraft) formDraft.clearIfValue("message", sentDraft) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (isSending) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Icon(
                        SqIcons.Send,
                        contentDescription = t("Отправить", "Жіберу", "Send"),
                        tint = if (canSend) Color.White else subtle,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * Что видно до первого сообщения.
 *
 * Пустой экран с полем ввода не подсказывает, о чём вообще можно писать,
 * и человек уходит искать почту в разделе «О приложении».
 */
@Composable
private fun SupportGreeting(onBg: Color, muted: Color, surface: Color) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(72.dp).clip(CircleShape).background(surface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(SqIcons.SupportAgent, contentDescription = null, tint = SarqytGreen, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            t("Чем помочь?", "Немен көмектесейік?", "How can we help?"),
            color = onBg,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            t(
                "Напишите, что случилось: заказ не выдали, списались деньги, не работает код. " +
                    "Ответ придёт сюда же — переписка сохранится.",
                "Не болғанын жазыңыз: тапсырыс берілмеді, ақша шешілді, код жұмыс істемейді. " +
                    "Жауап осында келеді — жазысу сақталады.",
                "Tell us what happened: the order wasn't handed over, money was charged, the code doesn't work. " +
                    "The reply lands right here and the chat stays.",
            ),
            color = muted,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun MessageBubble(message: SupportMessageDto, isDark: Boolean, subtle: Color) {
    val mine = message.author == SupportAuthor.USER
    // Своё сообщение — зелёное и справа, ответ поддержки — карточкой слева.
    // Это единственный способ различить реплики, не подписывая каждую.
    val bubble = when {
        mine -> SarqytGreen
        isDark -> DarkCard
        else -> SlateCard
    }
    val textColor = when {
        mine -> Color.White
        isDark -> DarkText
        else -> SlateText
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
    ) {
        if (!mine) {
            Text(
                t("Поддержка Sarqyt", "Sarqyt қолдауы", "Sarqyt support"),
                color = subtle,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 6.dp, bottom = 3.dp),
            )
        }
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (mine) 18.dp else 4.dp,
                        bottomEnd = if (mine) 4.dp else 18.dp,
                    ),
                )
                .background(bubble)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(message.text, color = textColor, fontSize = 14.sp, lineHeight = 19.sp)
        }
        Text(
            relativeTime(message.createdAt),
            color = subtle,
            fontSize = 10.sp,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/**
 * «5 мин назад» вместо «14:32».
 *
 * Часового пояса в общем коде нет, а показывать время в UTC в чате хуже,
 * чем не показывать вовсе: человек сверяет его со своими часами. Разница
 * же во времени одинаково верна в любом поясе.
 */
@Composable
private fun relativeTime(epochSeconds: Long): String {
    val diff = (nowEpochSeconds() - epochSeconds).coerceAtLeast(0)
    val minutes = diff / 60
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> t("только что", "жаңа ғана", "just now")
        minutes < 60 -> t("$minutes мин назад", "$minutes мин бұрын", "$minutes min ago")
        hours < 24 -> t("$hours ч назад", "$hours сағ бұрын", "${hours}h ago")
        days == 1L -> t("вчера", "кеше", "yesterday")
        else -> t("$days дн назад", "$days күн бұрын", "${days}d ago")
    }
}
