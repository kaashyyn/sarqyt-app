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
        val filtered = listings.filter { (categories.isEmpty() || matchesCategories(it)) && (radiusKm == null || distanceKm(origin, it) <= radiusKm) }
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

/**
 * Позиция подходит под выбранные категории. «Выпечка» и «Десерты» — как
 * у плиток главной, по названию позиции ([foodKinds]): торт у пекарни —
 * десерт. Остальные категории — по категории заведения.
 */
private fun CatalogFilter.matchesCategories(listing: Listing): Boolean {
    if (listing.category in categories) return true
    val kinds = listing.foodKinds()
    return (Category.BAKERY in categories && FoodKind.BAKERY in kinds) ||
        (Category.DESSERT in categories && FoodKind.DESSERT in kinds)
}

internal fun distanceKm(origin: GeoPoint, listing: Listing): Double {
    val lat = (listing.lat - origin.lat) * PI / 180
    val lng = (listing.lng - origin.lng) * PI / 180
    val a = (sin(lat / 2).pow(2) + cos(origin.lat * PI / 180) * cos(listing.lat * PI / 180) * sin(lng / 2).pow(2)).coerceIn(0.0, 1.0)
    return 6371 * 2 * atan2(sqrt(a), sqrt(1 - a))
}
/**
 * Фильтры каталога — в дизайне редизайна: белая шторка, заголовок с
 * крестиком, разделы тёмным текстом, выбранное зелёным, невыбранное на
 * светло-сером, внизу «Сбросить» и «Показать N боксов». Логика та же.
 */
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
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = Sq.SheetShape,
        containerColor = Color.White,
        scrimColor = Sq.Scrim,
        dragHandle = {
            Box(Modifier.padding(top = 10.dp, bottom = 8.dp).size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFDADDE2)))
        },
        contentWindowInsets = SqSheetInsets,
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = sqSheetHeight(0.85f)).padding(horizontal = Sq.Gutter).padding(bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
                Text(t("Фильтры", "Сүзгілер", "Filters"), fontSize = 20.sp, fontWeight = SqMedium, color = Sq.Ink, modifier = Modifier.weight(1f))
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Sq.Field).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) { Icon(com.sarqyt.ui.icons.SqUi.Close, t("Закрыть", "Жабу", "Close"), tint = Sq.Ink, modifier = Modifier.size(22.dp)) }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                FilterSection(t("Сортировка", "Сұрыптау", "Sort by"))
                FilterOptions {
                    CatalogSort.entries.forEach { sort ->
                        val label = when (sort) {
                            CatalogSort.POPULAR -> t("По популярности", "Танымалдығы", "Popularity")
                            CatalogSort.RATING -> t("По рейтингу", "Рейтингі", "Rating")
                            CatalogSort.PRICE_ASC -> t("Сначала дешевле", "Алдымен арзан", "Cheapest first")
                            CatalogSort.PRICE_DESC -> t("Сначала дороже", "Алдымен қымбат", "Priciest first")
                            CatalogSort.DISTANCE -> t("Ближе ко мне", "Маған жақын", "Nearest")
                        }
                        FilterPill(label, draft.sort == sort) { draft = draft.copy(sort = sort) }
                    }
                }

                FilterSection(t("Категории", "Санаттар", "Categories"))
                // Плитки сеткой; на iPad колонок больше, чтобы плитка не
                // растягивалась в полосу.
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

                FilterSection(t("Радиус поиска", "Іздеу радиусы", "Search radius"))
                FilterOptions {
                    listOf(null, 1, 3, 5, 10).forEach { radius ->
                        FilterPill(
                            if (radius == null) t("Весь город", "Бүкіл қала", "Whole city") else t("До $radius км", "$radius км дейін", "Within $radius km"),
                            draft.radiusKm == radius,
                        ) { draft = draft.copy(radiusKm = radius) }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                SqGrayButton(t("Сбросить", "Тазалау", "Reset"), onClick = { draft = CatalogFilter() }, modifier = Modifier.height(52.dp))
                SqButton(
                    text = when {
                        count > 0 -> t(
                            "Показать $count ${ruPlural(count, "бокс", "бокса", "боксов")}",
                            "$count боксты көрсету",
                            "Show $count ${if (count == 1) "box" else "boxes"}",
                        )
                        canApply -> t("Применить", "Қолдану", "Apply")
                        else -> t("Ничего не найдено", "Ештеңе табылмады", "Nothing found")
                    },
                    onClick = { onApply(draft) },
                    enabled = canApply,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FilterSection(text: String) {
    Text(text, color = Sq.Ink, fontSize = 16.sp, fontWeight = SqMedium, modifier = Modifier.padding(top = 20.dp, bottom = 10.dp))
}

/** Пилюля выбора: выбранная — зелёная с белым текстом, остальные — на светло-сером. */
@Composable
internal fun FilterPill(
    label: String,
    selected: Boolean,
    fontSize: TextUnit = 14.sp,
    verticalPadding: Dp = 9.dp,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Sq.Green else Sq.Field)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = verticalPadding),
    ) {
        Text(label, color = if (selected) Color.White else Sq.Ink, fontSize = fontSize, fontWeight = SqMedium)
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

/** Плитка категории: светло-серая, выбранная — мятная с зелёной рамкой. */
@Composable
private fun CategoryTile(category: Category, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (selected) Sq.Mint else Sq.Field)
            .border(1.5.dp, if (selected) Sq.Green else Color.Transparent, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(Color.White),
            contentAlignment = Alignment.Center,
        ) { Icon(category.icon(), null, tint = if (selected) Sq.Green else Sq.Ink, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.height(6.dp))
        Text(
            category.title(),
            color = if (selected) Sq.GreenText else Sq.Ink,
            fontSize = 12.sp,
            fontWeight = SqMedium,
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
