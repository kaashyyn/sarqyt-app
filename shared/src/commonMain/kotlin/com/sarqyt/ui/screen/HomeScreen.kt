package com.sarqyt.ui.screen

import sarqyt.shared.generated.resources.sq_cat_think
import androidx.compose.foundation.shape.CircleShape
import com.sarqyt.ui.theme.sqSheetHeight
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import com.sarqyt.ui.theme.SqRefreshDistance
import com.sarqyt.ui.theme.SqRefreshSpinner
import com.sarqyt.ui.theme.SqRefreshSpinnerSize
import com.sarqyt.ui.theme.pullOffset
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.sarqyt.platform.GeoPoint
import com.sarqyt.model.Category
import com.sarqyt.model.ComingSoonVenue
import com.sarqyt.model.Listing
import sarqyt.shared.generated.resources.sq_cat_check
import com.sarqyt.ui.theme.formatRating
import com.sarqyt.ui.i18n.title
import com.sarqyt.model.NewsPost
import com.sarqyt.platform.nowEpochSeconds
import com.sarqyt.ui.i18n.boxTitle
import com.sarqyt.ui.i18n.pickupLabel
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqUi
import com.sarqyt.ui.theme.Sq
import com.sarqyt.ui.theme.SqButton
import com.sarqyt.ui.theme.SqChevron
import com.sarqyt.ui.theme.SqEmptyState
import com.sarqyt.ui.theme.SqLeftBadge
import com.sarqyt.ui.theme.SqMedium
import com.sarqyt.ui.theme.SqVenueAvatar
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import sarqyt.shared.generated.resources.Res
import sarqyt.shared.generated.resources.sq_cat_bag
import sarqyt.shared.generated.resources.sq_cat_bakery
import sarqyt.shared.generated.resources.sq_cat_dessert
import sarqyt.shared.generated.resources.sq_cat_favorites
import sarqyt.shared.generated.resources.sq_cat_hearty
import sarqyt.shared.generated.resources.sq_cat_price
import kotlin.math.roundToInt

/**
 * Пять плиток под поиском. Это не категории сервера (их тринадцать),
 * а быстрые фильтры поверх них — так, как их нарисовал макет.
 */
enum class QuickFilter {
    /** Итог с сервисным сбором не дороже [PRICE_LIMIT]. */
    BUDGET,
    BAKERY,
    /** Сытное — всё, что едят вместо обеда или ужина. */
    HEARTY,
    DESSERTS,
    /** Избранные заведения. */
    FAVOURITES;

    fun matches(listing: Listing, isFavourite: (Listing) -> Boolean): Boolean = when (this) {
        BUDGET -> listing.totalPrice <= PRICE_LIMIT
        BAKERY -> FoodKind.BAKERY in listing.foodKinds()
        HEARTY -> FoodKind.HEARTY in listing.foodKinds()
        DESSERTS -> FoodKind.DESSERT in listing.foodKinds()
        FAVOURITES -> isFavourite(listing)
    }

    companion object {
        const val PRICE_LIMIT = 1_500
    }
}

private val QuickFilter.image: DrawableResource
    get() = when (this) {
        QuickFilter.BUDGET -> Res.drawable.sq_cat_price
        QuickFilter.BAKERY -> Res.drawable.sq_cat_bakery
        QuickFilter.HEARTY -> Res.drawable.sq_cat_hearty
        QuickFilter.DESSERTS -> Res.drawable.sq_cat_dessert
        QuickFilter.FAVOURITES -> Res.drawable.sq_cat_favorites
    }

@Composable
@ReadOnlyComposable
private fun QuickFilter.label(): String = when (this) {
    QuickFilter.BUDGET -> t("до ${QuickFilter.PRICE_LIMIT} ₸", "${QuickFilter.PRICE_LIMIT} ₸ дейін", "under ${QuickFilter.PRICE_LIMIT} ₸")
    QuickFilter.BAKERY -> t("Выпечка", "Тоқаш", "Bakery")
    QuickFilter.HEARTY -> t("Сытное", "Тойымды", "Hearty")
    QuickFilter.DESSERTS -> t("Десерты", "Десерттер", "Desserts")
    QuickFilter.FAVOURITES -> t("Любимые", "Сүйікті", "Favourites")
}

/** Сколько боксов дня на главной: два ряда сетки, остальные — по «Все». */
private const val HOME_BOXES = 4

/** Куда ведёт «Все» у подборки. */
enum class HomeSection { ENDING_SOON, NEARBY }

/** Заведение для подборки «Заведения рядом». */
class HomeVenue(
    val id: String,
    val name: String,
    /** Логотип (фото профиля заведения); пусто — монограмма. */
    val logoUrl: String,
    /** Обложка карточки: фото одного из боксов, без боксов — фото профиля. */
    val coverUrl: String,
    val category: Category,
    val rating: Float,
    val reviewCount: Int,
    val lat: Double,
    val lng: Double,
    /** Бокс этого заведения или его профиль: по нему открывается страница заведения. */
    val anyListing: Listing,
    val boxesLeft: Int,
)

/**
 * Главная: зелёная шапка с адресом, поиск, плитки фильтров и подборки.
 *
 * Шапка не уезжает вместе со списком — в макете белый лист с поиском
 * наезжает на зелёное поле и остаётся на месте, а под ним листается лента.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    listings: List<Listing>,
    venueImages: Map<String, String>,
    venues: List<HomeVenue>,
    news: List<NewsPost>,
    comingSoon: List<ComingSoonVenue>,
    origin: GeoPoint,
    hasLocation: Boolean,
    address: String,
    locating: Boolean,
    isLoading: Boolean,
    quickFilter: QuickFilter?,
    notifyOn: Boolean,
    onAddressClick: () -> Unit,
    onSearchClick: () -> Unit,
    onQuickFilter: (QuickFilter?) -> Unit,
    onListingClick: (Listing) -> Unit,
    onSeeAll: (HomeSection) -> Unit,
    onVenueClick: (Listing) -> Unit,
    onMapClick: () -> Unit,
    onNotify: () -> Unit,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    cartQty: (Listing) -> Int = { 0 },
    onAddToCart: (Listing) -> Unit = {},
    onOpenCart: () -> Unit = {},
) {
    val now = nowEpochSeconds()
    val available = remember(listings, now / 60) { listings.filter { !it.soldOut && !it.isExpiredAt(now) } }
    // Расстояние для карточек сетки: километры считаются раз на список,
    // подпись («1,4 км») — по ним, без пересчёта в каждой карточке.
    val distanceKmById = remember(available, origin, hasLocation) {
        if (hasLocation) available.associate { it.id to distanceKm(origin, it) } else emptyMap()
    }
    val distanceLabels = distanceKmById.mapValues { (_, km) -> distanceLabel(km) }
    val distanceOf: (Listing) -> String? = { distanceLabels[it.id] }
    // «Боксы дня» — все, что сейчас можно забрать: ближние первыми, без
    // геолокации — по размеру скидки. Раньше здесь был один бокс от
    // заведения, и у Luma из четырёх позиций на главной была видна одна.
    val boxesOfDay = remember(available, origin, hasLocation) {
        // Расстояние — один раз на бокс, а не в каждом сравнении сортировки.
        if (hasLocation) available.map { it to distanceKm(origin, it) }.sortedBy { it.second }.map { it.first }
        else available.sortedByDescending { it.discountPercent }
    }

    // Четыре бокса на главную — в случайном порядке, но одном на весь запуск:
    // порядок задаёт число из id и «зерна» сессии, поэтому при фоновом
    // обновлении витрины карточки не прыгают, а новый бокс встаёт на место.
    val shuffleSeed = androidx.compose.runtime.saveable.rememberSaveable { kotlin.random.Random.nextInt() }
    val homeBoxes = remember(boxesOfDay, shuffleSeed) {
        boxesOfDay.sortedBy { (it.id * 1_103_515_245 + shuffleSeed).let { h -> h xor (h ushr 15) } }.take(HOME_BOXES)
    }

    var openedPost by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }


    Box(modifier.fillMaxSize().background(Color.White)) {
        Column(Modifier.fillMaxSize()) {
            HomeHeader(
                address = address,
                locating = locating,
                onAddressClick = onAddressClick,
                onSearchClick = onSearchClick,
            )
            // Обновление как в iOS: список отъезжает вниз, в зазоре под шапкой
            // проявляется «лепестковый» спиннер. Материальный кружок, который
            // падает сверху поверх шапки, выглядел чужим на iPhone.
            val refreshState = rememberPullToRefreshState()
            val refreshDistance = with(LocalDensity.current) { SqRefreshDistance.toPx() }
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                state = refreshState,
                modifier = Modifier.fillMaxSize(),
                indicator = {
                    SqRefreshSpinner(
                        progress = { refreshState.distanceFraction },
                        refreshing = isRefreshing,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = (SqRefreshDistance - SqRefreshSpinnerSize) / 2),
                    )
                },
            ) {
            LazyColumn(
                Modifier.fillMaxSize().graphicsLayer { translationY = refreshState.pullOffset(refreshDistance) },
                contentPadding = PaddingValues(bottom = 88.dp),
            ) {
                item("filters") {
                    QuickFilterRow(selected = quickFilter, onSelect = onQuickFilter)
                }
                when {
                    isLoading && listings.isEmpty() && venues.isEmpty() -> item("skeleton") { HomeSkeleton() }
                    // Плитка выбрана — главная становится подборкой: все
                    // подходящие боксы списком, без новостей и заведений.
                    quickFilter != null -> {
                        if (available.isEmpty()) {
                            item("empty") { HomeEmpty(filtered = true, notifyOn, onQuickFilter, onNotify) }
                        } else {
                            boxGrid(
                                listings = available,
                                keyPrefix = "f",
                                venueImage = { venueImages[it.merchantId] },
                                distance = distanceOf,
                                inCart = cartQty,
                                onClick = onListingClick,
                                onAddToCart = onAddToCart,
                                onOpenCart = onOpenCart,
                            )
                        }
                    }
                    else -> {
                        // Сначала боксы — ради них открывают приложение, — потом
                        // новости Sarqyt, за ними заведения рядом.
                        if (boxesOfDay.isEmpty()) {
                            item("empty") { HomeEmpty(filtered = false, notifyOn, onQuickFilter, onNotify) }
                        } else {
                            item("boxes") {
                                HomeSectionTitle(
                                    t("Боксы дня", "Күн бокстары", "Today's boxes"),
                                    onAll = { onSeeAll(HomeSection.ENDING_SOON) },
                                )
                            }
                            // На главной — четыре бокса вперемешку, остальные по «Все»:
                            // дальше сразу новости и заведения.
                            boxGrid(
                                listings = homeBoxes,
                                keyPrefix = "b",
                                venueImage = { venueImages[it.merchantId] },
                                distance = distanceOf,
                                inCart = cartQty,
                                onClick = onListingClick,
                                onAddToCart = onAddToCart,
                                onOpenCart = onOpenCart,
                            )
                        }
                        if (news.isNotEmpty()) {
                            item("news") {
                                HomeSectionTitle(t("Новости Sarqyt", "Sarqyt жаңалықтары", "Sarqyt news"), onAll = null)
                                // Один пост — на всю ширину, несколько — лентой,
                                // где следующий выглядывает справа.
                                if (news.size == 1) {
                                    val post = news.first()
                                    NewsCard(post, width = null, onClick = { openedPost = post.id }, modifier = Modifier.padding(horizontal = Sq.Gutter))
                                } else {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = Sq.Gutter),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        items(news, key = { it.id }) { post -> NewsCard(post, width = 300.dp, onClick = { openedPost = post.id }) }
                                    }
                                }
                            }
                        }
                        if (venues.isNotEmpty()) {
                            item("venues") {
                                HomeSectionTitle(
                                    t("Заведения рядом", "Жақын мекемелер", "Venues nearby"),
                                    onAll = { onSeeAll(HomeSection.NEARBY) },
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = Sq.Gutter),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    items(venues, key = { it.id }) { venue ->
                                        HomeVenueCard(venue, origin, hasLocation, onClick = { onVenueClick(venue.anyListing) })
                                    }
                                }
                            }
                        }
                    }
                }
                if (comingSoon.isNotEmpty() && quickFilter == null) {
                    item("soon") {
                        HomeSectionTitle(t("Скоро в Sarqyt", "Жақында Sarqyt-та", "Coming soon to Sarqyt"), onAll = null)
                        ComingSoonCarousel(comingSoon)
                    }
                }
            }
            }
        }
        news.firstOrNull { it.id == openedPost }?.let { post ->
            NewsSheet(post, onDismiss = { openedPost = null })
        }
        MapFab(onMapClick, Modifier.align(Alignment.BottomEnd).padding(end = Sq.Gutter, bottom = 12.dp))
    }
}

@Composable
private fun HomeHeader(
    address: String,
    locating: Boolean,
    onAddressClick: () -> Unit,
    onSearchClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(Sq.Green)) {
        Row(
            Modifier.statusBarsPadding().padding(start = Sq.Gutter, end = Sq.Gutter, top = 12.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAddressClick)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(SqUi.Location, null, tint = Color.White, modifier = Modifier.size(24.dp))
                Text(
                    if (locating) t("Определяем адрес…", "Мекенжай анықталуда…", "Finding your address…") else address,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = SqMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                SqChevron(rotation = 180f, tint = Color.White, size = 20.dp)
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .background(Color.White)
                .padding(horizontal = Sq.Gutter, vertical = 16.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(Sq.Shape)
                    .background(Sq.Field)
                    .clickable(onClick = onSearchClick)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(SqUi.Search, null, tint = Sq.Muted, modifier = Modifier.size(24.dp))
                Text(t("Найти еду или ресторан", "Тағам не мейрамхана табу", "Find food or a restaurant"), color = Sq.Muted, fontSize = 16.sp, fontWeight = SqMedium)
            }
        }
    }
}

@Composable
private fun QuickFilterRow(selected: QuickFilter?, onSelect: (QuickFilter?) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = Sq.Gutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 4.dp),
    ) {
        items(QuickFilter.entries) { filter ->
            val active = filter == selected
            Column(
                Modifier
                    .widthIn(min = 64.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelect(if (active) null else filter) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(Sq.Shape)
                        .background(if (active) Sq.Mint else Sq.Field)
                        .border(1.5.dp, if (active) Sq.Green else Color.Transparent, Sq.Shape),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painterResource(filter.image),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(62.dp).offset(y = 3.dp).rotate(if (filter == QuickFilter.BUDGET) -10f else 0f),
                    )
                }
                Text(
                    filter.label(),
                    color = if (active) Sq.GreenText else Sq.Ink,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    fontWeight = SqMedium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun HomeSectionTitle(title: String, onAll: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(start = Sq.Gutter, end = Sq.Gutter, top = 24.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = Sq.Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (onAll != null) {
            Text(
                t("Все", "Барлығы", "All"),
                color = Sq.GreenText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .clip(Sq.Shape)
                    .background(Sq.Mint)
                    .clickable(onClick = onAll)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun ListingCarousel(
    listings: List<Listing>,
    venueImages: Map<String, String>,
    origin: GeoPoint,
    hasLocation: Boolean,
    onClick: (Listing) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = Sq.Gutter),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(listings, key = { it.id }) { listing ->
            ListingCard(
                listing = listing,
                venueImage = venueImages[listing.merchantId],
                distance = if (hasLocation) distanceLabel(distanceKm(origin, listing)) else null,
                width = 285.dp,
                onClick = { onClick(listing) },
            )
        }
    }
}

/**
 * Карточка товара: фото 137 dp с плашкой «Осталось», кружок заведения
 * на стыке фото и текста, ниже — название и цена, заведение и старая
 * цена, окно выдачи и расстояние.
 */
@Composable
fun ListingCard(
    listing: Listing,
    venueImage: String?,
    distance: String?,
    width: Dp?,
    onClick: () -> Unit,
    imageHeight: Dp = 137.dp,
    modifier: Modifier = Modifier,
) {
    val base = if (width != null) modifier.width(width) else modifier.fillMaxWidth()
    Column(base.clip(Sq.Shape).clickable(onClick = onClick)) {
        Box {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(imageHeight)
                    .clip(Sq.Shape)
                    .background(Sq.Field),
            ) {
                AsyncImage(
                    listing.imageUrl,
                    contentDescription = listing.boxTitle(),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.05f)))
                SqLeftBadge(listing.bagsLeft, Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
            SqVenueAvatar(
                listing.name,
                venueImage,
                size = 32.dp,
                ring = 3.dp,
                modifier = Modifier.align(Alignment.BottomStart).offset(x = 12.dp, y = 12.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(listing.boxTitle(), color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${listing.totalPrice.formatTenge()} ₸", color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium, modifier = Modifier.padding(start = 8.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(venueTitle(listing.merchantId, listing.name), color = Sq.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (listing.oldPrice > listing.price) {
                    Text(
                        "${listing.oldPrice.formatTenge()} ₸",
                        color = Sq.Muted,
                        fontSize = 12.sp,
                        textDecoration = TextDecoration.LineThrough,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(listing.windowText(), color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium, maxLines = 1, modifier = Modifier.weight(1f))
                if (distance != null) Text(distance, color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium)
            }
        }
    }
}

/** Пустая главная: ни одного бокса — или ни одного под выбранной плиткой. */
@Composable
private fun HomeEmpty(filtered: Boolean, notifyOn: Boolean, onQuickFilter: (QuickFilter?) -> Unit, onNotify: () -> Unit) {
    SqEmptyState(
        image = Res.drawable.sq_cat_bag,
        title = if (filtered) t("Ничего не нашли", "Ештеңе табылмады", "Nothing found") else t("Заказов не осталось", "Тапсырыстар қалмады", "Nothing left for today"),
        body = if (filtered) {
            t("Снимите фильтр или загляните позже — заведения выставляют боксы каждый день.", "Сүзгіні алып тастаңыз немесе кейінірек кіріңіз — мекемелер күн сайын бокс қояды.", "Clear the filter or check back later — venues post boxes every day.")
        } else if (notifyOn) {
            t("Мы пришлём уведомление, как только появятся новые предложения.", "Жаңа ұсыныстар пайда болғанда хабарлама жібереміз.", "We will notify you as soon as new offers appear.")
        } else {
            t("Включите уведомления, чтобы не пропустить вкусные предложения со скидкой.", "Жеңілдіктегі дәмді ұсыныстарды өткізіп алмау үшін хабарламаларды қосыңыз.", "Turn on notifications so you don't miss tasty discounted offers.")
        },
        imageSize = 140.dp,
        button = when {
            filtered -> t("Показать всё", "Барлығын көрсету", "Show everything")
            !notifyOn -> t("Включить уведомление", "Хабарламаны қосу", "Turn on notifications")
            else -> null
        },
        onButton = if (filtered) ({ onQuickFilter(null) }) else onNotify,
        modifier = Modifier.padding(top = 28.dp, bottom = 12.dp),
    )
}

/**
 * Каркас карточек главной: фото сверху, под ним текст и строка с
 * пунктирной линией сверху — как у всех трёх лент.
 */
@Composable
private fun HomeCard(
    width: Dp?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    photo: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
    title: String,
    subtitle: String,
    meta: @Composable () -> Unit,
    textTop: Dp = 26.dp,
    subtitleLines: Int = 1,
    titleLines: Int = 1,
) {
    val base = if (width != null) modifier.width(width) else modifier.fillMaxWidth()
    Column(
        base
            .shadow(6.dp, Sq.CardShape, ambientColor = Color(0x14000000), spotColor = Color(0x14000000))
            .clip(Sq.CardShape)
            .background(Color.White)
            .border(1.dp, Sq.Divider, Sq.CardShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Box(Modifier.fillMaxWidth().height(150.dp)) { photo() }
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = textTop, bottom = 12.dp)) {
            Text(title, color = Sq.Ink, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle, color = Sq.Muted, fontSize = 14.sp, lineHeight = 19.sp,
                maxLines = subtitleLines, minLines = subtitleLines, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            DashedDivider(Modifier.padding(top = 10.dp, bottom = 10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { meta() }
        }
    }
}

/** Один на всё приложение: не создаётся заново на каждой перерисовке. */
private val DashEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f))

@Composable
private fun DashedDivider(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier.fillMaxWidth().height(1.5.dp)) {
        drawLine(
            color = Sq.Divider,
            start = androidx.compose.ui.geometry.Offset(0f, size.height / 2),
            end = androidx.compose.ui.geometry.Offset(size.width, size.height / 2),
            strokeWidth = size.height,
            pathEffect = DashEffect,
        )
    }
}

/** Значок и текст в строке под пунктиром. */
@Composable
private fun MetaItem(icon: androidx.compose.ui.graphics.vector.ImageVector?, text: String, tint: Color = Sq.Muted, iconTint: Color = Sq.Muted) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (icon != null) Icon(icon, null, tint = iconTint, modifier = Modifier.size(15.dp))
        Text(text, color = tint, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MetaDot() = Text("·", color = Sq.Muted, fontSize = 14.sp)

/** Логотип на нижней кромке фото. */
@Composable
private fun CardLogo(name: String, imageUrl: String?, modifier: Modifier = Modifier) {
    SqVenueAvatar(name, imageUrl, size = 46.dp, ring = 3.dp, modifier = modifier)
}

/**
 * Пост ленты «Новости Sarqyt». Без картинки — кот с галочкой на мятном
 * фоне: первая новость, об обновлении, так и выглядит.
 */
/**
 * Пост ленты — низкой горизонтальной карточкой: картинка слева, текст
 * справа. Высокая карточка с фото сверху занимала полэкрана, а один пост
 * в ленте оставлял справа пустоту.
 */
@Composable
private fun NewsCard(post: NewsPost, width: Dp?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val base = if (width != null) modifier.width(width) else modifier.fillMaxWidth()
    Row(
        base
            .height(112.dp)
            .shadow(6.dp, Sq.CardShape, ambientColor = Color(0x14000000), spotColor = Color(0x14000000))
            .clip(Sq.CardShape)
            .background(Color.White)
            .border(1.dp, Sq.Divider, Sq.CardShape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NewsPicture(post, Modifier.size(92.dp).clip(Sq.Shape).border(1.dp, Sq.Divider, Sq.Shape), catHeight = 84.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(post.title, color = Sq.Ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (post.body.isNotBlank()) {
                Text(
                    post.body, color = Sq.Muted, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
            Text(
                "Sarqyt" + if (post.publishedAt > 0) " · " + newsDate(post.publishedAt) else "",
                color = Sq.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Картинка поста; без неё — кот с галочкой на белом. */
@Composable
private fun NewsPicture(post: NewsPost, modifier: Modifier, catHeight: Dp) {
    if (post.imageUrl.isNotBlank()) {
        AsyncImage(post.imageUrl, post.title, contentScale = ContentScale.Crop, modifier = modifier.background(Sq.Field))
    } else {
        Box(modifier.background(Color.White), contentAlignment = Alignment.Center) {
            Image(painterResource(Res.drawable.sq_cat_check), null, contentScale = ContentScale.Fit, modifier = Modifier.height(catHeight))
        }
    }
}

/**
 * Пост целиком: на карточке ленты текст обрезан двумя строками.
 * Высота — по содержимому, а не доля экрана: шторка с долей экрана
 * на iOS дёргается (см. [com.sarqyt.ui.theme.sqSheetHeight]).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun NewsSheet(post: NewsPost, onDismiss: () -> Unit) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = Sq.SheetShape,
        containerColor = Color.White,
        scrimColor = Sq.Scrim,
        // Без верхнего отступа: он зависит от положения шторки и раскачивает её.
        contentWindowInsets = com.sarqyt.ui.theme.SqSheetInsets,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = sqSheetHeight(0.85f))
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(horizontal = Sq.Gutter)
                .padding(bottom = 24.dp),
        ) {
            NewsPicture(post, Modifier.fillMaxWidth().height(200.dp).clip(Sq.CardShape), catHeight = 180.dp)
            Spacer(Modifier.height(16.dp))
            Text(post.title, color = Sq.Ink, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Sarqyt" + if (post.publishedAt > 0) " · " + newsDate(post.publishedAt) else "",
                color = Sq.Muted, fontSize = 14.sp,
            )
            if (post.body.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                Text(post.body, color = Sq.Ink, fontSize = 16.sp, lineHeight = 24.sp)
            }
        }
    }
}

/** «сегодня», «вчера» или «27 нояб.» */
@Composable
private fun newsDate(epochSeconds: Long): String {
    val today = nowEpochSeconds() / 86_400
    val day = epochSeconds / 86_400
    return when (today - day) {
        0L -> t("сегодня", "бүгін", "today")
        1L -> t("вчера", "кеше", "yesterday")
        else -> relativeDay(epochSeconds)
    }
}

/**
 * Заведение — как у Wolt и Glovo: крупная скруглённая обложка без рамки
 * и тени, под ней название и строка «оценка · расстояние · категория».
 *
 * Обложка — логотип на размытом фоне его же цвета. На ней плашка: сколько
 * боксов осталось, а если сегодня пусто — обложка приглушена и плашка
 * «Сегодня боксов нет».
 */
@Composable
internal fun HomeVenueCard(
    venue: HomeVenue,
    origin: GeoPoint,
    hasLocation: Boolean,
    onClick: () -> Unit,
    width: Dp? = 272.dp,
    modifier: Modifier = Modifier,
) {
    val base = if (width != null) modifier.width(width) else modifier.fillMaxWidth()
    val hasBoxes = venue.boxesLeft > 0
    Column(base.clip(Sq.CardShape).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(Sq.CardShape)) {
            LogoCover(venue.logoUrl, venue.name)
            if (!hasBoxes) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.45f)))
            Text(
                if (hasBoxes) t("Есть боксы: ${venue.boxesLeft}", "Бокс бар: ${venue.boxesLeft}", "Boxes left: ${venue.boxesLeft}")
                else t("Сегодня боксов нет", "Бүгін бокс жоқ", "No boxes today"),
                color = if (hasBoxes) Color.White else Sq.Ink,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (hasBoxes) Sq.Green else Color.White)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            venueTitle(venue.id, venue.name), color = Sq.Ink, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            VenueRatingMeta(venue.rating, venue.reviewCount)
            if (hasLocation) {
                val km = remember(venue.id, origin) { distanceKm(origin, venue.anyListing.copy(lat = venue.lat, lng = venue.lng)) }
                MetaDot()
                MetaItem(null, distanceLabel(km))
            }
            MetaDot()
            MetaItem(null, venue.category.title())
        }
        Spacer(Modifier.height(4.dp))
    }
}

/**
 * Оценка с числом отзывов. Без отзывов честнее написать «Новое», чем
 * показать оценку по умолчанию, которую никто не ставил.
 */
@Composable
private fun VenueRatingMeta(rating: Float, reviewCount: Int) {
    if (reviewCount > 0) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(SqUi.Star, null, tint = Sq.Star, modifier = Modifier.size(15.dp))
            Text(formatRating(rating), color = Sq.Ink, fontSize = 14.sp)
            Text("($reviewCount)", color = Sq.Muted, fontSize = 14.sp)
        }
    } else {
        MetaItem(SqUi.Star, t("Новое", "Жаңа", "New"), iconTint = Sq.Star)
    }
}

/** Плавающая кнопка «На карте». */
@Composable
private fun MapFab(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .shadow(8.dp, Sq.Shape, ambientColor = Color(0x2E3F3F3F), spotColor = Color(0x2E3F3F3F))
            .clip(Sq.Shape)
            .background(Sq.Green)
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(SqUi.Map, null, tint = Color.White, modifier = Modifier.size(20.dp))
        Text(t("На карте", "Картада", "On the map"), color = Color.White, fontSize = 14.sp, fontWeight = SqMedium)
    }
}

@Composable
private fun HomeSkeleton() {
    Column(Modifier.padding(horizontal = Sq.Gutter, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(2) {
            Box(Modifier.width(160.dp).height(18.dp).clip(RoundedCornerShape(6.dp)).background(Sq.Field))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.width(285.dp).height(137.dp).clip(Sq.Shape).background(Sq.Field))
                Box(Modifier.width(60.dp).height(137.dp).clip(Sq.Shape).background(Sq.Field))
            }
            Box(Modifier.width(200.dp).height(14.dp).clip(RoundedCornerShape(6.dp)).background(Sq.Field))
        }
    }
}

/** «2 км», «1,4 км», «350 м». */
@Composable
@ReadOnlyComposable
internal fun distanceLabel(km: Double): String = when {
    (km * 1000 / 50).roundToInt() * 50 < 1000 -> "${((km * 1000) / 50).roundToInt() * 50} ${t("м", "м", "m")}"
    km < 9.95 -> "${(km * 10).roundToInt() / 10}${t(",", ",", ".")}${(km * 10).roundToInt() % 10} ${t("км", "км", "km")}"
    else -> "${km.roundToInt()} ${t("км", "км", "km")}"
}.replace(Regex("""[,.]0 """), " ")

private val ClockRegex = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""")

/**
 * Окно выдачи для карточки: «18:00–20:00» на сегодня и «Завтра,
 * 18:00–20:00» на другой день — иначе завтрашний бокс читался бы
 * как сегодняшний.
 */
@Composable
@ReadOnlyComposable
internal fun Listing.windowText(): String {
    val label = pickupLabel()
    val times = ClockRegex.findAll(label).map { it.value }.toList()
    if (times.isEmpty()) return label
    // Вечер и утро с перерывом на ночь: «18:00–20:00 и утром 08:00–10:00».
    // Склеенное «18:00–10:00» читалось бы как работа всю ночь.
    val window = if (pauseFrom > 0 && times.size >= 4) "${times[0]}–${times[1]} ${t("и утром", "және таңертең", "and morning")} ${times[2]}–${times[3]}"
        else if (times.size >= 2) "${times.first()}–${times.last()}" else times.first()
    val day = label.substringBefore(',', "").trim()
    val today = t("Сегодня", "Бүгін", "Today")
    return if (day.isBlank() || day.equals(today, ignoreCase = true)) window else "$day, $window"
}

/** Конец окна выдачи «20:00» или `null`, если в строке нет времени. */
internal fun Listing.windowEnd(): String? = ClockRegex.findAll(pickupTime).lastOrNull()?.value

/**
 * Позиции витриной в две колонки: по паре карточек в строке списка.
 * Нечётная последняя карточка остаётся слева, справа — пустое место,
 * а не растянутая на всю ширину карточка.
 */
internal fun LazyListScope.boxGrid(
    listings: List<Listing>,
    keyPrefix: String,
    venueImage: (Listing) -> String?,
    distance: (Listing) -> String?,
    inCart: (Listing) -> Int,
    onClick: (Listing) -> Unit,
    onAddToCart: (Listing) -> Unit,
    onOpenCart: () -> Unit,
    rowModifier: Modifier = Modifier,
    rowPadding: PaddingValues = PaddingValues(horizontal = Sq.Gutter, vertical = 8.dp),
) {
    items(listings.chunked(2), key = { row -> keyPrefix + row.joinToString("-") { it.id.toString() } }) { row ->
        // Box — чтобы ограниченная по ширине строка (планшет) стояла по центру.
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { Row(
            rowModifier.fillMaxWidth().padding(rowPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            row.forEach { listing ->
                BoxGridCard(
                    listing = listing,
                    venueImage = venueImage(listing),
                    distance = distance(listing),
                    inCart = inCart(listing),
                    onClick = { onClick(listing) },
                    onAddToCart = { onAddToCart(listing) },
                    onOpenCart = onOpenCart,
                    modifier = Modifier.weight(1f),
                )
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        } }
    }
}

/**
 * Карточка позиции для сетки: квадратное фото со скидкой и логотипом,
 * цена со старой ценой, название в две строки (у соседей в ряду
 * одинаковая высота), заведение, расстояние, время, остаток и кнопка.
 *
 * Без тени: в сетке их десятки, а тень Compose на iOS перерисовывает
 * размытие в каждом кадре прокрутки.
 */
@Composable
internal fun BoxGridCard(
    listing: Listing,
    venueImage: String?,
    distance: String?,
    inCart: Int,
    onClick: () -> Unit,
    onAddToCart: () -> Unit,
    onOpenCart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.clip(Sq.CardShape).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(Sq.CardShape).background(Sq.Field)) {
            AsyncImage(listing.imageUrl, listing.boxTitle(), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (listing.discountPercent > 0) {
                Text(
                    "−${listing.discountPercent}%",
                    color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                        .clip(RoundedCornerShape(50)).background(Sq.Red)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            SqVenueAvatar(
                listing.name, venueImage, size = 30.dp, ring = 2.dp,
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${listing.totalPrice.formatTenge()} ₸", color = Sq.GreenPrice, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            if (listing.oldPrice > listing.price) {
                Text(
                    "${listing.oldPrice.formatTenge()} ₸", color = Sq.Muted, fontSize = 13.sp,
                    textDecoration = TextDecoration.LineThrough, maxLines = 1,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            listing.boxTitle(), color = Sq.Ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = SqMedium,
            minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(venueTitle(listing.merchantId, listing.name), color = Sq.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        if (distance != null) {
            MetaItem(SqUi.Location, distance)
            Spacer(Modifier.height(2.dp))
        }
        MetaItem(SqUi.Clock, listing.windowText())
        Spacer(Modifier.height(8.dp))
        SqLeftBadge(listing.bagsLeft)
        Spacer(Modifier.height(10.dp))
        GridCartButton(listing, inCart, onAddToCart, onOpenCart)
    }
}

/**
 * «В корзину» прямо с витрины: одна штука, без перехода. Уже в корзине —
 * кнопка ведёт туда; разобрали — серая и не нажимается.
 */
@Composable
private fun GridCartButton(listing: Listing, inCart: Int, onAdd: () -> Unit, onOpenCart: () -> Unit) {
    val soldOut = listing.soldOut || listing.bagsLeft <= 0
    val added = inCart > 0
    val (text, bg, fg) = when {
        added -> Triple(t("В корзине", "Себетте", "In cart"), Sq.Mint, Sq.GreenText)
        soldOut -> Triple(t("Разобрали", "Бітті", "Sold out"), Sq.Field, Sq.Muted)
        else -> Triple(t("В корзину", "Себетке", "Add to cart"), Sq.Green, Color.White)
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(Sq.Shape)
            .background(bg)
            .clickable(enabled = added || !soldOut, onClick = if (added) onOpenCart else onAdd),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontSize = 14.sp, fontWeight = SqMedium, maxLines = 1)
    }
}

/**
 * Обложка из логотипа заведения на всю площадь. Отдельной фотографии
 * заведения у нас нет, а логотип узнаётся сразу.
 */
@Composable
internal fun LogoCover(logoUrl: String, name: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(Sq.Field), contentAlignment = Alignment.Center) {
        if (logoUrl.isBlank()) {
            SqVenueAvatar(name, null, size = 72.dp)
            return@Box
        }
        // Логотип на всю обложку. Вписанный целиком, он оставлял по бокам
        // полосы размытого фона — выглядело как недогруженная картинка.
        AsyncImage(logoUrl, name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}
