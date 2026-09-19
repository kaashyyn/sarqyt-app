package com.sarqyt.ui.screen

import com.sarqyt.viewmodel.ReviewReportState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.sarqyt.model.MerchantReviews
import com.sarqyt.model.Order
import com.sarqyt.model.REVIEW_RATINGS
import com.sarqyt.model.REVIEW_TEXT_MAX
import com.sarqyt.model.Review
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.theme.*

/**
 * Ряд из пяти звёзд.
 *
 * Один компонент и для показа оценки, и для её ввода: разница только
 * в [onRate]. Держать две почти одинаковые полоски звёзд значило бы
 * чинить выравнивание дважды.
 */
@Composable
fun StarRow(
    rating: Int,
    size: Dp = 16.dp,
    activeColor: Color = Color(0xFFF59E0B),
    inactiveColor: Color,
    onRate: ((Int) -> Unit)? = null,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(if (onRate == null) 2.dp else 6.dp)) {
        REVIEW_RATINGS.forEach { star ->
            val filled = star <= rating
            Icon(
                imageVector = if (filled) SqIcons.Star else SqIcons.StarBorder,
                contentDescription = if (onRate == null) null else "$star",
                tint = if (filled) activeColor else inactiveColor,
                modifier = Modifier
                    .size(size)
                    .then(
                        if (onRate == null) Modifier
                        else Modifier.clip(CircleShape).clickable { onRate(star) },
                    ),
            )
        }
    }
}

/**
 * Отзывы заведения в карточке бокса.
 *
 * Пока отзывов нет, секция честно говорит об этом, а не прячется: у
 * нового заведения оценка в шапке начальная, и «отзывов пока нет» —
 * то единственное, что объясняет, откуда взялись 4.8.
 */
@Composable
fun ReviewsSection(
    reviews: MerchantReviews?,
    loading: Boolean,
    isDark: Boolean,
    onReport: (String) -> Unit = {},
    /** Что уже отправлено и что идёт — показывается на кнопке жалобы. */
    reportState: ReviewReportState = ReviewReportState(),
    modifier: Modifier = Modifier,
) {
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder
    val inputBg = if (isDark) DarkSurfaceAlt else SlateBackground

    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                t("Отзывы", "Пікірлер", "Reviews"),
                color = onSurface,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            val count = reviews?.count ?: 0
            if (count > 0) {
                Text(
                    count.toString(),
                    color = subtle,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(inputBg)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        when {
            loading -> Text(
                t("Загружаем отзывы…", "Пікірлер жүктелуде…", "Loading reviews…"),
                color = muted,
                fontSize = 13.sp,
            )

            reviews == null || reviews.reviews.isEmpty() -> Text(
                t(
                    "Отзывов пока нет. Заберите бокс — и станьте первым, кто расскажет о заведении.",
                    "Әзірге пікір жоқ. Бокс алыңыз да, орын туралы бірінші болып айтыңыз.",
                    "No reviews yet. Take a box and be the first to tell others about this place.",
                ),
                color = muted,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )

            else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                reviews.reviews.forEach { review ->
                    ReviewRow(review, isDark, border, inputBg, onReport, reportState)
                }
            }
        }
    }
}

@Composable
private fun ReviewRow(
    review: Review,
    isDark: Boolean,
    border: Color,
    background: Color,
    onReport: (String) -> Unit,
    reportState: ReviewReportState,
) {
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(background)
            .border(1.dp, border, RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                review.authorName,
                color = onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            StarRow(review.rating, size = 14.dp, inactiveColor = subtle)
        }
        if (review.text.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(review.text, color = muted, fontSize = 13.sp, lineHeight = 19.sp)
        }
        if (review.imageUrl.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            AsyncImage(
                model = review.imageUrl,
                contentDescription = t("Фото из отзыва", "Пікір фотосы", "Review photo"),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(12.dp)),
            )
        }
        if (review.merchantReply.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(sarqytAccent().copy(alpha = .10f)).padding(10.dp)) {
                Text(t("Ответ заведения", "Орын жауабы", "Venue reply"), color = sarqytAccent(), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(3.dp))
                Text(review.merchantReply, color = muted, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
        // Название позиции — контекст оценки: «три звезды за круассан»
        // и «три звезды за бокс» это разные сообщения заведению.
        if (review.listingTitle.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(review.listingTitle, color = subtle, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
        val reported = review.reported || review.id in reportState.reported
        val sending = reportState.sending == review.id
        val failed = reportState.failedId == review.id
        var confirm by remember(review.id) { mutableStateOf(false) }
        Row(
            modifier = Modifier.align(Alignment.End).padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                reported -> {
                    Icon(SqIcons.Check, contentDescription = null, tint = sarqytAccent(), modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(t("Жалоба отправлена", "Шағым жіберілді", "Report sent"), color = sarqytAccent(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                sending -> Text(t("Отправляем…", "Жіберілуде…", "Sending…"), color = subtle, fontSize = 12.sp)
                else -> TextButton(onClick = { confirm = true }) {
                    Text(
                        if (failed) t("Не отправилось — повторить", "Жіберілмеді — қайталау", "Not sent — retry") else t("Пожаловаться", "Шағымдану", "Report"),
                        color = if (failed) Color(0xFFEF4444) else subtle,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        if (failed && !reportState.failedMessage.isNullOrBlank()) {
            Text(
                reportState.failedMessage,
                color = Color(0xFFEF4444),
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.End),
            )
        }
        if (confirm) {
            AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text(t("Пожаловаться на отзыв?", "Пікірге шағымданасыз ба?", "Report this review?"), fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        t(
                            "Отзыв проверит модерация. Если на него пожалуются несколько человек, он скроется до проверки.",
                            "Пікірді модерация тексереді. Бірнеше адам шағымданса, ол тексерілгенше жасырылады.",
                            "Moderators will check it. If several people report it, it is hidden until reviewed.",
                        ),
                    )
                },
                confirmButton = {
                    TextButton(onClick = { confirm = false; onReport(review.id) }) {
                        Text(t("Пожаловаться", "Шағымдану", "Report"), color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirm = false }) { Text(t("Отмена", "Болдырмау", "Cancel")) }
                },
            )
        }
    }
}

/**
 * Окно написания отзыва.
 *
 * Текст необязателен: поставить звёзды — секунда, а написать абзац
 * готов один из десяти. Требовать текст значит не получить и звёзд.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewBottomSheet(
    order: Order,
    sending: Boolean,
    photoUrl: String,
    photoUploading: Boolean,
    onPickPhoto: () -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (Int, String) -> Unit,
    sheetState: SheetState,
) {
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder

    var rating by remember(order.id) { mutableStateOf(0) }
    var text by remember(order.id) { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .imePadding(),
        ) {
            Text(
                t("Как всё прошло?", "Бәрі қалай өтті?", "How did it go?"),
                color = onSurface,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
            )

            OutlinedButton(
                onClick = onPickPhoto,
                enabled = !sending && !photoUploading,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            ) {
                if (photoUploading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text(if (photoUrl.isBlank()) t("Добавить фото бокса", "Бокс фотосын қосу", "Add box photo") else t("Фото добавлено — заменить", "Фото қосылды — ауыстыру", "Photo added — replace"))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                order.listing.name,
                color = muted,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )

            Spacer(Modifier.height(20.dp))

            StarRow(
                rating = rating,
                size = 40.dp,
                inactiveColor = subtle,
                onRate = { rating = it },
            )

            Spacer(Modifier.height(18.dp))

            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= REVIEW_TEXT_MAX) text = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
                placeholder = {
                    Text(
                        t(
                            "Что было в боксе, как встретили, придёте ли ещё — по желанию",
                            "Бокста не болды, қалай қарсы алды, тағы келесіз бе — қалауыңыз бойынша",
                            "What was in the box, how you were met, whether you'd come back — optional",
                        ),
                        color = subtle,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                },
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = sarqytAccent(),
                    unfocusedBorderColor = border,
                    focusedTextColor = onSurface,
                    unfocusedTextColor = onSurface,
                ),
            )

            Spacer(Modifier.height(6.dp))
            Text(
                "${text.length} / $REVIEW_TEXT_MAX",
                color = subtle,
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.End),
            )

            Spacer(Modifier.height(14.dp))

            Button(
                // Без оценки отправлять нечего: отзыв — это прежде всего
                // балл, текст к нему прилагается.
                onClick = { if (rating in REVIEW_RATINGS && !sending) onSubmit(rating, text) },
                enabled = rating in REVIEW_RATINGS && !sending,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDark) SarqytGreenBright else SarqytGreen,
                    contentColor = Color(0xFF04140F),
                    disabledContainerColor = if (isDark) SarqytGreenDarker else SarqytGreen.copy(alpha = 0.4f),
                ),
            ) {
                if (sending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = Color(0xFF04140F),
                    )
                } else {
                    Text(
                        t("Отправить отзыв", "Пікір жіберу", "Send review"),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                }
            }
        }
    }
}
