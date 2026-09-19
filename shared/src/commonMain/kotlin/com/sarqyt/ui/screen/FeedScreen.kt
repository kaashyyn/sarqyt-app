package com.sarqyt.ui.screen

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.icons.SqIcons
import coil3.compose.AsyncImage
import com.sarqyt.ui.theme.*
import com.sarqyt.ui.i18n.pickupLabel
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.i18n.pickupLabel
import com.sarqyt.ui.i18n.title
import com.sarqyt.ui.i18n.boxTitle
import com.sarqyt.model.Category
import com.sarqyt.model.City
import com.sarqyt.model.ComingSoonVenue
import com.sarqyt.model.Listing
import com.sarqyt.model.ListingKind
import com.sarqyt.platform.GeoPoint
import kotlin.math.*

/**
 * Витрина.
 *
 * Принимает поля, а не весь `SarqytUiState`: состояние — один объект, и
 * при любом его изменении (ожидание оплаты опрашивает сервер каждые
 * несколько секунд) новый экземпляр приходил сюда параметром и заставлял
 * перерисовывать всю ленту, включая карточки с картинками. Отдельные поля
 * при таком обновлении остаются теми же, и Compose пропускает экран целиком.
 *
 * [origin] — точка, от которой считается расстояние: центр выбранного города.
 * Раньше здесь были зашиты координаты Алматы, и в Шымкенте под каждым боксом
 * стояли сотни километров.
 */
@Composable
fun FeedScreen(
    listings: List<Listing>,
    selectedCategory: Category,
    /**
     * Запрос из панели поиска в шапке. Пока он не пуст, витрина уступает
     * место выдаче: hero, подборки и эко-вклад к запросу отношения не
     * имеют, и человек, который ищет конкретное кафе, пролистывал бы их
     * каждый раз заново. Ровно так же ведёт себя сайт.
     */
    query: String,
    isLoading: Boolean,
    origin: GeoPoint,
    /** Точка взята с устройства, а не из центра города. */
    hasLocation: Boolean,
    locating: Boolean,
    favourites: Set<String>,
    favouritesOnly: Boolean,
    savedMoney: Int,
    savedCo2: Float,
    onCategorySelect: (Category) -> Unit,
    onListingClick: (Listing) -> Unit,
    onToggleFavourite: (Listing) -> Unit,
    onToggleFavouritesOnly: () -> Unit,
    onUseLocation: () -> Unit,
    onAddToCart: (Listing) -> Unit,
    onMapClick: () -> Unit,
    onRetry: () -> Unit,
    onVenuesClick: () -> Unit = {},
    /** Радиус из фильтров; `null` — весь город. Нужен пустой витрине. */
    radiusKm: Int? = null,
    /** Следующий шаг радиуса для кнопки «Увеличить»; `null` — дальше только весь город. */
    nextRadiusKm: Int? = null,
    onIncreaseRadius: () -> Unit = {},
    nearbyVenues: List<NearbyVenue> = emptyList(),
    onVenueClick: (Listing) -> Unit = {},
    notifyOn: Boolean = false,
    onNotify: () -> Unit = {},
    /**
     * В фильтрах выбрано что-то кроме значений по умолчанию. Тогда витрина
     * — один список в выбранном порядке: подборки сортируют боксы сами,
     * и «По цене ↑» в них ничего не меняла.
     */
    filtersActive: Boolean = false,
    /** Переключатель «Боксы | Заведения» наверху ленты. */
    onShowVenues: () -> Unit = {},
    /** Заведения на подключении в выбранном городе; блок «Скоро в Sarqyt». */
    comingSoon: List<ComingSoonVenue> = emptyList(),
    modifier: Modifier = Modifier,
) {
    if (query.isNotBlank()) {
        SearchResults(
            listings = listings,
            query = query,
            isLoading = isLoading,
            origin = origin,
            favourites = favourites,
            onListingClick = onListingClick,
            onToggleFavourite = onToggleFavourite,
            onAddToCart = onAddToCart,
            modifier = modifier,
        )
        return
    }

    val isDark = LocalDarkTheme.current
    var collection by remember { mutableStateOf<Int?>(null) }
    val recommended = remember(listings) { listings.sortedWith(compareByDescending<Listing> { it.reviewCount }.thenByDescending { it.rating }) }
    val urgent = remember(listings) { listings.filter { !it.soldOut }.sortedWith(compareBy<Listing> { if (it.expiresAt > 0) it.expiresAt else Long.MAX_VALUE }.thenBy { it.bagsLeft }) }
    val fresh = remember(listings) { listings.filter { it.isNewPartner } }
    val titles = listOf(t("Рекомендуем вам", "Сізге ұсынамыз", "Recommended for you"), t("Сохрани, пока не поздно", "Кеш болмай тұрғанда құтқар", "Save before it’s too late"), t("Новые Сюрприз-боксы", "Жаңа тосынсый бокстар", "New surprise boxes"))
    val groups = listOf(recommended, urgent, fresh)
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (collection == null) {
            item(key = "boxes-venues") {
                BoxesVenuesSwitch(venuesSelected = false, onSelect = { venues -> if (venues) onShowVenues() })
            }
        }
        if (collection != null) {
            item { TextButton(onClick = { collection = null }) { Text(t("← Все подборки", "← Барлық топтамалар", "← All collections"), color = sarqytAccent()) } }
        }
        // Скелетоны — только когда показывать нечего. При обновлении
        // потягиванием витрина остаётся на месте: подменять готовые
        // карточки заглушками значит ронять и прокрутку, и позицию
        // пальца — экран дёргается на ровном месте.
        if (isLoading && listings.isEmpty()) {
            items(3, key = { "skeleton-$it" }) { SkeletonCard() }
        } else if (listings.isEmpty()) {
            item(key = "sold-out") {
                SoldOutCard(
                    radiusKm = radiusKm,
                    nextRadiusKm = nextRadiusKm,
                    onIncreaseRadius = onIncreaseRadius,
                    onRetry = onRetry,
                    notifyOn = notifyOn,
                    onNotify = onNotify,
                )
            }
            if (nearbyVenues.isNotEmpty()) {
                item(key = "nearby-heading") {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t("Заведения поблизости", "Маңайдағы мекемелер", "Venues nearby"), Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = if (isDark) DarkText else SlateText)
                        TextButton(onClick = onVenuesClick) { Text(t("Все заведения ›", "Барлық мекемелер ›", "All venues ›"), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = sarqytAccent()) }
                    }
                }
                item(key = "nearby-row") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(nearbyVenues, key = { it.venue.id }) { nearby ->
                            NearbyVenueCard(nearby, onClick = { onVenueClick(nearby.venue.asProfile()) })
                        }
                    }
                }
            }
        } else if (filtersActive) {
            item(key = "filtered-heading") {
                Text(
                    t(
                        "Найдено: ${listings.size}",
                        "Табылды: ${listings.size}",
                        "Found: ${listings.size}",
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) DarkText else SlateText,
                )
            }
            items(listings, key = { "filtered-${it.id}" }) { listing ->
                Box(Modifier.padding(horizontal = 16.dp)) {
                    ListingCard(listing, origin, listing.venueKey in favourites, { onListingClick(listing) }, { onToggleFavourite(listing) }, { onAddToCart(listing) })
                }
            }
        } else {
            groups.forEachIndexed { index, group ->
                if (group.isNotEmpty() && (collection == null || collection == index)) {
                    item(key = "heading-$index") {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(titles[index], Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (isDark) DarkText else SlateText)
                            if (collection == null) TextButton(onClick = { collection = index }) { Text(t("Все ›", "Бәрі ›", "All ›"), fontSize = 12.sp, color = sarqytAccent()) }
                        }
                    }
                    if (collection != null || index == 2) {
                        items(group, key = { "group-$index-${it.id}" }) { listing ->
                            Box(Modifier.padding(horizontal = 16.dp)) { ListingCard(listing, origin, listing.venueKey in favourites, { onListingClick(listing) }, { onToggleFavourite(listing) }, { onAddToCart(listing) }) }
                        }
                    } else {
                        item(key = "row-$index") {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(group, key = { it.id }) { listing ->
                                    Box(Modifier.width(260.dp)) { ListingCard(listing, origin, listing.venueKey in favourites, { onListingClick(listing) }, { onToggleFavourite(listing) }, { onAddToCart(listing) }) }
                                }
                            }
                        }
                    }
                }
            }
        }
        // «Скоро в Sarqyt» — внизу витрины, но выше навигации: подборка
        // с боксами на сегодня важнее обещания, а пустой витрине она и
        // вовсе единственное, что можно показать вместо «ничего нет».
        if (comingSoon.isNotEmpty() && collection == null && !filtersActive) {
            item(key = "coming-soon-header") { ComingSoonHeader(isDark, comingSoon.size) }
            item(key = "coming-soon-row") { ComingSoonCarousel(comingSoon) }
        }
        if (listings.isNotEmpty()) item(key = "catalog-navigation") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onVenuesClick) { Text(t("Все заведения", "Барлық мекемелер", "All venues"), color = sarqytAccent(), fontSize = 12.sp) }
                TextButton(onClick = onToggleFavouritesOnly) { Text(if (favouritesOnly) t("Показать все", "Бәрін көрсету", "Show all") else t("Избранное", "Таңдаулы", "Favourites"), color = sarqytAccent(), fontSize = 12.sp) }
            }
        }

    }
}

/**
 * Во сколько колонок раскладывать карточки при такой ширине.
 *
 * Планшет — не большой телефон: карточка-билет, растянутая на всю
 * читаемую колонку в 760 dp, читается в два захода — название слева,
 * цена у другого края. Два столбца дают ту же ширину карточки, что
 * и на телефоне, ради которой её и рисовали.
 */
internal fun columnsFor(width: Dp): Int = if (width >= 620.dp) 2 else 1

/**
 * Ряд карточек с добивкой пустотой.
 *
 * Последний ряд почти всегда неполный, и без распорок единственная
 * карточка в нём растянулась бы на всю ширину — ровно то, от чего
 * колонки и заводились.
 */
@Composable
internal fun <T> GridRow(
    row: List<T>,
    columns: Int,
    content: @Composable (T) -> Unit,
) {
    Row(Modifier.fillMaxWidth()) {
        row.forEach { item ->
            Box(Modifier.weight(1f)) { content(item) }
        }
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun SearchResults(
    listings: List<Listing>,
    query: String,
    isLoading: Boolean,
    origin: GeoPoint,
    favourites: Set<String>,
    onListingClick: (Listing) -> Unit,
    onToggleFavourite: (Listing) -> Unit,
    onAddToCart: (Listing) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalDarkTheme.current
    BoxWithConstraints(modifier.fillMaxSize()) {
    val columns = columnsFor(maxWidth)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 100.dp),
    ) {
        item(key = "search_header", contentType = "section_header") {
            Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp)) {
                Text(
                    text = t("Поиск: «$query»", "Іздеу: «$query»", "Search: “$query”"),
                    color = if (isDark) DarkText else SlateText,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                if (!isLoading) {
                    Text(
                        text = t(
                            "Нашлось ${listings.size}",
                            "${listings.size} табылды",
                            "${listings.size} found",
                        ),
                        color = if (isDark) DarkTextMuted else SlateTextMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }

        if (isLoading && listings.isEmpty()) {
            items(3, key = { "skeleton-$it" }) { SkeletonCard() }
        } else if (listings.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        SqIcons.Search,
                        contentDescription = null,
                        tint = if (isDark) DarkTextLight else SlateTextLight,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = t(
                            "По запросу ничего не нашлось",
                            "Сұрау бойынша ештеңе табылмады",
                            "Nothing matched your search",
                        ),
                        color = if (isDark) DarkText else SlateText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                    Text(
                        text = t(
                            "Попробуйте название заведения, блюдо или улицу — или смените город в профиле.",
                            "Мекеменің атын, тағамды немесе көшені жазып көріңіз — не профильде қаланы ауыстырыңыз.",
                            "Try a venue name, a dish or a street — or change the city in your profile.",
                        ),
                        color = if (isDark) DarkTextMuted else SlateTextMuted,
                        fontSize = 13.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        } else {
            items(
                listings.chunked(columns),
                key = { row -> row.first().id },
                contentType = { "listing" },
            ) { row ->
                GridRow(row, columns) { listing ->
                    ListingCard(
                        listing = listing,
                        origin = origin,
                        isFavourite = listing.venueKey in favourites,
                        onClick = { onListingClick(listing) },
                        onToggleFavourite = { onToggleFavourite(listing) },
                        onAddToCart = { onAddToCart(listing) },
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun ListingCard(
    listing: Listing,
    origin: GeoPoint,
    isFavourite: Boolean,
    onClick: () -> Unit,
    onToggleFavourite: () -> Unit,
    onAddToCart: () -> Unit,
) {
    val distance = remember(listing.lat, listing.lng, origin) { haversine(origin.lat, origin.lng, listing.lat, listing.lng) }
    val isDark = LocalDarkTheme.current
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(if (isDark) DarkCard else Color.White).border(1.dp, if (isDark) DarkBorder else SlateBorder, shape).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().height(128.dp)) {
            AsyncImage(listing.imageUrl, listing.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)))))
            Text(
                if (listing.soldOut) t("Распродано", "Сатылып кетті", "Sold out") else t("Осталось ${listing.bagsLeft}", "${listing.bagsLeft} қалды", "${listing.bagsLeft} left"),
                color = SarqytGreenDark, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(10.dp).background(Color(0xFFFEF9BF), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
            )
            IconButton(onClick = onToggleFavourite, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                Icon(if (isFavourite) SqIcons.Favorite else SqIcons.FavoriteBorder,
                    t("Избранное", "Таңдаулы", "Favourite"), tint = if (isFavourite) KaspiRed else SlateTextMuted,
                    modifier = Modifier.background(Color.White.copy(alpha = 0.9f), CircleShape).padding(8.dp).size(16.dp))
            }
            Row(Modifier.align(Alignment.BottomStart).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(32.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                    Text(listing.name.take(1).uppercase(), color = SarqytGreenDark, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Text(listing.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(listing.boxTitle(), color = if (isDark) DarkText else SlateText, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listing.pickupLabel(), color = if (isDark) DarkTextMuted else SlateTextMuted, fontSize = 11.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            HorizontalDivider(color = if (isDark) DarkBorder else SlateBorder)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (listing.reviewCount > 0) {
                    Row(Modifier.background(SarqytGreenDark, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(SqIcons.Star, null, tint = Color.White, modifier = Modifier.size(10.dp))
                        Text(listing.rating.formatOneDecimal(), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                } else Text(t("Новое", "Жаңа", "New"), color = sarqytAccent(), fontSize = 10.sp, lineHeight = 14.sp)
                Text(t(" • $distance км", " • $distance км", " • $distance km"), modifier = Modifier.weight(1f), color = SlateTextMuted, fontSize = 10.sp, lineHeight = 14.sp)
                if (listing.oldPrice > listing.price) Text("${listing.oldPrice.formatTenge()} ₸", color = SlateTextLight, fontSize = 9.sp, textDecoration = TextDecoration.LineThrough)
                Text(" ${listing.price.formatTenge()} ₸", color = sarqytAccent(), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SkeletonCard() {
    val shimmerColors = listOf(
        MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
        MaterialTheme.colorScheme.outline.copy(alpha = 0.1f),
        MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    )
    val transition = rememberInfiniteTransition(label = "shimmer")
    val xOffset by transition.animateFloat(
        initialValue = -400f, targetValue = 400f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "shimmer"
    )
    val shimmerBrush = Brush.linearGradient(shimmerColors, start = Offset(xOffset, 0f), end = Offset(xOffset + 400f, 0f))

    Card(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = if (LocalDarkTheme.current) DarkCard else SlateCard)
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().height(160.dp).background(shimmerBrush))
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.width(96.dp).height(16.dp).clip(RoundedCornerShape(8.dp)).background(shimmerBrush))
                Box(modifier = Modifier.width(64.dp).height(24.dp).clip(RoundedCornerShape(8.dp)).background(shimmerBrush))
            }
        }
    }
}

/**
 * Расстояние по прямой, в километрах, уже готовое к показу.
 *
 * Не приватная: то же расстояние показывает страница заведения, а вторая
 * копия формулы однажды разошлась бы с этой на десятые доли — и один и тот
 * же бокс оказался бы «в 1.2 км» в ленте и «в 1.3 км» на странице.
 */
internal fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): String {
    val R = 6371.0
    val dLat = (lat2 - lat1).toRadians()
    val dLon = (lon2 - lon1).toRadians()
    val a = sin(dLat / 2).pow(2) + cos(lat1.toRadians()) * cos(lat2.toRadians()) * sin(dLon / 2).pow(2)
    return (R * 2 * atan2(sqrt(a), sqrt(1 - a))).formatOneDecimal()
}

/** Заведение для блока «Заведения поблизости» на пустой витрине. */
data class NearbyVenue(
    val venue: com.sarqyt.model.Venue,
    val soldOut: Boolean,
    /** Во сколько обычно выставляет боксы, «17:00»; `null` — неизвестно. */
    val nextBoxAt: String?,
)

/**
 * «Все боксы расхватили!» — вместо серой строки «боксов нет».
 *
 * Пустая витрина вечером — обычное дело, а не ошибка, и экран должен
 * предлагать, что делать дальше: поискать шире или дождаться новых.
 */
@Composable
private fun SoldOutCard(
    radiusKm: Int?,
    nextRadiusKm: Int?,
    onIncreaseRadius: () -> Unit,
    onRetry: () -> Unit,
    notifyOn: Boolean,
    onNotify: () -> Unit,
) {
    val isDark = LocalDarkTheme.current
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(if (isDark) DarkCard else SlateCard)
            .border(1.dp, if (isDark) DarkBorder else SlateBorder, RoundedCornerShape(28.dp))
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Бокс мягко «дышит», а вокруг расходится кольцо: пустая витрина
        // выглядит ожиданием новых боксов, а не сломанным экраном.
        val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "sold-out")
        val scale = pulse.animateFloat(
            initialValue = 1f,
            targetValue = 1.08f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(1200, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "scale",
        )
        val ring = pulse.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(1800, easing = androidx.compose.animation.core.LinearEasing),
            ),
            label = "ring",
        )
        Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(104.dp)
                    .graphicsLayer {
                        scaleX = (80f + 24f * ring.value) / 104f
                        scaleY = scaleX
                        alpha = 1f - ring.value
                    }
                    .clip(CircleShape)
                    .background(SarqytGreenDark.copy(alpha = 0.18f)),
            )
            Box(
                Modifier.size(80.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value }.clip(CircleShape).background(SarqytGreenDark),
                contentAlignment = Alignment.Center,
            ) {
                Icon(SqIcons.CardGiftcard, null, tint = Color.White, modifier = Modifier.size(38.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(t("Все боксы расхватили!", "Барлық бокстарды алып кетті!", "All boxes are gone!"), color = onSurface, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        val bold = androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.ExtraBold, color = onSurface)
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                if (radiusKm != null) {
                    // Казахская фраза начинается с числа, а t() подставила бы вместо
                    // пустой строки русское «В радиусе », поэтому префикс только не для kk.
                    if (t("ru", "kk", "en") != "kk") append(t("В радиусе ", "", "There are no free boxes within "))
                    pushStyle(bold); append(t("$radiusKm км", "$radiusKm км", "$radiusKm km")); pop()
                    append(t(
                        " прямо сейчас нет свободных боксов. Заведения выкладывают еду в течение дня.",
                        " радиуста қазір бос бокс жоқ. Мекемелер тағамды күні бойы қояды.",
                        " right now. Venues put food out during the day.",
                    ))
                } else {
                    append(t(
                        "В вашем городе прямо сейчас нет свободных боксов. Заведения выкладывают еду в течение дня.",
                        "Қалаңызда қазір бос бокс жоқ. Мекемелер тағамды күні бойы қояды.",
                        "There are no free boxes in your city right now. Venues put food out during the day.",
                    ))
                }
            },
            color = muted, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = if (radiusKm != null) onIncreaseRadius else onRetry,
            colors = ButtonDefaults.buttonColors(containerColor = SarqytGreenDark),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
        ) {
            if (radiusKm != null) {
                Icon(SqIcons.Explore, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(
                when {
                    radiusKm == null -> t("Обновить", "Жаңарту", "Refresh")
                    nextRadiusKm != null -> t("Увеличить радиус поиска до $nextRadiusKm км", "Іздеу радиусын $nextRadiusKm км-ге ұлғайту", "Increase search radius to $nextRadiusKm km")
                    else -> t("Искать по всему городу", "Бүкіл қала бойынша іздеу", "Search the whole city")
                },
                color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp,
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onNotify,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, if (isDark) DarkBorder else Color(0xFFE2E8F0)),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = if (isDark) DarkSurfaceAlt else Color(0xFFF8FAFC)),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
        ) {
            Icon(if (notifyOn) SqIcons.Notifications else SqIcons.NotificationsNone, null, tint = if (notifyOn) sarqytAccent() else onSurface, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                if (notifyOn) t("Уведомления включены", "Хабарламалар қосулы", "Alerts are on")
                else t("Уведомить о новых боксах", "Жаңа бокстар туралы хабарлау", "Notify me about new boxes"),
                color = if (notifyOn) sarqytAccent() else onSurface, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun NearbyVenueCard(nearby: NearbyVenue, onClick: () -> Unit) {
    val isDark = LocalDarkTheme.current
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val border = if (isDark) DarkBorder else SlateBorder
    val venue = nearby.venue
    Column(
        Modifier
            .width(230.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (isDark) DarkCard else SlateCard)
            .border(1.dp, border, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(SarqytGreenDark), contentAlignment = Alignment.Center) {
                if (venue.imageUrl.isNotBlank()) {
                    coil3.compose.AsyncImage(model = venue.imageUrl, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(venue.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.weight(1f))
            if (nearby.soldOut) {
                Box(Modifier.clip(RoundedCornerShape(50)).background(if (isDark) DarkSurfaceAlt else Color(0xFFF1F5F9)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text(t("Распродано", "Сатылып кетті", "Sold out"), color = muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(venue.name, color = onSurface, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Text(venue.category.title(), color = muted, fontSize = 13.sp, maxLines = 1)
        HorizontalDivider(color = border, modifier = Modifier.padding(vertical = 10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (venue.reviewCount > 0) {
                Row(
                    Modifier.clip(RoundedCornerShape(6.dp)).background(SarqytGreenDark).padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(SqIcons.Star, null, tint = Color.White, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(venue.rating.formatOneDecimal(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    t(" ${venue.reviewCount} ${ruPlural(venue.reviewCount, "отзыв", "отзыва", "отзывов")}", " ${venue.reviewCount} пікір", " ${venue.reviewCount} reviews"),
                    color = muted, fontSize = 12.sp, maxLines = 1,
                )
            } else {
                Text(t("Новое заведение", "Жаңа мекеме", "New venue"), color = sarqytAccent(), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            nearby.nextBoxAt?.let {
                Text(t("След. бокс ~$it", "Келесі бокс ~$it", "Next box ~$it"), color = sarqytAccent(), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
