package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.platform.GeoPoint
import com.sarqyt.model.Listing
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqUi
import com.sarqyt.ui.theme.Sq
import com.sarqyt.ui.theme.SqEmptyState
import com.sarqyt.ui.theme.SqIconButton
import com.sarqyt.ui.theme.SqMedium
import com.sarqyt.ui.theme.SqTextField
import sarqyt.shared.generated.resources.Res
import sarqyt.shared.generated.resources.sq_cat_think

/** Чипсы под поиском: «Все / Рестораны / Акции». */
enum class SearchMode { ALL, VENUES, DEALS }

/**
 * Поиск: поле с крестиком, фильтры и выдача «Рекомендуем для вас».
 *
 * Сюда же ведёт «Все» с главной — тогда поле пустое, а порядок задан
 * подборкой: ближайшие или те, у кого выдача закрывается раньше.
 *
 * «Рестораны» показывают по одной карточке на заведение, «Акции» —
 * предложения со скидкой от 50%. Сортировка и подробные фильтры
 * открываются шторкой [onOpenFilters].
 */
@Composable
fun SearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    listings: List<Listing>,
    /** Все заведения города, в том числе без боксов сегодня: для «Рестораны». */
    venues: List<HomeVenue>,
    venueImages: Map<String, String>,
    origin: GeoPoint,
    hasLocation: Boolean,
    mode: SearchMode,
    onModeChange: (SearchMode) -> Unit,
    filtersActive: Boolean,
    onOpenFilters: () -> Unit,
    onOpenSort: () -> Unit,
    sortLabel: String,
    autoFocus: Boolean,
    onListingClick: (Listing) -> Unit,
    onVenueClick: (Listing) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    cartQty: (Listing) -> Int = { 0 },
    onAddToCart: (Listing) -> Unit = {},
    onOpenCart: () -> Unit = {},
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(autoFocus) { if (autoFocus) runCatching { focus.requestFocus() } }

    val shown = remember(listings, mode) {
        when (mode) {
            SearchMode.ALL -> listings
            SearchMode.DEALS -> listings.filter { it.discountPercent >= 50 }
            // Одна карточка на заведение: лучшая из того, что ещё продаётся.
            // Заведения идут отдельным списком [venues].
            SearchMode.VENUES -> emptyList()
        }
    }
    val count = if (mode == SearchMode.VENUES) venues.size else shown.size
    val distanceKmById = remember(shown, origin, hasLocation) {
        if (hasLocation) shown.associate { it.id to distanceKm(origin, it) } else emptyMap()
    }
    val distanceLabels = distanceKmById.mapValues { (_, km) -> distanceLabel(km) }
    val nothingToday = query.isBlank() && !filtersActive

    Column(modifier.fillMaxSize().background(Color.White).statusBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = Sq.Gutter, end = 8.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SqTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = t("Найти еду или ресторан", "Тағам не мейрамхана табу", "Find food or a restaurant"),
                leading = SqUi.Search,
                imeAction = ImeAction.Search,
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                height = 48.dp,
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
            SqIconButton(SqUi.Close, t("Закрыть поиск", "Іздеуді жабу", "Close search"), onClose, tint = Sq.Ink)
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = Sq.Gutter, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (filtersActive) Sq.Mint else Color.Transparent)
                        .clickable(onClick = onOpenFilters),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(SqUi.Filter, t("Фильтры", "Сүзгілер", "Filters"), tint = if (filtersActive) Sq.Green else Sq.Ink, modifier = Modifier.size(22.dp))
                }
            }
            items(SearchMode.entries) { m ->
                SearchChip(m.label(), selected = m == mode) { onModeChange(m) }
            }
            item { SearchChip(sortLabel, selected = false, onClick = onOpenSort) }
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Sq.Gutter, end = Sq.Gutter, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                Text(
                    if (query.isBlank()) t("Рекомендуем для вас", "Сізге ұсынамыз", "Recommended for you")
                    else t("Нашли: $count", "Табылды: $count", "Found: $count"),
                    color = Color.Black, fontSize = 16.sp, fontWeight = SqMedium,
                )
            }
            if (count == 0) {
                item {
                    // Без запроса и фильтров пусто не потому, что «не нашли»:
                    // сегодня просто ещё никто не выложил боксы.
                    val emptyBoxes = nothingToday && mode != SearchMode.VENUES
                    SqEmptyState(
                        image = Res.drawable.sq_cat_think,
                        title = if (emptyBoxes) t("Сегодня боксов пока нет", "Бүгін әзірге бокс жоқ", "No boxes yet today")
                        else t("Ничего не нашли", "Ештеңе табылмады", "Nothing found"),
                        body = if (emptyBoxes) t("Загляните в «Рестораны» — там все заведения. Боксы обычно появляются к вечеру.", "«Мейрамханалар» бөлімін қараңыз — онда барлық мекеме бар. Бокстар әдетте кешке қарай шығады.", "Check Restaurants for all venues. Boxes usually appear towards the evening.")
                        else t("Попробуйте другое слово или снимите фильтры.", "Басқа сөзді байқап көріңіз немесе сүзгілерді алып тастаңыз.", "Try another word or clear the filters."),
                        imageSize = 120.dp,
                        // По центру свободного места, а не прилипшим к фильтрам.
                        modifier = Modifier.fillParentMaxHeight(0.75f).wrapContentHeight(Alignment.CenterVertically),
                    )
                }
            }
            if (mode == SearchMode.VENUES) {
                items(venues, key = { "venue-${it.id}" }) { venue ->
                    HomeVenueCard(
                        venue = venue,
                        origin = origin,
                        hasLocation = hasLocation,
                        onClick = {
                            keyboard?.hide()
                            onVenueClick(venue.anyListing)
                        },
                        width = null,
                    )
                }
            }
            // Позиции — той же витриной в две колонки, что на главной.
            boxGrid(
                listings = shown,
                keyPrefix = "${mode.name}-",
                venueImage = { venueImages[it.merchantId] },
                distance = { distanceLabels[it.id] },
                inCart = cartQty,
                onClick = { listing ->
                    keyboard?.hide()
                    onListingClick(listing)
                },
                onAddToCart = onAddToCart,
                onOpenCart = onOpenCart,
                // Боковые отступы уже даёт список, промежуток между рядами — тоже.
                rowPadding = PaddingValues(0.dp),
            )
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
@ReadOnlyComposable
private fun SearchMode.label(): String = when (this) {
    SearchMode.ALL -> t("Все", "Барлығы", "All")
    SearchMode.VENUES -> t("Рестораны", "Мейрамханалар", "Restaurants")
    SearchMode.DEALS -> t("Акции", "Акциялар", "Deals")
}

@Composable
private fun SearchChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Sq.Green else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) Color.White else Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium)
    }
}
