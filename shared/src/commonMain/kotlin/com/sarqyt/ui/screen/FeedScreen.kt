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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.icons.SqIcons
import coil3.compose.AsyncImage
import com.sarqyt.ui.theme.*
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.i18n.title
import com.sarqyt.model.Category
import com.sarqyt.model.City
import com.sarqyt.model.Listing
import com.sarqyt.model.ListingKind
import com.sarqyt.api.NewsItemDto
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
    news: List<NewsItemDto> = emptyList(),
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
    // Список категорий неизменен: собирать его заново на каждой перерисовке
    // ленты незачем.
    val categories = remember { listOf(Category.ALL) + Category.REAL }
    // Своей заливки у ленты нет: под ней лежит общий фон приложения —
    // свечение и орнамент. Сплошной прямоугольник закрывал его целиком,
    // и витрина оставалась плоской, хотя фон под ней рисовался.
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 100.dp)
    ) {
        // Компактный визуальный вход в витрину. Фото берём из первого живого
        // предложения, поэтому главный экран не обещает еду, которой сегодня
        // нет, и не требует отдельного рекламного баннера на сервере.
        item(key = "hero", contentType = "hero") {
            FeedHero(
                listing = listings.firstOrNull(),
                onClick = { listings.firstOrNull()?.let(onListingClick) },
            )
        }

        // После hero — быстрый фильтр, затем личная статистика.
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = t("Выбрать категорию", "Санатты таңдау", "Choose a category"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = if (isDark) DarkText else SlateText,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    items(categories, key = { it.name }) { cat ->
                        CategoryTile(
                            category = cat,
                            isSelected = cat == selectedCategory,
                            onClick = { onCategorySelect(cat) }
                        )
                    }
                }
            }
        }

        // Два быстрых переключателя витрины: откуда считать расстояние
        // и показывать ли только свои заведения. Отдельной строкой, а не
        // в заголовке «Рядом с вами»: там уже живёт ссылка на карту, и
        // третья кнопка в одну строку на телефон не помещается.
        item(key = "feed_chips", contentType = "chips") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FeedChip(
                    icon = SqIcons.MyLocation,
                    label = when {
                        locating -> t("Ищем вас…", "Сізді іздеп жатырмыз…", "Locating…")
                        hasLocation -> t("Рядом со мной", "Маған жақын", "Near me")
                        else -> t("Показать рядом", "Жақынды көрсету", "Show near me")
                    },
                    selected = hasLocation,
                    enabled = !locating,
                    onClick = onUseLocation,
                )
                FeedChip(
                    icon = if (favouritesOnly) SqIcons.Favorite else SqIcons.FavoriteBorder,
                    label = t("Избранное", "Таңдаулы", "Favourites"),
                    selected = favouritesOnly,
                    enabled = true,
                    onClick = onToggleFavouritesOnly,
                )
            }
        }

        item {
            EcoStatsCard(
                savedMoney = savedMoney,
                savedCo2 = savedCo2,
            )
        }

        // Лента о сервисе — сразу под эко-вкладом, до самих боксов: это
        // первое, что человек читает о Сарқыте, и внизу витрины, за
        // десятком карточек, до неё доходили единицы.
        item(key = "news", contentType = "news") { NewsFeed(news) }

        item(key = "nearby_header", contentType = "section_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 22.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    SqIcons.LocationOn,
                    contentDescription = null,
                    tint = if (isDark) DarkText else SlateText,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = t("Рядом с вами", "Сізге жақын", "Near you"),
                    color = if (isDark) DarkText else SlateText,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(start = 6.dp).weight(1f),
                )
                TextButton(onClick = onMapClick) {
                    Text(
                        text = t("На карте →", "Картада →", "Map →"),
                        color = sarqytAccent(),
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // Content
        if (isLoading) {
            items(3) { SkeletonCard() }
        } else if (listings.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (favouritesOnly) {
                            t(
                                "У избранных заведений сейчас нет боксов.",
                                "Таңдаулы мекемелерде әзірге бокс жоқ.",
                                "Your favourite venues have nothing right now.",
                            )
                        } else {
                            t(
                                "В этой категории пока ничего нет.",
                                "Бұл санатта әзірге ештеңе жоқ.",
                                "Nothing in this category yet.",
                            )
                        },
                        color = if (isDark) DarkTextMuted else SlateTextMuted,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        } else {
            items(listings, key = { it.id }, contentType = { "listing" }) { listing ->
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

@Composable
private fun ListingBadge(text: String, color: Color = SarqytGreenBright) {
    Text(
        text = text,
        color = Color(0xFF071A13),
        fontSize = 9.sp,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(color).padding(horizontal = 7.dp, vertical = 4.dp),
        maxLines = 1,
    )
}

/** Переключатель над лентой: иконка и подпись в таблетке. */
@Composable
private fun FeedChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val isDark = LocalDarkTheme.current
    val accent = sarqytAccent()
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.16f) else if (isDark) DarkCard else SlateCard)
            .border(1.dp, if (selected) accent else accent.copy(alpha = 0.22f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) accent else if (isDark) DarkTextMuted else SlateTextMuted,
            modifier = Modifier.size(17.dp),
        )
        Text(
            label,
            color = if (selected) accent else if (isDark) DarkText else SlateText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/**
 * Выдача поиска: только карточки и строка о том, сколько нашлось.
 *
 * Фильтрует и сортирует не экран, а модель ([SarqytUiState.visibleListings]) —
 * то же правило совпадения, что и на сайте.
 */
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
    LazyColumn(
        modifier = modifier.fillMaxSize(),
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

        if (isLoading) {
            items(3) { SkeletonCard() }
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
            items(listings, key = { it.id }, contentType = { "listing" }) { listing ->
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

@Composable
private fun FeedHero(listing: Listing?, onClick: () -> Unit) {
    val isDark = LocalDarkTheme.current
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(252.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .clip(shape)
            .background(if (isDark) DarkCard else SlateCard)
            .border(1.dp, sarqytAccent().copy(alpha = 0.35f), shape)
            .clickable(enabled = listing != null, onClick = onClick),
    ) {
        if (!listing?.imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = listing.imageUrl,
                contentDescription = listing?.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Слева почти непрозрачно для текста, справа фото остаётся живым.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Color(0xF2071A13),
                        0.58f to Color(0xB5071A13),
                        1f to Color(0x26071A13),
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(22.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(SqIcons.Eco, contentDescription = null, tint = SarqytGreenBright, modifier = Modifier.size(24.dp))
            Text(
                t("Спасите\nвкусное сегодня", "Дәмдіні бүгін\nқұтқарыңыз", "Save something\ndelicious today"),
                color = Color(0xFFF8F2E5),
                fontSize = 32.sp,
                lineHeight = 33.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-1.2).sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                HeroChip(SqIcons.Payments, t("До −60%", "−60%-ға дейін", "Up to −60%"), coral = true)
                HeroChip(SqIcons.LocationOn, t("Рядом", "Жақын", "Nearby"))
                HeroChip(SqIcons.Schedule, t("Сегодня", "Бүгін", "Today"))
            }
        }
    }
}

@Composable
private fun HeroChip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, coral: Boolean = false) {
    Row(
        modifier = Modifier
            .height(42.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xD9142A21))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (coral) Color(0xFFFF7257) else Color.White, modifier = Modifier.size(15.dp))
        Text(text, color = if (coral) Color(0xFFFF7257) else Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

@Composable
private fun EcoStatsCard(savedMoney: Int, savedCo2: Float) {
    Box(
        modifier = Modifier
            .padding(20.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(SarqytGreen, SarqytGreenDarker),
                    start = Offset(0f, 0f),
                    end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
                )
            )
            .padding(20.dp)
    ) {
        // Background leaf icon (decorative)
        Icon(
            SqIcons.Eco,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.08f),
            modifier = Modifier
                .size(100.dp)
                .align(Alignment.BottomEnd)
                .offset(x = 20.dp, y = 20.dp)
        )
        Column {
            Text(
                t("Твой эко-вклад", "Сіздің эко-үлесіңіз", "Your eco impact"),
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 20.sp
            )
            Text(
                t(
                    "Спасая еду, ты бережёшь планету.",
                    "Тағамды құтқара отырып, сіз планетаны сақтайсыз.",
                    "Saving food, you are saving the planet.",
                ),
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatPill(
                    label = t("Сэкономлено", "Үнемделді", "Saved"),
                    value = "${savedMoney.formatTenge()} ₸",
                    modifier = Modifier.weight(1f)
                )
                StatPill(
                    label = "CO₂ предотвращено",
                    value = "${savedCo2.formatOneDecimal()} кг",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.2f))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Column {
            Text(label, color = Color.White.copy(alpha = 0.8f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(value, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun CategoryTile(category: Category, isSelected: Boolean, onClick: () -> Unit) {
    val isDark = LocalDarkTheme.current
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val accent = sarqytAccent()
    // Плитка со скруглением вместо круга: в квадрат помещается больше
    // цвета, и ряд читается как набор разделов, а не как набор точек.
    // Цвет у каждой категории свой — по нему её узнают раньше, чем
    // прочитают подпись.
    val (top, bottom) = categoryColors(category, isDark)
    val icon = when (category) {
        Category.ALL -> SqIcons.Explore
        Category.BAKERY -> SqIcons.BakeryDining
        Category.CAFE -> SqIcons.Restaurant
        Category.FASTFOOD -> SqIcons.LunchDining
        Category.SUSHI -> SqIcons.SetMeal
        Category.COFFEE -> SqIcons.LocalCafe
        Category.GROCERY -> SqIcons.ShoppingBasket
        Category.DESSERT -> SqIcons.Cake
        Category.NATIONAL -> SqIcons.DinnerDining
        Category.PIZZA -> SqIcons.LocalPizza
        Category.HEALTHY -> SqIcons.Spa
        Category.DRINKS -> SqIcons.LocalDrink
        Category.VEGAN -> SqIcons.Eco
        Category.MARKET -> SqIcons.Storefront
    }

    Column(
        modifier = Modifier
            .width(78.dp)
            .clickable(onClick = onClick)
            .padding(bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Выбранная категория получает кольцо вокруг плитки, а не другой
        // цвет самой плитки: цвет здесь принадлежит категории, и менять
        // его на зелёный значило бы терять то, по чему её узнают.
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(26.dp))
                .then(
                    if (isSelected) {
                        Modifier.border(2.dp, accent, RoundedCornerShape(26.dp))
                    } else {
                        Modifier
                    }
                )
                .padding(3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(21.dp))
                    .background(Brush.verticalGradient(listOf(top, bottom)))
                    // Тонкий блик сверху: без него плитка выглядит плоской
                    // заливкой, с ним — объёмной, как иконка приложения.
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.18f), Color.Transparent),
                        )
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(21.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = category.title(),
                    tint = Color.White,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Text(
            category.title(),
            color = if (isSelected) accent else muted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/**
 * Цвета плитки категории: верх и низ градиента.
 *
 * Насыщенные, а не пастельные: подписи под плитками и так серые, и
 * единственное, что отличает ряд от полосы одинаковых квадратов, — цвет.
 * «Все» намеренно нейтральные: это не категория еды, а снятый фильтр.
 */
private fun categoryColors(category: Category, isDark: Boolean): Pair<Color, Color> = when (category) {
    Category.ALL -> if (isDark) {
        Color(0xFF3C4A44) to Color(0xFF232F2A)
    } else {
        Color(0xFF94A3B8) to Color(0xFF64748B)
    }
    Category.BAKERY -> Color(0xFFFBBF24) to Color(0xFFD97706)
    Category.CAFE -> Color(0xFF34D399) to Color(0xFF059669)
    Category.FASTFOOD -> Color(0xFFFB7185) to Color(0xFFE11D48)
    Category.SUSHI -> Color(0xFF38BDF8) to Color(0xFF0284C7)
    Category.COFFEE -> Color(0xFFD6A77A) to Color(0xFF92400E)
    Category.GROCERY -> Color(0xFF4ADE80) to Color(0xFF16A34A)
    Category.DESSERT -> Color(0xFFF9A8D4) to Color(0xFFDB2777)
    Category.NATIONAL -> Color(0xFFA78BFA) to Color(0xFF7C3AED)
    Category.PIZZA -> Color(0xFFFB923C) to Color(0xFFEA580C)
    Category.HEALTHY -> Color(0xFF86EFAC) to Color(0xFF22C55E)
    Category.DRINKS -> Color(0xFF67E8F9) to Color(0xFF0891B2)
    Category.VEGAN -> Color(0xFFA3E635) to Color(0xFF65A30D)
    Category.MARKET -> Color(0xFF93C5FD) to Color(0xFF2563EB)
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
    // Расстояние считается один раз на карточку, а не на каждую перерисовку:
    // в ленте это тригонометрия и форматирование строки на каждый бокс.
    val distance = remember(listing.id, listing.lat, listing.lng, origin) {
        haversine(origin.lat, origin.lng, listing.lat, listing.lng)
    }
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val page = if (isDark) DarkBackground else SlateBackground
    val coral = Color(0xFFF56B4F)
    val ticketShape = RoundedCornerShape(26.dp)
    BoxWithConstraints(
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .fillMaxWidth()
            .height(238.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .clip(ticketShape)
                .background(surface)
                .border(1.dp, sarqytAccent().copy(alpha = 0.3f), ticketShape),
        ) {
            Box(modifier = Modifier.fillMaxHeight().weight(0.42f).clickable(onClick = onClick)) {
                AsyncImage(
                    model = listing.imageUrl,
                    contentDescription = listing.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Row(
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (listing.isNewPartner) ListingBadge(t("Новый", "Жаңа", "New"))
                    if (listing.isPopular) ListingBadge(t("Популярно", "Танымал", "Popular"))
                    if (listing.isRunningLow) ListingBadge(t("Мало", "Аз", "Low"), Color(0xFFFF7257))
                }
                // Сердечко на фото, а не под ним: единственное место в
                // карточке, где есть свободный угол, — и оно же там, где
                // его ищут глазами по привычке из других приложений.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0B1F18).copy(alpha = 0.62f))
                        .clickable(onClick = onToggleFavourite),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (isFavourite) SqIcons.Favorite else SqIcons.FavoriteBorder,
                        contentDescription = if (isFavourite) {
                            t("Убрать из избранного", "Таңдаулыдан алу", "Remove from favourites")
                        } else {
                            t("В избранное", "Таңдаулыға", "Add to favourites")
                        },
                        tint = if (isFavourite) Color(0xFFFF7257) else Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = t(
                        "Осталось ${listing.bagsLeft}",
                        "${listing.bagsLeft} қалды",
                        "${listing.bagsLeft} left",
                    ),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF1E5B43).copy(alpha = 0.92f))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(0.58f)
                    .padding(start = 14.dp, top = 14.dp, end = 12.dp, bottom = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = t("БИЛЕТ НА СПАСЕНИЕ", "ҚҰТҚАРУ БИЛЕТІ", "RESCUE TICKET"),
                        color = muted,
                        fontSize = 8.sp,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "№ ${listing.id.toString().padStart(4, '0').takeLast(4)}",
                        color = sarqytAccent(),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp,
                        textAlign = TextAlign.End,
                    )
                }

                Text(
                    text = if (listing.kind == ListingKind.ITEM) listing.name else listing.headline,
                    color = if (isDark) DarkText else SlateText,
                    fontSize = 18.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    text = listing.category.displayName,
                    color = sarqytAccent(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )

                Row(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = "${listing.price.formatTenge()} ₸",
                        color = if (isDark) DarkText else SlateText,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = "${listing.oldPrice.formatTenge()} ₸",
                        color = subtle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.LineThrough,
                        modifier = Modifier.padding(start = 8.dp, bottom = 3.dp),
                    )
                }

                Text(
                    text = "◷ ${listing.pickupTime}   ⊙ $distance км",
                    color = muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 5.dp),
                )

                Spacer(Modifier.weight(1f))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onClick,
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(15.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = coral),
                        contentPadding = PaddingValues(horizontal = 6.dp),
                    ) {
                        Text(
                            t("Забрать сегодня", "Бүгін алып кету", "Pick up today"),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                    // Прямо из ленты: собрать три бокса по дороге домой
                    // не должно стоить трёх открытий карточки.
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(sarqytAccent().copy(alpha = 0.16f))
                            .border(1.dp, sarqytAccent().copy(alpha = 0.5f), RoundedCornerShape(15.dp))
                            .clickable(enabled = !listing.soldOut, onClick = onAddToCart),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            SqIcons.ShoppingCart,
                            contentDescription = t("В корзину", "Себетке", "Add to cart"),
                            tint = sarqytAccent(),
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }

        // Два выреза превращают обычную карточку в узнаваемый билет.
        val seamX = maxWidth * 0.42f - 10.dp
        Box(
            Modifier.offset(x = seamX, y = (-10).dp).size(20.dp).background(page, CircleShape),
        )
        Box(
            Modifier.align(Alignment.BottomStart).offset(x = seamX, y = 10.dp)
                .size(20.dp).background(page, CircleShape),
        )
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

private fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): String {
    val R = 6371.0
    val dLat = (lat2 - lat1).toRadians()
    val dLon = (lon2 - lon1).toRadians()
    val a = sin(dLat / 2).pow(2) + cos(lat1.toRadians()) * cos(lat2.toRadians()) * sin(dLon / 2).pow(2)
    return (R * 2 * atan2(sqrt(a), sqrt(1 - a))).formatOneDecimal()
}
