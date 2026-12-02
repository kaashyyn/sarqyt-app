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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalFocusManager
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
import androidx.compose.foundation.layout.widthIn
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
import com.sarqyt.ui.icons.SqUi
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.layout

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
    /** Логотип заведения. В [venue] приходит одна из его позиций, и её фото — не логотип. */
    logoUrl: String?,
    listings: List<Listing>,
    origin: GeoPoint,
    reviews: MerchantReviews?,
    isFavourite: Boolean,
    isAlerted: Boolean,
    onBack: () -> Unit,
    onListingClick: (Listing) -> Unit,
    onToggleFavourite: () -> Unit,
    onAlertToggle: () -> Unit,
    modifier: Modifier = Modifier,
    cartQty: (Listing) -> Int = { 0 },
    onAddToCart: (Listing) -> Unit = {},
    onOpenCart: () -> Unit = {},
) {
    val distanceKm = remember(venue.lat, venue.lng, origin) { distanceKm(origin, venue) }
    // Город приходит идентификатором («almaty»), а показывать надо название.
    val cityName = remember(venue.city) {
        City.ALL.find { it.id == venue.city }?.name ?: venue.city
    }
    val usualTime = remember(listings) { usualPickupStart(listings) }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(venue.venueKey) { focusManager.clearFocus(force = true) }

    val count = reviews?.count ?: venue.reviewCount
    val rating = reviews?.rating?.takeIf { (reviews.count) > 0 } ?: venue.rating
    val hasBoxes = listings.any { !it.soldOut }

    BoxWithConstraints(modifier.fillMaxSize().background(Color.White)) {
        // Планшет — не большой телефон: фото садится карточкой в колонку.
        val wide = maxWidth >= WideScreen
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                VenueHero(
                    venue = venue,
                    logoUrl = logoUrl,
                    cityName = cityName,
                    wide = wide,
                    isFavourite = isFavourite,
                    onBack = onBack,
                    onToggleFavourite = onToggleFavourite,
                )
            }

            // Три факта одной полосой: оценка, где, когда.
            readableItem {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Sq.Gutter, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Оценка без отзывов — значение по умолчанию в базе,
                    // а не мнение покупателей; выдавать его за рейтинг нельзя.
                    VenueFact(
                        modifier = Modifier.weight(1f),
                        onClick = null,
                        top = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(SqUi.Star, null, tint = if (count > 0) Sq.Star else Sq.Muted, modifier = Modifier.size(18.dp))
                                Text(
                                    if (count > 0) formatRating(rating) else t("Новое", "Жаңа", "New"),
                                    color = Sq.Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                                )
                            }
                        },
                        bottom = if (count > 0) t("Оценка гостей", "Қонақтар бағасы", "Guest rating") else t("Пока без оценок", "Әзірге баға жоқ", "No ratings yet"),
                    )
                    FactDivider()
                    VenueFact(
                        modifier = Modifier.weight(1f),
                        onClick = { openMap(venue.lat, venue.lng, venue.name) },
                        top = { Text(distanceLabel(distanceKm), color = Sq.Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
                        bottom = venue.address.ifBlank { cityName },
                    )
                    FactDivider()
                    VenueFact(
                        modifier = Modifier.weight(1f),
                        onClick = null,
                        top = {
                            Text(
                                if (hasBoxes) t("Есть боксы", "Бокс бар", "Boxes out") else t("Разобрали", "Сатылып кетті", "All gone"),
                                color = if (hasBoxes) Sq.GreenText else Sq.Muted,
                                fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            )
                        },
                        bottom = usualTime?.let { t("Выдача с $it", "$it бастап", "Pickup from $it") } ?: t("Выдача вечером", "Кешке беріледі", "Evening pickup"),
                    )
                }
            }

            readableItem {
                SqMapButton(venue, Modifier.padding(horizontal = Sq.Gutter).fillMaxWidth())
            }

            readableItem {
                HomeSectionTitle(
                    if (listings.isEmpty()) t("Боксов сейчас нет", "Қазір бокс жоқ", "No boxes right now")
                    else t("Доступные боксы", "Қолжетімді бокстар", "Available boxes"),
                    onAll = null,
                )
            }

            boxGrid(
                listings = listings,
                keyPrefix = "v",
                venueImage = { logoUrl },
                distance = { null },
                inCart = cartQty,
                onClick = onListingClick,
                onAddToCart = onAddToCart,
                onOpenCart = onOpenCart,
                rowModifier = Modifier.widthIn(max = SarqytReadableWidth),
            )

            // Подписка на новые боксы — сразу под позициями.
            // Отзывов на странице нет: как у агрегаторов еды, от гостей
            // остаётся только оценка заведения — она в полосе под шапкой.
            readableItem {
                VenueAlertCard(
                    hasBoxes = listings.isNotEmpty(),
                    isAlerted = isAlerted,
                    onAlertToggle = onAlertToggle,
                )
            }

            item { Spacer(Modifier.navigationBarsPadding().height(24.dp)) }
        }
    }
}

/** Один факт в полосе под шапкой: крупное значение и подпись под ним. */
@Composable
private fun VenueFact(
    modifier: Modifier,
    onClick: (() -> Unit)?,
    top: @Composable () -> Unit,
    bottom: String,
) {
    Column(
        modifier
            .clip(Sq.Shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        top()
        Text(
            bottom, color = Sq.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun FactDivider() {
    Box(Modifier.width(1.dp).height(34.dp).background(Sq.Divider))
}

/** С какой ширины окно считается планшетным. iPad в портрете — 834 pt. */
private val WideScreen = 700.dp

/**
 * Шапка страницы как у Wolt и Glovo: сверху фирменная обложка, под ней на
 * белом — логотип, наезжающий на край обложки, тёмное название и категория.
 *
 * Обложка — логотип на размытом фоне его же цвета. Раньше здесь стояло
 * фото первой позиции: у Luma — растянутый круассан 459×292, мутный, с
 * белым названием поверх. Отдельной фотографии заведения у нас нет, а
 * вывеска узнаётся сразу и не зависит от того, что выставили сегодня.
 *
 * На планшете обложка садится в карточку читаемой ширины.
 */
@Composable
private fun VenueHero(
    venue: Listing,
    logoUrl: String?,
    cityName: String,
    wide: Boolean,
    isFavourite: Boolean,
    onBack: () -> Unit,
    onToggleFavourite: () -> Unit,
) {
    val shape = if (wide) Sq.CardShape else RoundedCornerShape(0.dp)
    val frame = if (wide) {
        Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp).height(220.dp)
    } else {
        Modifier.height(220.dp)
    }
    Readable {
        Column {
            Box(Modifier.fillMaxWidth().then(frame).clip(shape)) {
                LogoCover(logoUrl.orEmpty(), venue.name)
                // Лёгкое затемнение сверху — под статус-баром и кнопками.
                Box(
                    Modifier.fillMaxWidth().height(96.dp).background(
                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.18f), Color.Transparent)),
                    ),
                )
                val topInset = if (wide) Modifier else Modifier.statusBarsPadding()
                HeroButton(
                    icon = { com.sarqyt.ui.theme.SqChevron(rotation = -90f, tint = Sq.Ink) },
                    description = t("Назад", "Артқа", "Back"),
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.TopStart).then(topInset).padding(12.dp),
                )
                HeroButton(
                    icon = {
                        Icon(
                            if (isFavourite) SqUi.Heart else SqUi.HeartOutline, null,
                            tint = if (isFavourite) Sq.Red else Sq.Ink, modifier = Modifier.size(20.dp),
                        )
                    },
                    description = if (isFavourite) {
                        t("Убрать из избранного", "Таңдаулыдан алу", "Remove from favourites")
                    } else {
                        t("В избранное", "Таңдаулыға", "Add to favourites")
                    },
                    onClick = onToggleFavourite,
                    modifier = Modifier.align(Alignment.TopEnd).then(topInset).padding(12.dp),
                )
            }
            // Логотип наезжает на нижний край обложки, название — на белом.
            // Сдвиг вверх через layout, а не offset: offset оставил бы под
            // названием пустую полосу высотой с этот сдвиг.
            Column(
                Modifier.padding(horizontal = Sq.Gutter).layout { measurable, constraints ->
                    val overlap = 36.dp.roundToPx()
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, (placeable.height - overlap).coerceAtLeast(0)) {
                        placeable.place(0, -overlap)
                    }
                },
            ) {
                SqVenueAvatar(venue.name, logoUrl, size = 72.dp, ring = 4.dp, modifier = Modifier.shadow(6.dp, CircleShape))
                Spacer(Modifier.height(10.dp))
                Text(
                    venueTitle(venue.merchantId, venue.name),
                    color = Sq.Ink,
                    fontSize = 26.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${venue.category.title()} · $cityName",
                    color = Sq.Muted,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/** Белая круглая кнопка на фото — как «закрыть» и «сердечко» в карточке товара. */
@Composable
private fun HeroButton(
    icon: @Composable () -> Unit,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(40.dp)
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(Color.White)
            .clickable(onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { icon() }
}

/**
 * Содержимое страницы в колонке читаемой ширины по центру окна.
 * Во всю ширину идёт только фото-шапка.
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
    hasBoxes: Boolean,
    isAlerted: Boolean,
    onAlertToggle: () -> Unit,
) {
    Column(
        modifier = Modifier
            .padding(horizontal = Sq.Gutter, vertical = 12.dp)
            .fillMaxWidth()
            .clip(Sq.CardShape)
            .background(Sq.Mint)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(SqUi.Clock, null, tint = Sq.Green, modifier = Modifier.size(20.dp))
            Text(
                // Здесь раньше было «обычно выставляет боксы к 08:00», но
                // время бралось из начала выдачи сегодняшних боксов, а не из
                // истории заведения: фраза выдумывала привычку, которой мы
                // не знаем. Говорим только то, что видно сейчас.
                if (hasBoxes) {
                    t("Хотите знать о новых боксах?", "Жаңа бокстар туралы білгіңіз келе ме?", "Want to hear about new boxes?")
                } else {
                    t("Сейчас боксов нет", "Қазір бокс жоқ", "No boxes right now")
                },
                color = Sq.Ink,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = SqMedium,
            )
        }
        Spacer(Modifier.height(12.dp))
        if (isAlerted) {
            SqButton(
                t("Уведомления включены", "Хабарламалар қосулы", "Alerts on"),
                onClick = onAlertToggle,
                icon = SqUi.Bell,
                container = Color.White,
                content = Sq.GreenText,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            SqButton(
                t("Уведомить меня", "Маған хабарлау", "Notify me"),
                onClick = onAlertToggle,
                icon = SqUi.Bell,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(
            t(
                "Сообщим, когда заведение выставит новый бокс и приложение будет открыто.",
                "Мекеме жаңа бокс қойғанда және қолданба ашық болғанда хабарлаймыз.",
                "We'll tell you when a new box appears while the app is open.",
            ),
            color = Sq.Muted,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
