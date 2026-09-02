package com.sarqyt.ui.screen

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.api.NewsItemDto
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.theme.*

/** Высота ленты: три записи видно целиком, четвёртая заглядывает снизу. */
private val FEED_HEIGHT = 360.dp

/** Высота записи. Нужна не только вёрстке, но и полоске прокрутки справа. */
private val ITEM_HEIGHT = 108.dp

/**
 * Лента «Новости Сарқыт» внизу витрины.
 *
 * Читается как новостной блок: записи идут сверху вниз внутри одной
 * панели и прокручиваются внутри неё, не утаскивая за собой всю витрину.
 * Справа — полоска, которая показывает, сколько ещё осталось: без неё
 * обрезанная снизу запись выглядит как ошибка вёрстки, а не как «листай».
 *
 * Заголовок записи виден целиком, текст — двумя строками; нажатие
 * открывает запись полностью. Так в ленту помещается втрое больше
 * записей, чем помещалось в горизонтальные карточки, и при этом
 * ничего не приходится дочитывать вслепую.
 *
 * Пока новостей нет, здесь лежит рассказ о самом Сарқыте. Когда записи
 * начнёт отдавать сервер, [entries] станет параметром — вёрстка та же.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsFeed(remoteEntries: List<NewsItemDto> = emptyList()) {
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkBackgroundElevated else SlateCard
    val border = if (isDark) DarkBorder else SlateBorder
    // Тексты собираются здесь, а не внутри `items`: там уже не composable,
    // и перевод оттуда не позвать.
    val entries = if (remoteEntries.isEmpty()) newsEntries() else remoteEntries.map { item ->
        NewsEntry(item.id, SqIcons.Info, item.badge, item.title, item.body, Color(0xFF60A5FA) to Color(0xFF2563EB))
    }

    var opened by remember { mutableStateOf<NewsEntry?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState()

    Column(modifier = Modifier.padding(top = 22.dp)) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Text(
                text = t("Новости Сарқыт", "Сарқыт жаңалықтары", "Sarqyt news"),
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = if (isDark) DarkText else SlateText,
            )
            Text(
                text = t(
                    "Пока рассказываем о себе — здесь появятся новости и отзывы.",
                    "Әзірге өзіміз туралы айтамыз — мұнда жаңалықтар мен пікірлер шығады.",
                    "For now, a bit about us — news and reviews will appear here.",
                ),
                fontSize = 13.sp,
                color = if (isDark) DarkTextMuted else SlateTextMuted,
                modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
            )
        }

        Box(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .height(FEED_HEIGHT)
                .clip(RoundedCornerShape(26.dp))
                .background(surface)
                .border(1.dp, border, RoundedCornerShape(26.dp)),
        ) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(entries, key = { it.id }) { entry ->
                    NewsRow(entry = entry, onClick = { opened = entry })
                }
            }
            ScrollHint(
                visibleCount = FEED_HEIGHT / ITEM_HEIGHT,
                totalCount = entries.size,
                firstVisible = listState.firstVisibleItemIndex,
                firstVisibleOffsetPx = listState.firstVisibleItemScrollOffset,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp),
            )
        }
    }

    opened?.let { entry ->
        ModalBottomSheet(
            onDismissRequest = { opened = null },
            sheetState = sheetState,
            containerColor = if (isDark) DarkCard else SlateCard,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 40.dp)
                    .navigationBarsPadding(),
            ) {
                NewsThumb(entry, size = 56.dp)
                Text(
                    entry.badge.uppercase(),
                    color = sarqytAccent(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Text(
                    entry.title,
                    color = if (isDark) DarkText else SlateText,
                    fontSize = 24.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
                )
                Text(
                    entry.body,
                    color = if (isDark) DarkTextMuted else SlateTextMuted,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                )
            }
        }
    }
}

/** Запись ленты. `id` переживёт переход на серверные новости. */
private data class NewsEntry(
    val id: String,
    val icon: ImageVector,
    val badge: String,
    val title: String,
    val body: String,
    /** Цвета обложки: своя для каждой записи, чтобы лента не была серой. */
    val tint: Pair<Color, Color>,
)

@Composable
private fun NewsRow(entry: NewsEntry, onClick: () -> Unit) {
    val isDark = LocalDarkTheme.current
    val divider = if (isDark) DarkBorder else SlateBorder

    Column(modifier = Modifier.clickable(onClick = onClick)) {
        Row(
            modifier = Modifier
                .height(ITEM_HEIGHT)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NewsThumb(entry, size = 56.dp)
            Column(modifier = Modifier.padding(start = 14.dp)) {
                Text(
                    entry.badge.uppercase(),
                    color = sarqytAccent(),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                )
                Text(
                    entry.title,
                    color = if (isDark) DarkText else SlateText,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp),
                )
                Text(
                    entry.body,
                    color = if (isDark) DarkTextMuted else SlateTextMuted,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .padding(start = 86.dp, end = 20.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(divider),
        )
    }
}

/** Обложка записи: плитка с иконкой вместо фотографии, которой у нас нет. */
@Composable
private fun NewsThumb(entry: NewsEntry, size: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size / 3.2f))
            .background(Brush.verticalGradient(listOf(entry.tint.first, entry.tint.second))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            entry.icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(size / 2.2f),
        )
    }
}

/**
 * Полоска прокрутки справа — такая же, как в новостных лентах на телефоне.
 *
 * Считается по индексу первой видимой записи: все записи одной высоты,
 * поэтому длины и смещения хватает без замеров разметки.
 */
@Composable
private fun ScrollHint(
    visibleCount: Float,
    totalCount: Int,
    firstVisible: Int,
    firstVisibleOffsetPx: Int,
    modifier: Modifier = Modifier,
) {
    if (totalCount <= visibleCount) return

    val isDark = LocalDarkTheme.current
    val itemHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) { ITEM_HEIGHT.toPx() }
    val scrolled = firstVisible + (firstVisibleOffsetPx / itemHeightPx)
    val maxScroll = (totalCount - visibleCount).coerceAtLeast(0.001f)
    val position by animateFloatAsState(
        targetValue = (scrolled / maxScroll).coerceIn(0f, 1f),
        label = "newsScrollHint",
    )

    val trackHeight = FEED_HEIGHT - 32.dp
    val thumbHeight = trackHeight * (visibleCount / totalCount).coerceIn(0.2f, 0.9f)

    Box(
        modifier = modifier
            .width(4.dp)
            .height(trackHeight)
            .clip(RoundedCornerShape(2.dp))
            .background(if (isDark) DarkBorder else SlateBorder),
    ) {
        Box(
            modifier = Modifier
                .offset(y = (trackHeight - thumbHeight) * position)
                .width(4.dp)
                .height(thumbHeight)
                .clip(RoundedCornerShape(2.dp))
                .background(if (isDark) DarkTextLight else SlateTextLight),
        )
    }
}

/** Записи о сервисе. Сайт правится отдельно (`webApp/.../Pages.kt`). */
@Composable
private fun newsEntries(): List<NewsEntry> = listOf(
    NewsEntry(
        id = "about",
        icon = SqIcons.Eco,
        badge = t("О сервисе", "Сервис туралы", "About"),
        title = t("Что такое Сарқыт", "Сарқыт деген не", "What Sarqyt is"),
        tint = SarqytGreenBright to SarqytGreenDark,
        body = t(
            "Заведения собирают то, что осталось к концу дня, в сюрприз-боксы и ставят цену примерно " +
                "втрое ниже обычной. Вы бронируете бокс, оплачиваете и забираете сами в окно выдачи — " +
                "курьера здесь нет.",
            "Мекемелер күн соңында қалғанын сюрприз-бокстарға жинап, оған әдеттегіден шамамен үш есе " +
                "арзан баға қояды. Сіз боксты брондап, төлеп, беру уақытында өзіңіз алып кетесіз — " +
                "курьер жоқ.",
            "Venues pack what is left at the end of the day into surprise boxes priced at roughly a third " +
                "of the usual. You reserve a box, pay, and collect it yourself during the pickup window — " +
                "there is no courier.",
        ),
    ),
    NewsEntry(
        id = "who",
        icon = SqIcons.Person,
        badge = t("Кто мы", "Біз кімбіз", "Who we are"),
        title = t(
            "Как появилась идея Сарқыт",
            "Сарқыт идеясы қалай пайда болды",
            "How the idea for Sarqyt began",
        ),
        tint = Color(0xFF60A5FA) to Color(0xFF2563EB),
        body = t(
            "Идея Сарқыт появилась из простой мысли: к концу дня в заведениях остаётся хорошая еда, " +
                "которая может найти своего покупателя. Так появился сервис, где заведения собирают её " +
                "в сюрприз-боксы, а люди забирают их по выгодной цене — экономя деньги и помогая сокращать отходы.",
            "Сарқыт идеясы қарапайым ойдан туды: күн соңында мекемелерде өз сатып алушысын таба алатын " +
                "сапалы тағам қалады. Осылайша мекемелер оны тосын бокстарға жинайтын, ал адамдар тиімді " +
                "бағамен алып, ақшасын үнемдеп әрі қалдықты азайтуға көмектесетін сервис пайда болды.",
            "The idea for Sarqyt began with a simple thought: at the end of the day, venues still have good " +
                "food that can find a buyer. That became a service where venues pack it into surprise boxes " +
                "and people collect them at a better price — saving money and helping reduce waste.",
        ),
    ),
    NewsEntry(
        id = "updates",
        icon = SqIcons.Info,
        badge = t("Обновление", "Жаңарту", "What’s new"),
        title = t(
            "Что нового в Sarqyt",
            "Sarqyt-та не жаңалық бар",
            "What’s new in Sarqyt",
        ),
        tint = Color(0xFFFBBF24) to Color(0xFFD97706),
        body = t(
            "Мы обновили экран запуска, ускорили первое открытие приложения и улучшили отображение на " +
                "iPhone и iPad. Ещё навели порядок в подсказках, навигации и экранах заказа — пользоваться " +
                "Sarqyt стало проще.",
            "Іске қосылу экранын жаңартып, қолданбаның алғашқы ашылуын жылдамдаттық және iPhone мен iPad-тағы " +
                "көріністі жақсарттық. Кеңестерді, навигацияны және тапсырыс экрандарын да ретке келтірдік — " +
                "Sarqyt пайдалану ыңғайлырақ болды.",
            "We refreshed the launch screen, improved first-open performance, and polished the layout for iPhone " +
                "and iPad. We also tidied up hints, navigation, and order screens to make Sarqyt easier to use.",
        ),
    ),
    NewsEntry(
        id = "pickup",
        icon = SqIcons.QrCode2,
        badge = t("Как забрать", "Қалай алу керек", "Collecting"),
        title = t(
            "Бокс отдают по коду из приложения",
            "Бокс қосымшадағы код бойынша беріледі",
            "The box is handed over by a code",
        ),
        tint = Color(0xFFA78BFA) to Color(0xFF7C3AED),
        body = t(
            "После оплаты во вкладке «Билеты» появляется QR-код заказа. Его показывают на кассе в окно " +
                "выдачи — заведение сканирует код и отдаёт бокс. Ни имени, ни телефона называть не нужно.",
            "Төлемнен кейін «Билеттер» қойындысында тапсырыстың QR-коды пайда болады. Оны беру уақытында " +
                "кассада көрсетесіз — мекеме кодты сканерлеп, боксты береді. Атыңызды да, телефоныңызды да " +
                "айтудың қажеті жоқ.",
            "After payment a QR code appears on the Tickets tab. Show it at the counter during the pickup " +
                "window — the venue scans it and hands over the box. No name or phone number needed.",
        ),
    ),
)

/** Адрес поддержки — тот же, что на сайте: письма читает один и тот же человек. */
private const val SUPPORT_MAIL = "info@sarqytapp.com"
