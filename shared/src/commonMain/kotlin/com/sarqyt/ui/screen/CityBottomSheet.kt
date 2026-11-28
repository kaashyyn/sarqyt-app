package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.model.City
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.i18n.title
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.theme.Sq
import com.sarqyt.ui.theme.SqMedium

/**
 * «Где вы?»: сверху определение по геопозиции, ниже — города, где
 * работает Sarqyt. Выбранный город — зелёная рамка и галочка.
 *
 * Произвольных адресов нет: витрина строится от города или от точки
 * телефона, и адрес, набранный руками, ей не на что опереть без геокодера.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CityBottomSheet(
    selectedCity: City,
    onCitySelect: (City) -> Unit,
    onDismiss: () -> Unit,
    sheetState: SheetState,
    onUseLocation: (() -> Unit)? = null,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = Sq.SheetShape,
        containerColor = Color.White,
        scrimColor = Sq.Scrim,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Sq.Gutter)
                .padding(bottom = 32.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t("Где вы?", "Сіз қайдасыз?", "Where are you?"),
                    color = Sq.Ink, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = SqMedium,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(Sq.Field).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(SqIcons.Close, t("Закрыть", "Жабу", "Close"), tint = Sq.Ink, modifier = Modifier.size(18.dp))
                }
            }
            Text(
                t("Покажем боксы и заведения рядом с вами.", "Жаныңыздағы бокстар мен мекемелерді көрсетеміз.", "We'll show boxes and venues near you."),
                color = Sq.Muted, fontSize = 14.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(20.dp))

            if (onUseLocation != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Sq.Mint)
                        .clickable(onClick = onUseLocation)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(Sq.Green),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(SqIcons.MyLocation, null, tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(t("Определить автоматически", "Автоматты түрде анықтау", "Detect automatically"), color = Sq.Ink, fontSize = 16.sp, fontWeight = SqMedium)
                        Text(t("По геопозиции телефона", "Телефонның геолокациясы бойынша", "Using your phone's location"), color = Sq.GreenText, fontSize = 13.sp)
                    }
                    Icon(SqIcons.ChevronRight, null, tint = Sq.GreenText, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.height(24.dp))
            }

            Text(t("Города", "Қалалар", "Cities"), color = Sq.Muted, fontSize = 13.sp, fontWeight = SqMedium)
            Spacer(Modifier.height(8.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                City.ALL.forEach { city ->
                    CityRow(city, active = city.id == selectedCity.id, onClick = { onCitySelect(city) })
                }
            }

            Text(
                t("Скоро — в других городах Казахстана", "Жақында — Қазақстанның басқа қалаларында", "Coming soon to more cities in Kazakhstan"),
                color = Sq.Muted, fontSize = 12.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
            )
        }
    }
}

@Composable
private fun CityRow(city: City, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (active) Sq.Mint else Color.White)
            .border(1.dp, if (active) Sq.Green else Sq.Divider, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(if (active) Sq.Green else Sq.Field),
            contentAlignment = Alignment.Center,
        ) {
            Icon(SqIcons.LocationOn, null, tint = if (active) Color.White else Sq.Ink, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(city.title(), color = Sq.Ink, fontSize = 16.sp, fontWeight = SqMedium)
            Text(city.tagline(), color = Sq.Muted, fontSize = 13.sp)
        }
        if (active) {
            Box(Modifier.size(24.dp).clip(CircleShape).background(Sq.Green), contentAlignment = Alignment.Center) {
                Icon(SqIcons.Check, t("Выбран", "Таңдалды", "Selected"), tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
@ReadOnlyComposable
private fun City.tagline(): String = when (id) {
    "almaty" -> t("Южная столица", "Оңтүстік астана", "Southern capital")
    "astana" -> t("Столица", "Елорда", "The capital")
    "shymkent" -> t("Город на юге", "Оңтүстік қаласы", "Southern city")
    "karaganda" -> t("Центральный Казахстан", "Орталық Қазақстан", "Central Kazakhstan")
    else -> subtitle
}
