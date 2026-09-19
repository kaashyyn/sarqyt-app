package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.sarqyt.model.ComingSoonVenue
import com.sarqyt.model.Listing
import com.sarqyt.model.usualPickupStart
import com.sarqyt.platform.GeoPoint
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.i18n.title
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.theme.*

/** Быстрый порядок списка заведений. */
enum class VenueSort { NEARBY, WITH_BOXES, RATING, FAVOURITES }

/**
 * Раздел «Заведения»: все активные заведения города, в том числе те, у кого
 * боксы сейчас разобрали, — чтобы знать, куда возвращаться вечером.
 *
 * Открывается переключателем «Боксы | Заведения» наверху «Обзора»: в нижнем
 * меню по макету четыре вкладки, и пятая сделала бы его тесным.
 */
@Composable
fun VenuesScreen(
    venues: List<VenueCard>,
    origin: GeoPoint,
    /** Заведения на подключении; блок «Скоро в Sarqyt» под списком. */
    comingSoon: List<ComingSoonVenue> = emptyList(),
    isLoading: Boolean,
    favourites: Set<String>,
    onVenueClick: (Listing) -> Unit,
    onToggleFavourite: (Listing) -> Unit,
    onShowBoxes: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val isDark = LocalDarkTheme.current
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    var sort by remember { mutableStateOf(VenueSort.NEARBY) }
    val shown = remember(venues, sort, origin, favourites) { VenueCard.arrange(venues, sort, origin, favourites) }
    val withBoxes = remember(venues) { venues.count { it.boxCount > 0 } }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = columnsFor(maxWidth)
        LazyColumn(Modifier.fillMaxSize()) {
            item(key = "switch") {
                BoxesVenuesSwitch(venuesSelected = true, onSelect = { venuesSelected -> if (!venuesSelected) onShowBoxes() })
            }
            item(key = "header") {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
                    Text(t("Заведения", "Мекемелер", "Venues"), color = onSurface, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        if (venues.isEmpty()) t("Заведения вашего города", "Қалаңыздың мекемелері", "Venues in your city")
                        else t(
                            "${venues.size} рядом · $withBoxes с боксами",
                            "${venues.size} маңайда · $withBoxes бокспен",
                            "${venues.size} nearby · $withBoxes with boxes",
                        ),
                        color = muted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            item(key = "sort") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(VenueSort.entries, key = { it.name }) { option ->
                        SortChip(
                            label = when (option) {
                                VenueSort.NEARBY -> t("Рядом", "Жақын", "Nearby")
                                VenueSort.WITH_BOXES -> t("Есть боксы", "Бокс бар", "With boxes")
                                VenueSort.RATING -> t("По рейтингу", "Рейтинг", "Top rated")
                                VenueSort.FAVOURITES -> t("Избранное", "Таңдаулы", "Favourites")
                            },
                            selected = sort == option,
                            onClick = { sort = option },
                        )
                    }
                }
            }

            if (shown.isEmpty() && !isLoading) {
                item(key = "empty") { VenuesEmpty(isDark, favouritesOnly = sort == VenueSort.FAVOURITES) }
            }

            items(shown.chunked(columns), key = { row -> row.first().venue.venueKey }) { row ->
                GridRow(row, columns) { card ->
                    VenueCardRow(
                        card = card,
                        origin = origin,
                        isFavourite = card.venue.venueKey in favourites,
                        isDark = isDark,
                        onClick = { onVenueClick(card.venue) },
                        onToggleFavourite = { onToggleFavourite(card.venue) },
                    )
                }
            }

            if (comingSoon.isNotEmpty() && sort != VenueSort.FAVOURITES) {
                item(key = "coming-soon-header") { ComingSoonHeader(isDark, comingSoon.size) }
                items(comingSoon, key = { "coming-soon-${it.id}" }) { venue ->
                    ComingSoonRow(venue, origin)
                }
            }

            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

/**
 * «Боксы | Заведения» наверху «Обзора». Общий для витрины и списка
 * заведений, чтобы переключатель стоял на одном месте в обоих режимах.
 */
@Composable
internal fun BoxesVenuesSwitch(venuesSelected: Boolean, onSelect: (Boolean) -> Unit) {
    val isDark = LocalDarkTheme.current
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isDark) DarkSurfaceAlt else Color(0xFFF1F5F9))
            .padding(4.dp),
    ) {
        listOf(false to t("Боксы", "Бокстар", "Boxes"), true to t("Заведения", "Мекемелер", "Venues")).forEach { (venues, label) ->
            val selected = venues == venuesSelected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) (if (isDark) DarkCard else SlateCard) else Color.Transparent)
                    .clickable { onSelect(venues) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (selected) (if (isDark) DarkText else SlateText) else (if (isDark) DarkTextMuted else SlateTextMuted),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun SortChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val isDark = LocalDarkTheme.current
    val accent = sarqytAccent()
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) (if (isDark) SarqytGreenDarker.copy(alpha = 0.5f) else SarqytGreenExtraLight) else Color.Transparent)
            .border(1.dp, if (selected) accent else (if (isDark) DarkBorder else Color(0xFFE2E8F0)), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(label, color = if (selected) accent else (if (isDark) DarkText else SlateText), fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

data class VenueCard(
    val venue: Listing,
    val boxCount: Int,
    /** Самая низкая цена среди его боксов — за сколько к нему можно зайти. */
    val fromPrice: Int,
    /** Во сколько обычно начинается выдача; `null` — распознать не удалось. */
    val usualTime: String?,
) {
    companion object {
        fun fromProfiles(profiles: List<Listing>, listings: List<Listing>): List<VenueCard> {
            val available = listings.filter { !it.soldOut }.groupBy { it.venueKey }
            val all = listings.groupBy { it.venueKey }
            return profiles.map { profile ->
                val boxes = available[profile.venueKey].orEmpty()
                VenueCard(
                    profile,
                    boxes.sumOf { it.bagsLeft },
                    boxes.minOfOrNull { it.price } ?: 0,
                    // Время выдачи берём и у разобранных боксов: «обычно с 20:00»
                    // полезно ровно тогда, когда сегодня уже ничего не осталось.
                    usualPickupStart(all[profile.venueKey].orEmpty()),
                )
            }
        }

        /**
         * Собрать список заведений из каталога.
         *
         * Порядок каталога сохраняется: сервер уже отсортировал боксы по
         * расстоянию, когда знал геопозицию. Заведение занимает место своего первого бокса.
         */
        fun from(listings: List<Listing>): List<VenueCard> =
            listings.groupBy { it.venueKey }
                .map { (_, boxes) ->
                    val available = boxes.filter { !it.soldOut }
                    VenueCard(
                        venue = boxes.first(),
                        boxCount = available.sumOf { it.bagsLeft },
                        fromPrice = available.minOfOrNull { it.price } ?: 0,
                        usualTime = usualPickupStart(boxes),
                    )
                }

        /**
         * Порядок для быстрых фильтров. «Есть боксы» и «Избранное» не только
         * сортируют, но и отбирают: смешивать с ними остальных — значит
         * заставить листать то, чего человек как раз не хочет видеть.
         */
        fun arrange(cards: List<VenueCard>, sort: VenueSort, origin: GeoPoint, favourites: Set<String>): List<VenueCard> {
            val byDistance = compareBy<VenueCard> { distanceKm(origin, it.venue) }
            return when (sort) {
                VenueSort.NEARBY -> cards.sortedWith(byDistance)
                VenueSort.WITH_BOXES -> cards.filter { it.boxCount > 0 }.sortedWith(byDistance)
                VenueSort.RATING -> cards.sortedWith(
                    compareByDescending<VenueCard> { if (it.venue.reviewCount > 0) it.venue.rating else -1f }
                        .thenByDescending { it.venue.reviewCount }
                        .then(byDistance),
                )
                VenueSort.FAVOURITES -> cards.filter { it.venue.venueKey in favourites }.sortedWith(byDistance)
            }
        }
    }
}

@Composable
private fun VenueCardRow(
    card: VenueCard,
    origin: GeoPoint,
    isFavourite: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
    onToggleFavourite: () -> Unit,
) {
    val venue = card.venue
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val border = if (isDark) DarkBorder else SlateBorder
    val accent = sarqytAccent()
    val distance = remember(venue.venueKey, venue.lat, venue.lng, origin) {
        haversine(origin.lat, origin.lng, venue.lat, venue.lng)
    }

    Column(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (isDark) DarkCard else SlateCard)
            .border(1.dp, border, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AsyncImage(
                model = venue.imageUrl,
                contentDescription = venue.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(if (isDark) DarkSurfaceAlt else SarqytGreenExtraLight),
            )
            Column(Modifier.weight(1f)) {
                Text(venue.name, color = onSurface, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    t("${venue.category.title()} · $distance км", "${venue.category.title()} · $distance км", "${venue.category.title()} · $distance km"),
                    color = muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Оценку показываем только заслуженную: 4.8 без единого
                    // отзыва — значение по умолчанию в базе, а не мнение людей.
                    if (venue.reviewCount > 0) {
                        Row(
                            Modifier.clip(RoundedCornerShape(6.dp)).background(SarqytGreenDark).padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(SqIcons.Star, null, tint = Color.White, modifier = Modifier.size(11.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(venue.rating.formatOneDecimal(), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            t(" ${venue.reviewCount} ${ruPlural(venue.reviewCount, "отзыв", "отзыва", "отзывов")}", " ${venue.reviewCount} пікір", " ${venue.reviewCount} reviews"),
                            color = muted, fontSize = 11.sp, maxLines = 1,
                        )
                    } else {
                        Text(t("Новое", "Жаңа", "New"), color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onToggleFavourite),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isFavourite) SqIcons.Favorite else SqIcons.FavoriteBorder,
                    contentDescription = t("Избранное", "Таңдаулы", "Favourite"),
                    tint = if (isFavourite) Color(0xFFEF4444) else muted,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        // Одна строка ответа на «зачем туда идти»: есть ли боксы и за сколько,
        // а если разобрали — когда обычно появляются новые.
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (card.boxCount > 0) (if (isDark) SarqytGreenDarker.copy(alpha = 0.4f) else SarqytGreenExtraLight) else (if (isDark) DarkSurfaceAlt else Color(0xFFF8FAFC)))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (card.boxCount > 0) SqIcons.ShoppingBasket else SqIcons.AccessTime, null, tint = if (card.boxCount > 0) accent else muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    card.boxCount > 0 -> t(
                        "${card.boxCount} ${ruPlural(card.boxCount, "бокс", "бокса", "боксов")} · от ${card.fromPrice.formatTenge()} ₸",
                        "${card.boxCount} бокс · ${card.fromPrice.formatTenge()} ₸ бастап",
                        "${card.boxCount} ${if (card.boxCount == 1) "box" else "boxes"} · from ${card.fromPrice.formatTenge()} ₸",
                    )
                    card.usualTime != null -> t("Сейчас разобрали · обычно с ${card.usualTime}", "Қазір жоқ · әдетте ${card.usualTime}-ден", "None right now · usually from ${card.usualTime}")
                    else -> t("Сейчас боксов нет", "Қазір бокс жоқ", "No boxes right now")
                },
                color = if (card.boxCount > 0) accent else muted,
                fontSize = 13.sp,
                fontWeight = if (card.boxCount > 0) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun VenuesEmpty(isDark: Boolean, favouritesOnly: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(sarqytAccent().copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (favouritesOnly) SqIcons.FavoriteBorder else SqIcons.Storefront, null, tint = sarqytAccent(), modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            if (favouritesOnly) t("В избранном пока пусто", "Таңдаулыда әзірге бос", "No favourites yet")
            else t("Заведения не найдены", "Мекемелер табылмады", "No venues found"),
            color = if (isDark) DarkText else SlateText,
            fontSize = 17.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            if (favouritesOnly) t(
                "Нажмите на сердечко у заведения — и оно появится здесь.",
                "Мекеменің жүрекшесін басыңыз — ол осында пайда болады.",
                "Tap the heart on a venue and it will show up here.",
            ) else t(
                "Попробуйте изменить поиск или выбрать другой город.",
                "Іздеуді өзгертіңіз немесе басқа қаланы таңдаңыз.",
                "Try changing your search or choosing another city.",
            ),
            color = if (isDark) DarkTextMuted else SlateTextMuted,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
        )
    }
}
