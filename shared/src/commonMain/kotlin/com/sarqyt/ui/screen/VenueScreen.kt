package com.sarqyt.ui.screen

import com.sarqyt.viewmodel.ReviewReportState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.BorderStroke
import coil3.compose.AsyncImage
import com.sarqyt.model.City
import com.sarqyt.model.Listing
import com.sarqyt.model.MerchantReviews
import com.sarqyt.model.usualPickupStart
import com.sarqyt.platform.GeoPoint
import com.sarqyt.platform.openMap
import com.sarqyt.ui.i18n.pickupLabel
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.i18n.pickupLabel
import com.sarqyt.ui.i18n.title
import com.sarqyt.ui.i18n.boxTitle
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.SarqytReadableWidth
import com.sarqyt.ui.theme.*

/**
 * Страница заведения: всё, что оно выставило, и кто оно такое.
 *
 * Появилась потому, что карточка бокса отвечала только на «что берём»,
 * а человек, которому понравилась пекарня, не мог ни посмотреть, что у неё
 * ещё есть сегодня, ни узнать, во сколько она обычно выставляет боксы,
 * ни попросить сообщить о следующем. Он видел один бокс, и когда бокс
 * заканчивался, заведение исчезало вместе с ним.
 *
 * Данные берутся из уже загруженного каталога, а не отдельным запросом:
 * страница открывается с карточки, то есть каталог заведомо в памяти.
 *
 * @param listings всё, что заведение выставило сейчас; пусто — боксы разобрали
 * @param onAlertToggle подписка на новые боксы этого заведения
 */
@Composable
fun VenueScreen(
    venue: Listing,
    listings: List<Listing>,
    origin: GeoPoint,
    reviews: MerchantReviews?,
    reviewsLoading: Boolean,
    isFavourite: Boolean,
    isAlerted: Boolean,
    onBack: () -> Unit,
    onListingClick: (Listing) -> Unit,
    onToggleFavourite: () -> Unit,
    onAlertToggle: () -> Unit,
    onReportReview: (String) -> Unit,
    reviewReports: ReviewReportState = ReviewReportState(),
    modifier: Modifier = Modifier,
) {
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder

    val distance = remember(venue.lat, venue.lng, origin) {
        haversine(origin.lat, origin.lng, venue.lat, venue.lng)
    }
    // Город приходит идентификатором («almaty»), а показывать надо название.
    val cityName = remember(venue.city) {
        City.ALL.find { it.id == venue.city }?.name ?: venue.city
    }
    val usualTime = remember(listings) { usualPickupStart(listings) }

    var showReviews by remember { mutableStateOf(false) }
    val count = reviews?.count ?: venue.reviewCount

    BoxWithConstraints(modifier.fillMaxSize().background(if (isDark) DarkBackground else SlateBackground)) {
        // Планшет — не большой телефон. Шапка во всю ширину, растянутая
        // на 1200 pt ландшафта, превращается в приплюснутую полосу, поэтому
        // на широком экране фото становится карточкой в той же колонке.
        val wide = maxWidth >= WideScreen
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                VenueHero(
                    venue = venue,
                    cityName = cityName,
                    wide = wide,
                    isFavourite = isFavourite,
                    onBack = onBack,
                    onToggleFavourite = onToggleFavourite,
                )
            }

            // Три факта одной полосой, как в макете: оценка, где, когда.
            readableItem {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(if (wide) Modifier.padding(horizontal = 20.dp).clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp)) else Modifier)
                        .background(surface)
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Оценка без отзывов — значение по умолчанию в базе,
                    // а не мнение покупателей; выдавать его за рейтинг нельзя.
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { showReviews = true }.padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            Modifier.clip(RoundedCornerShape(6.dp)).background(if (count > 0) SarqytGreenDark else (if (isDark) DarkSurfaceAlt else Color(0xFFF1F5F9))).padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(SqIcons.Star, null, tint = if (count > 0) Color.White else muted, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (count > 0) venue.rating.formatOneDecimal() else "—", color = if (count > 0) Color.White else muted, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Text(
                            if (count > 0) t("$count отзывов ›", "$count пікір ›", "$count reviews ›") else t("Нет отзывов", "Пікір жоқ", "No reviews"),
                            color = muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    FactDivider(border)
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { openMap(venue.lat, venue.lng, venue.name) }.padding(vertical = 4.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(t("$distance км", "$distance км", "$distance km"), color = onSurface, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                        Text(venue.address.ifBlank { cityName }, color = muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                    FactDivider(border)
                    Column(Modifier.weight(1f).padding(vertical = 4.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (listings.any { !it.soldOut }) t("Есть боксы", "Бокс бар", "Boxes out") else t("Разобрали", "Сатылып кетті", "All gone"),
                            color = if (listings.any { !it.soldOut }) sarqytAccent() else muted,
                            fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            usualTime?.let { t("Выдача с $it", "$it бастап", "Pickup from $it") } ?: t("Выдача вечером", "Кешке беріледі", "Evening pickup"),
                            color = muted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }

            readableItem {
                SectionTitle(
                    if (listings.isEmpty()) t("Боксов сейчас нет", "Қазір бокс жоқ", "No boxes right now")
                    else t("Доступные сюрприз-боксы", "Қолжетімді тосынсый бокстар", "Available surprise boxes"),
                    onSurface,
                )
            }

            items(listings, key = { it.id }) { listing ->
                Readable {
                    VenueListingCard(listing = listing, isDark = isDark, onClick = { onListingClick(listing) })
                }
            }

            // Когда брать нечего, «обычно выставляет к 20:00» — ответ на
            // «а когда приходить». Поэтому блок стоит здесь, а не в подвале.
            readableItem {
                VenueAlertCard(
                    usualTime = usualTime,
                    hasBoxes = listings.isNotEmpty(),
                    isAlerted = isAlerted,
                    onAlertToggle = onAlertToggle,
                    isDark = isDark,
                )
            }

            readableItem {
                ReviewsSection(
                    reviews = reviews,
                    loading = reviewsLoading,
                    isDark = isDark,
                    onReport = onReportReview,
                    reportState = reviewReports,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }

            item { Spacer(Modifier.navigationBarsPadding().height(24.dp)) }
        }
    }

    if (showReviews) {
        VenueReviewsSheet(
            reviews = reviews,
            loading = reviewsLoading,
            isDark = isDark,
            onReport = onReportReview,
                    reportState = reviewReports,
            onDismiss = { showReviews = false },
        )
    }
}

@Composable
private fun FactDivider(color: Color) {
    Box(Modifier.width(1.dp).height(34.dp).background(color))
}

/** Отзывы по нажатию на оценку — отдельной шторкой, не пролистывая страницу. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun VenueReviewsSheet(
    reviews: MerchantReviews?,
    loading: Boolean,
    isDark: Boolean,
    onReport: (String) -> Unit,
    onDismiss: () -> Unit,
    reportState: ReviewReportState = ReviewReportState(),
) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = if (isDark) DarkCard else SlateCard,
    ) {
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth()) {
            item {
                ReviewsSection(
                    reviews = reviews,
                    loading = loading,
                    isDark = isDark,
                    onReport = onReport,
                    reportState = reportState,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
                )
            }
        }
    }
}

/** Карточка бокса как в макете: фото с остатком, название, окно выдачи и цена. */
@Composable
private fun VenueListingCard(listing: Listing, isDark: Boolean, onClick: () -> Unit) {
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (isDark) DarkCard else SlateCard)
            .border(1.dp, if (isDark) DarkBorder else SlateBorder, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().height(150.dp)) {
            AsyncImage(
                model = listing.imageUrl,
                contentDescription = listing.headline,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (listing.soldOut) Color(0xFFF1F5F9) else Color(0xFFFEF3C7))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    if (listing.soldOut) t("Разобрали", "Сатылып кетті", "All gone") else t("Осталось ${listing.bagsLeft}", "${listing.bagsLeft} қалды", "${listing.bagsLeft} left"),
                    color = if (listing.soldOut) SlateTextMuted else Color(0xFF166534),
                    fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(listing.boxTitle(), color = onSurface, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${listing.pickupLabel()} • ${t("Самовывоз", "Өзі алып кету", "Pickup")}",
                    color = muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            // Цена бокса — та же, что на карточке в ленте; итог со сбором
            // называют карточка бокса и экран оплаты.
            if (listing.oldPrice > 0) {
                Text("${listing.oldPrice.formatTenge()} ₸", color = subtle, fontSize = 13.sp, textDecoration = TextDecoration.LineThrough)
                Spacer(Modifier.width(6.dp))
            }
            Text("${listing.price.formatTenge()} ₸", color = sarqytAccent(), fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

/** С какой ширины окно считается планшетным. iPad в портрете — 834 pt. */
private val WideScreen = 700.dp

/**
 * Шапка страницы: фото заведения с его названием.
 *
 * На телефоне — во всю ширину экрана, край в край: так это выглядит
 * в любом приложении с карточкой места. На планшете тот же приём даёт
 * широкую низкую полосу, поэтому фото садится в карточку читаемой
 * ширины — с полями, скруглением и отступом от статус-бара.
 */
@Composable
private fun VenueHero(
    venue: Listing,
    cityName: String,
    wide: Boolean,
    isFavourite: Boolean,
    onBack: () -> Unit,
    onToggleFavourite: () -> Unit,
) {
    val shape = if (wide) RoundedCornerShape(28.dp) else RoundedCornerShape(0.dp)
    val frame = if (wide) {
        Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp).height(300.dp)
    } else {
        Modifier.height(230.dp)
    }
    Readable {
        Box(Modifier.fillMaxWidth().then(frame).clip(shape)) {
            AsyncImage(
                model = venue.imageUrl,
                contentDescription = venue.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // Затемнение сверху и снизу: сверху под ним лежат кнопки,
            // снизу — название. На светлом кадре белое по белому пропадает.
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.75f)),
                    ),
                ),
            )
            // На телефоне шапка уходит под статус-бар, и отступ нужен самим
            // кнопкам; на планшете его уже взяла на себя рамка карточки.
            val topInset = if (wide) Modifier else Modifier.statusBarsPadding()
            RoundIconButton(
                icon = SqIcons.ArrowBack,
                description = t("Назад", "Артқа", "Back"),
                onClick = onBack,
                modifier = Modifier.align(Alignment.TopStart).then(topInset).padding(14.dp),
            )
            RoundIconButton(
                icon = if (isFavourite) SqIcons.Favorite else SqIcons.FavoriteBorder,
                description = if (isFavourite) {
                    t("Убрать из избранного", "Таңдаулыдан алу", "Remove from favourites")
                } else {
                    t("В избранное", "Таңдаулыға", "Add to favourites")
                },
                tint = if (isFavourite) Color(0xFFFF7257) else Color.White,
                onClick = onToggleFavourite,
                modifier = Modifier.align(Alignment.TopEnd).then(topInset).padding(14.dp),
            )
            Row(
                Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(Color.White).padding(2.dp).clip(CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(model = venue.imageUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        venue.name,
                        color = Color.White,
                        fontSize = 24.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${venue.category.title()} · $cityName",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

/**
 * Содержимое страницы в колонке читаемой ширины по центру окна.
 *
 * Во всю ширину идёт только фото-шапка. Строка бокса, растянутая на
 * планшете в ландшафте на 1200 pt, превращается в название слева, цену
 * справа и метр пустоты между ними — читать её глазами приходится в два
 * захода.
 */
@Composable
private fun Readable(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = SarqytReadableWidth).fillMaxWidth()) { content() }
    }
}

private fun LazyListScope.readableItem(content: @Composable () -> Unit) {
    item { Readable(content) }
}

@Composable
private fun SectionTitle(text: String, color: Color) {
    Text(
        text,
        color = color,
        fontSize = 18.sp,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun RoundIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
) {
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            // Тёмная подложка, а не голая иконка: фото у заведений разные,
            // и белая стрелка на светлом кадре пропадает совсем.
            .background(Color(0xFF0B1F18).copy(alpha = 0.62f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(20.dp))
    }
}

/**
 * «Обычно выставляет к 20:00» и подписка на следующий бокс.
 *
 * Подписка — местная, без сервера: приложение уже перечитывает каталог,
 * пока открыто, и сообщает о новом боксе отслеживаемого заведения
 * (см. `SarqytViewModel.loadListings`). Обещать уведомление при закрытом
 * приложении мы не можем и поэтому не обещаем — подпись говорит ровно то,
 * что произойдёт на самом деле.
 */
@Composable
private fun VenueAlertCard(
    usualTime: String?,
    hasBoxes: Boolean,
    isAlerted: Boolean,
    onAlertToggle: () -> Unit,
    isDark: Boolean,
) {
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    Column(
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(if (isDark) DarkSurfaceAlt else SarqytGreenExtraLight)
            .border(1.dp, sarqytAccent().copy(alpha = 0.25f), RoundedCornerShape(22.dp))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(SqIcons.Schedule, null, tint = sarqytAccent(), modifier = Modifier.size(20.dp))
            Text(
                if (usualTime != null) {
                    t(
                        "Обычно выставляет боксы к $usualTime",
                        "Әдетте бокстарды $usualTime-ге қояды",
                        "Usually puts boxes out around $usualTime",
                    )
                } else if (hasBoxes) {
                    t("Боксы уже на витрине", "Бокстар витринада", "Boxes are out now")
                } else {
                    t(
                        "Заведение выставляет боксы ближе к вечеру",
                        "Мекеме бокстарды кешке қарай қояды",
                        "This venue puts boxes out closer to the evening",
                    )
                },
                color = onSurface,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(12.dp))
        if (isAlerted) {
            OutlinedButton(
                onClick = onAlertToggle,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, sarqytAccent().copy(alpha = 0.55f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = sarqytAccent()),
            ) {
                Icon(SqIcons.Notifications, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    t("Уведомления включены", "Хабарламалар қосулы", "Alerts on"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
            }
        } else {
            Button(
                onClick = onAlertToggle,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SarqytGreen),
            ) {
                Icon(SqIcons.NotificationsNone, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    t("Уведомить меня", "Маған хабарлау", "Notify me"),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
            }
        }
        Text(
            t(
                "Сообщим, когда заведение выставит новый бокс и приложение будет открыто.",
                "Мекеме жаңа бокс қойғанда және қолданба ашық болғанда хабарлаймыз.",
                "We'll tell you when a new box appears while the app is open.",
            ),
            color = muted,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
