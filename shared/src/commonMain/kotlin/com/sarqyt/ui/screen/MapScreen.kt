package com.sarqyt.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.platform.MapFocus
import com.sarqyt.platform.PlatformMap
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.theme.*
import com.sarqyt.model.Listing

/**
 * Карта заведений.
 *
 * Три вещи, которых здесь не было и без которых картой не пользуются:
 * камера встаёт по самим меткам (а не над Алматы при любом городе),
 * снизу едет лента карточек, синхронная с метками, и видно, сколько
 * боксов рядом. Карта без ленты заставляет угадывать, где ткнуть.
 */
@Composable
fun MapScreen(
    listings: List<Listing>,
    onListingClick: (Listing) -> Unit
) {
    // Пустые метки на карте — только повод для недоумения: бокс кончился,
    // а точка стоит. Показываем то, что действительно можно забрать.
    val available = remember(listings) { listings.filter { !it.soldOut } }
    var selected by remember(available) { mutableStateOf<Listing?>(null) }

    // Камера пересчитывается только при смене набора меток: иначе она
    // дёргала бы карту обратно каждый раз, когда человек её отодвинул.
    val focus = remember(available) { MapFocus.of(available) }
    val railState = rememberLazyListState()

    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted

    // Метку выбрали на карте — лента должна доехать до неё сама.
    LaunchedEffect(selected) {
        val index = available.indexOfFirst { it.id == selected?.id }
        if (index >= 0) railState.animateScrollToItem(index)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        PlatformMap(
            listings = available,
            focus = focus,
            selected = selected,
            onMarkerClick = { selected = it },
            modifier = Modifier.fillMaxSize()
        )

        if (available.isEmpty()) {
            EmptyHint(
                surface = surface,
                onSurface = onSurface,
                muted = muted,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp)
            )
        }

        // Счётчик — внизу, а не сверху: наверху он попадал под островок
        // и статус-бар. Над лентой заведений, если она есть.
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NearbyCounter(
                count = available.size,
                surface = surface,
                onSurface = onSurface,
            )
            if (available.isNotEmpty()) {
            // Лента внизу: по ней видно все заведения сразу, а не только
            // то, в чью метку удалось попасть пальцем.
            LazyRow(
                state = railState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(available, key = { it.id }) { listing ->
                    VenuePin(
                        listing = listing,
                        active = listing.id == selected?.id,
                        surface = surface,
                        onSurface = onSurface,
                        muted = muted,
                        onSelect = { selected = listing },
                        onOpen = { onListingClick(listing) }
                    )
                }
            }
            }
        }
    }
}

/** Сколько боксов рядом — первое, что хочется знать, открыв карту. */
@Composable
private fun NearbyCounter(
    count: Int,
    surface: Color,
    onSurface: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = surface.copy(alpha = 0.94f),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                SqIcons.LocationOn,
                contentDescription = null,
                tint = SarqytGreen,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                if (count == 0) {
                    t("Рядом пока пусто", "Маңайда әзірге бос", "Nothing nearby yet")
                } else {
                    t(
                        "$count ${venueWord(count)} рядом",
                        "Маңайда $count мекеме",
                        "$count ${if (count == 1) "venue" else "venues"} nearby",
                    )
                },
                color = onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun EmptyHint(
    surface: Color,
    onSurface: Color,
    muted: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = surface.copy(alpha = 0.94f),
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(t("Сегодня боксов нет", "Бүгін бокс жоқ", "No boxes today"), color = onSurface, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                t(
                    "Заведения выставляют их ближе к вечеру — загляните позже или выберите другой город.",
                    "Мекемелер оларды кешке қарай шығарады — кейінірек қараңыз немесе басқа қаланы таңдаңыз.",
                    "Venues put them out closer to the evening — check later or pick another city.",
                ),
                color = muted,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
        }
    }
}

/**
 * Карточка в ленте. Первый тап выбирает — карта едет к метке; второй
 * открывает бокс. Иначе случайный тап уводил бы с карты, не показав,
 * где это место.
 */
@Composable
private fun VenuePin(
    listing: Listing,
    active: Boolean,
    surface: Color,
    onSurface: Color,
    muted: Color,
    onSelect: () -> Unit,
    onOpen: () -> Unit
) {
    Card(
        modifier = Modifier.width(232.dp).clickable { if (active) onOpen() else onSelect() },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (active) 14.dp else 6.dp),
        border = if (active) BorderStroke(2.dp, SarqytGreen) else null
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                venueTitle(listing.merchantId, listing.name),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
                color = onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                listing.address,
                color = muted,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${listing.price.formatTenge()} ₸",
                    color = sarqytAccent(),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp
                )
                Spacer(Modifier.weight(1f))
                Text(
                    listing.pickupTime,
                    color = muted,
                    fontSize = 11.5.sp,
                    maxLines = 1
                )
            }
            if (active) {
                Spacer(Modifier.height(8.dp))
                Text(
                    t("Нажмите ещё раз, чтобы открыть", "Ашу үшін тағы бір рет басыңыз", "Tap again to open"),
                    color = muted,
                    fontSize = 11.sp
                )
            }
        }
    }
}

/**
 * «1 заведение», «3 заведения», «7 заведений».
 *
 * Только для русского: в казахском и английском счётное слово не
 * склоняется, и там строка собирается без этой функции.
 */
private fun venueWord(count: Int): String {
    val tens = count % 100
    if (tens in 11..14) return "заведений"
    return when (count % 10) {
        1 -> "заведение"
        2, 3, 4 -> "заведения"
        else -> "заведений"
    }
}
