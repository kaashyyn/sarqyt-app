package com.sarqyt.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.theme.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.sarqyt.model.Category
import com.sarqyt.model.Listing
import com.sarqyt.platform.GeoPoint
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.i18n.title
import kotlin.math.*

internal enum class CatalogSort { POPULAR, RATING, PRICE_ASC, PRICE_DESC, DISTANCE }
internal data class CatalogFilter(
    val sort: CatalogSort = CatalogSort.POPULAR,
    val categories: Set<Category> = emptySet(),
    val radiusKm: Int? = null,
) {
    /** Выбрано хоть что-то, кроме значений по умолчанию. */
    val isActive: Boolean get() = this != CatalogFilter()

    fun apply(listings: List<Listing>, origin: GeoPoint): List<Listing> {
        val filtered = listings.filter { (categories.isEmpty() || it.category in categories) && (radiusKm == null || distanceKm(origin, it) <= radiusKm) }
        val sorted = when (sort) {
            CatalogSort.POPULAR -> filtered.sortedByDescending { it.reviewCount }
            CatalogSort.RATING -> filtered.sortedWith(compareByDescending<Listing> { if (it.reviewCount > 0) it.rating else -1f }.thenByDescending { it.reviewCount })
            CatalogSort.PRICE_ASC -> filtered.sortedBy { it.totalPrice }
            CatalogSort.PRICE_DESC -> filtered.sortedByDescending { it.totalPrice }
            CatalogSort.DISTANCE -> filtered.sortedBy { distanceKm(origin, it) }
        }
        // Разобранные — в конец при любой сортировке: самый дешёвый бокс,
        // который уже нельзя купить, не должен стоять первым.
        return sorted.sortedBy { it.soldOut }
    }
}
/** 1 бокс, 2 бокса, 5 боксов, 11 боксов, 21 бокс. */
internal fun ruPlural(n: Int, one: String, few: String, many: String): String {
    val mod10 = n % 10
    val mod100 = n % 100
    return when {
        mod10 == 1 && mod100 != 11 -> one
        mod10 in 2..4 && mod100 !in 12..14 -> few
        else -> many
    }
}

internal fun distanceKm(origin: GeoPoint, listing: Listing): Double {
    val lat = (listing.lat - origin.lat) * PI / 180
    val lng = (listing.lng - origin.lng) * PI / 180
    val a = (sin(lat / 2).pow(2) + cos(origin.lat * PI / 180) * cos(listing.lat * PI / 180) * sin(lng / 2).pow(2)).coerceIn(0.0, 1.0)
    return 6371 * 2 * atan2(sqrt(a), sqrt(1 - a))
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogFilterSheet(value: CatalogFilter, listings: List<Listing>, origin: GeoPoint, onApply: (CatalogFilter) -> Unit, onDismiss: () -> Unit) {
    var draft by remember(value) { mutableStateOf(value) }
    // Считаем то, что можно купить: разобранные в выдаче остаются, но
    // «Показать 5 боксов», из которых три уже разобраны, — неправда.
    val count = remember(draft, listings, origin) { draft.apply(listings, origin).count { !it.soldOut } }
    // Применить можно и пустой результат, если фильтр меняется: иначе,
    // когда в городе нет ни одного бокса, узкий радиус нельзя было даже снять.
    val canApply = count > 0 || draft != value
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = surface,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Фильтры", "Сүзгілер", "Filters"), fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = onSurface, modifier = Modifier.weight(1f))
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(if (isDark) DarkSurfaceAlt else Color(0xFFF1F5F9)).clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) { Icon(SqIcons.Close, t("Закрыть", "Жабу", "Close"), tint = muted, modifier = Modifier.size(18.dp)) }
                }

                FilterSection(t("Сортировка", "Сұрыптау", "Sort by"), onSurface)
                FilterOptions {
                    CatalogSort.entries.forEach { sort ->
                        val label = when (sort) {
                            CatalogSort.POPULAR -> t("По популярности", "Танымалдығы", "Popularity")
                            CatalogSort.RATING -> t("По рейтингу", "Рейтингі", "Rating")
                            CatalogSort.PRICE_ASC -> t("По цене ↑", "Бағасы ↑", "Price ↑")
                            CatalogSort.PRICE_DESC -> t("По цене ↓", "Бағасы ↓", "Price ↓")
                            CatalogSort.DISTANCE -> t("По расстоянию", "Қашықтығы", "Distance")
                        }
                        FilterPill(label, draft.sort == sort) { draft = draft.copy(sort = sort) }
                    }
                }

                FilterSection(t("Категории", "Санаттар", "Categories"), onSurface)
                // Плитки сеткой, как в макете; на iPad колонок больше, чтобы
                // плитка не растягивалась в полосу.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns = when {
                        maxWidth >= 640.dp -> 5
                        maxWidth >= 480.dp -> 4
                        else -> 3
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Category.REAL.chunked(columns).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { category ->
                                    CategoryTile(
                                        category = category,
                                        selected = category in draft.categories,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        draft = draft.copy(categories = if (category in draft.categories) draft.categories - category else draft.categories + category)
                                    }
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }

                FilterSection(t("Радиус поиска", "Іздеу радиусы", "Search radius"), onSurface)
                FilterOptions {
                    listOf(null, 1, 3, 5, 10).forEach { radius ->
                        FilterPill(
                            if (radius == null) t("Весь город", "Бүкіл қала", "Whole city") else t("$radius км", "$radius км", "$radius km"),
                            draft.radiusKm == radius,
                        ) { draft = draft.copy(radiusKm = radius) }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = { draft = CatalogFilter() },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (isDark) DarkBorder else Color(0xFFE2E8F0)),
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    modifier = Modifier.height(52.dp),
                ) { Text(t("Сбросить", "Тазалау", "Reset"), color = onSurface, fontWeight = FontWeight.Bold) }
                Button(
                    onClick = { onApply(draft) },
                    enabled = canApply,
                    colors = ButtonDefaults.buttonColors(containerColor = SarqytGreenDark, disabledContainerColor = if (isDark) DarkSurfaceAlt else Color(0xFFE2E8F0)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(52.dp),
                ) {
                    Text(
                        when {
                            count > 0 -> t(
                                "Показать $count ${ruPlural(count, "бокс", "бокса", "боксов")}",
                                "$count боксты көрсету",
                                "Show $count ${if (count == 1) "box" else "boxes"}",
                            )
                            canApply -> t("Применить", "Қолдану", "Apply")
                            else -> t("Ничего не найдено", "Ештеңе табылмады", "Nothing found")
                        },
                        color = if (canApply) Color.White else muted,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterSection(text: String, color: Color) {
    Text(text, color = color, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 20.dp, bottom = 10.dp))
}

/** Круглая пилюля выбора: фильтры каталога и сортировка заведений. */
@Composable
internal fun FilterPill(
    label: String,
    selected: Boolean,
    fontSize: TextUnit = 14.sp,
    verticalPadding: Dp = 9.dp,
    onClick: () -> Unit,
) {
    val isDark = LocalDarkTheme.current
    val accent = sarqytAccent()
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) (if (isDark) SarqytGreenDarker.copy(alpha = 0.5f) else SarqytGreenExtraLight) else Color.Transparent)
            .border(1.dp, if (selected) accent else (if (isDark) DarkBorder else Color(0xFFE2E8F0)), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = verticalPadding),
    ) {
        Text(label, color = if (selected) accent else (if (isDark) DarkText else SlateText), fontSize = fontSize, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

internal fun Category.icon(): ImageVector = when (this) {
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
    Category.MARKET, Category.ALL -> SqIcons.Storefront
}

@Composable
private fun CategoryTile(category: Category, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val isDark = LocalDarkTheme.current
    val accent = sarqytAccent()
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) (if (isDark) SarqytGreenDarker.copy(alpha = 0.5f) else SarqytGreenExtraLight) else (if (isDark) DarkSurfaceAlt else Color(0xFFF8FAFC)))
            .border(if (selected) 1.5.dp else 1.dp, if (selected) accent else (if (isDark) DarkBorder else Color(0xFFF1F5F9)), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (isDark) DarkCard else SlateCard),
            contentAlignment = Alignment.Center,
        ) { Icon(category.icon(), null, tint = if (selected) accent else Color(0xFFEA580C), modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.height(6.dp))
        Text(
            category.title(),
            color = if (selected) accent else (if (isDark) DarkText else SlateText),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            lineHeight = 15.sp,
        )
    }
}

/** Wrap chips without FlowRow's version-sensitive Android overflow overload. */
@Composable
private fun FilterOptions(content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content = content, modifier = Modifier.fillMaxWidth()) { measurables, constraints ->
        val gap = 8.dp.roundToPx()
        val children = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val positions = mutableListOf<Pair<Int, Int>>()
        var x = 0
        var y = 0
        var rowHeight = 0
        children.forEach { child ->
            if (x > 0 && x + child.width > constraints.maxWidth) {
                x = 0
                y += rowHeight
                rowHeight = 0
            }
            positions += x to y
            x += child.width + gap
            rowHeight = maxOf(rowHeight, child.height)
        }
        layout(constraints.maxWidth, (y + rowHeight).coerceIn(constraints.minHeight, constraints.maxHeight)) {
            children.forEachIndexed { index, child -> child.placeRelative(positions[index].first, positions[index].second) }
        }
    }
}
