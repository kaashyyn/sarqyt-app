package com.sarqyt.ui.screen

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.model.ComingSoonVenue
import com.sarqyt.platform.GeoPoint
import com.sarqyt.platform.openMap
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.theme.*
import org.jetbrains.compose.resources.painterResource
import sarqyt.shared.generated.resources.Res
import sarqyt.shared.generated.resources.flask_coffee_logo

/**
 * «Скоро в Sarqyt» — заведения на подключении.
 *
 * Карточки намеренно не ведут в профиль заведения: профиля ещё нет,
 * как нет отзывов и боксов. Нажатие открывает точку на карте — это
 * единственное, что сейчас можно честно предложить: посмотреть, где
 * это, и дождаться первых боксов.
 */
@Composable
internal fun ComingSoonHeader(isDark: Boolean, count: Int) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(SqIcons.Schedule, null, tint = sarqytAccent(), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                t("Скоро в Sarqyt", "Жақында Sarqyt-та", "Coming soon to Sarqyt"),
                color = if (isDark) DarkText else SlateText,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
        Text(
            t(
                // «Заведение», а не «кофейня»: список правится в админке,
                // и туда заводят пекарни и магазины наравне с кофейнями.
                "$count ${ruPlural(count, "заведение", "заведения", "заведений")} уже на подключении — боксы появятся здесь совсем скоро.",
                "$count мекеме қосылу үстінде — бокстар осында жақында пайда болады.",
                "$count ${if (count == 1) "venue is" else "venues are"} joining — their boxes will show up here soon.",
            ),
            color = if (isDark) DarkTextMuted else SlateTextMuted,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Полный список для раздела «Заведения»: по карточке на точку. */
@Composable
internal fun ComingSoonRow(venue: ComingSoonVenue, origin: GeoPoint) {
    val isDark = LocalDarkTheme.current
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val distance = remember(venue.id, origin) { haversine(origin.lat, origin.lng, venue.lat, venue.lng) }

    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (isDark) DarkCard else SlateCard)
            .border(1.dp, if (isDark) DarkBorder else SlateBorder, RoundedCornerShape(20.dp))
            .clickable { openMap(venue.lat, venue.lng, venue.name) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ComingSoonLogo(venue, size = 56)
        Column(Modifier.weight(1f)) {
            Text(
                venue.name,
                color = if (isDark) DarkText else SlateText,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                venue.address,
                color = muted,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                ComingSoonBadge()
                Spacer(Modifier.width(8.dp))
                Icon(SqIcons.LocationOn, null, tint = muted, modifier = Modifier.size(12.dp))
                Text(" $distance ${t("км", "км", "km")}", color = muted, fontSize = 11.sp)
            }
        }
    }
}

/**
 * Компактная карусель для витрины: та же информация, но в ширину,
 * чтобы не отодвигать вниз боксы, которые можно забрать сегодня.
 */
@Composable
internal fun ComingSoonCarousel(venues: List<ComingSoonVenue>) {
    val isDark = LocalDarkTheme.current
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(venues, key = { it.id }) { venue ->
            Column(
                Modifier
                    .width(160.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (isDark) DarkCard else SlateCard)
                    .border(1.dp, if (isDark) DarkBorder else SlateBorder, RoundedCornerShape(18.dp))
                    .clickable { openMap(venue.lat, venue.lng, venue.name) }
                    .padding(12.dp),
            ) {
                ComingSoonLogo(venue, size = 48)
                Spacer(Modifier.height(10.dp))
                Text(
                    venue.name,
                    color = if (isDark) DarkText else SlateText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    venue.address,
                    color = if (isDark) DarkTextMuted else SlateTextMuted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Spacer(Modifier.height(8.dp))
                ComingSoonBadge()
            }
        }
    }
}

/** Логотип заведения, а если его нет — монограмма из первой буквы названия. */
@Composable
private fun ComingSoonLogo(venue: ComingSoonVenue, size: Int) {
    val isDark = LocalDarkTheme.current
    val shape = RoundedCornerShape((size / 4).dp)
    val box = Modifier.size(size.dp).clip(shape)
    when (venue.logo) {
        ComingSoonVenue.FLASK_LOGO -> Image(
            painter = painterResource(Res.drawable.flask_coffee_logo),
            contentDescription = venue.name,
            contentScale = ContentScale.Crop,
            modifier = box,
        )
        else -> Box(
            box.background(if (isDark) DarkSurfaceAlt else SarqytGreenExtraLight),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                venue.name.take(1).uppercase(),
                color = sarqytAccent(),
                fontSize = (size / 2.4f).sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
private fun ComingSoonBadge() {
    val isDark = LocalDarkTheme.current
    Row(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (isDark) SarqytGreenDarker.copy(alpha = 0.45f) else SarqytGreenExtraLight)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(SqIcons.LocalCafe, null, tint = sarqytAccent(), modifier = Modifier.size(11.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            t("Скоро", "Жақында", "Soon"),
            color = sarqytAccent(),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
