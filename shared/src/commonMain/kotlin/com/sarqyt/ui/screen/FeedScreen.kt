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
    isLoading: Boolean,
    origin: City,
    savedMoney: Int,
    savedCo2: Float,
    onCategorySelect: (Category) -> Unit,
    onListingClick: (Listing) -> Unit,
    onRetry: () -> Unit
) {
    val isDark = LocalDarkTheme.current
    // Список категорий неизменен: собирать его заново на каждой перерисовке
    // ленты незачем.
    val categories = remember { listOf(Category.ALL) + Category.REAL }
    // Своей заливки у ленты нет: под ней лежит общий фон приложения —
    // свечение и орнамент. Сплошной прямоугольник закрывал его целиком,
    // и витрина оставалась плоской, хотя фон под ней рисовался.
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 100.dp)
    ) {
        // В мобильной витрине сначала выбор еды, затем личная статистика:
        // пользователь сразу понимает, что доступно рядом, и только потом
        // видит свой накопленный вклад.
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = t("Что спасаем сегодня?", "Бүгін нені құтқарамыз?", "What are we saving today?"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = if (isDark) DarkText else SlateText,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                Text(
                    text = t(
                        "Сюрприз-боксы из заведений рядом — со скидкой до 70%",
                        "Маңайдағы мекемелердің сюрприз-бокстары — 70%-ға дейін жеңілдікпен",
                        "Surprise boxes from venues nearby — up to 70% off",
                    ),
                    fontSize = 13.sp,
                    color = if (isDark) DarkTextMuted else SlateTextMuted,
                    modifier = Modifier.padding(bottom = 18.dp)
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

        item {
            EcoStatsCard(
                savedMoney = savedMoney,
                savedCo2 = savedCo2,
            )
        }

        // Лента о сервисе — сразу под эко-вкладом, до самих боксов: это
        // первое, что человек читает о Сарқыте, и внизу витрины, за
        // десятком карточек, до неё доходили единицы.
        item(key = "news", contentType = "news") { NewsFeed() }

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
                        text = t(
                            "В этой категории пока ничего нет.",
                            "Бұл санатта әзірге ештеңе жоқ.",
                            "Nothing in this category yet.",
                        ),
                        color = if (isDark) DarkTextMuted else SlateTextMuted
                    )
                }
            }
        } else {
            items(listings, key = { it.id }, contentType = { "listing" }) { listing ->
                ListingCard(
                    listing = listing,
                    origin = origin,
                    onClick = { onListingClick(listing) }
                )
            }
        }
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
private fun ListingCard(listing: Listing, origin: City, onClick: () -> Unit) {
    // Расстояние считается один раз на карточку, а не на каждую перерисовку:
    // в ленте это тригонометрия и форматирование строки на каждый бокс.
    val distance = remember(listing.id, listing.lat, listing.lng, origin.id) {
        haversine(origin.lat, origin.lng, listing.lat, listing.lng)
    }
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val iconBg = if (isDark) DarkSurfaceAlt else SlateBackground
    Card(
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column {
            // Image with gradient overlay
            Box(modifier = Modifier.fillMaxWidth().height(160.dp)) {
                AsyncImage(
                    model = listing.imageUrl,
                    contentDescription = listing.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)),
                                startY = 0.3f * 160.dp.value
                            )
                        )
                )
                // Category badge (top-left)
                Text(
                    text = listing.category.displayName.uppercase(),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White.copy(alpha = 0.2f))
                        .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    letterSpacing = 1.sp
                )
                // Bags left badge (top-right)
                Text(
                    text = t(
                        "Осталось: ${listing.bagsLeft}",
                        "Қалды: ${listing.bagsLeft}",
                        "Left: ${listing.bagsLeft}",
                    ),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFFEF4444))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                // Name + distance (bottom)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp)
                ) {
                    Text(
                        text = listing.headline,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        lineHeight = 24.sp
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(SqIcons.LocationOn, contentDescription = null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(12.dp))
                        Text(
                            // У позиции крупно стоит её название, поэтому
                            // заведение уходит сюда: без него непонятно, куда идти.
                            text = if (listing.kind == ListingKind.ITEM) {
                                "${listing.name} · $distance км"
                            } else {
                                "$distance км от вас"
                            },
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 12.sp
                        )
                    }
                }
            }
            // Bottom info row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(iconBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(SqIcons.AccessTime, contentDescription = null, tint = muted, modifier = Modifier.size(16.dp))
                    }
                    Text(listing.pickupTime, color = muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${listing.oldPrice.formatTenge()} ₸",
                        color = subtle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.LineThrough
                    )
                    Text(
                        text = "${listing.price.formatTenge()} ₸",
                        color = sarqytAccent(),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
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

private fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): String {
    val R = 6371.0
    val dLat = (lat2 - lat1).toRadians()
    val dLon = (lon2 - lon1).toRadians()
    val a = sin(dLat / 2).pow(2) + cos(lat1.toRadians()) * cos(lat2.toRadians()) * sin(dLon / 2).pow(2)
    return (R * 2 * atan2(sqrt(a), sqrt(1 - a))).formatOneDecimal()
}
