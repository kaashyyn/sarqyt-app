package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.i18n.title
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.theme.*
import com.sarqyt.model.City

/**
 * «Выберите ваше местоположение» из макета: сверху определение по
 * геопозиции, ниже — города, где работает Sarqyt. Произвольных адресов
 * нет: витрина строится от города или от точки телефона, и адрес,
 * набранный руками, ей не на что опереть без геокодера.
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
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder
    val tint = if (isDark) DarkSurfaceAlt else SarqytGreenExtraLight
    val accent = sarqytAccent()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = t("Выберите ваше местоположение", "Орналасқан жеріңізді таңдаңыз", "Choose your location"),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    color = onSurface,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (isDark) DarkSurfaceAlt else Color(0xFFF1F5F9))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(SqIcons.Close, contentDescription = t("Закрыть", "Жабу", "Close"), tint = muted, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(16.dp))

            if (onUseLocation != null) {
                LocationRow(
                    iconBg = tint,
                    icon = { Icon(SqIcons.MyLocation, null, tint = accent, modifier = Modifier.size(20.dp)) },
                    title = t("Определить местоположение", "Орналасқан жерді анықтау", "Detect my location"),
                    titleColor = accent,
                    subtitle = t(
                        "Используется текущее местоположение",
                        "Қазіргі орналасқан жер қолданылады",
                        "Uses your current location",
                    ),
                    subtitleColor = muted,
                    trailing = { Icon(SqIcons.ChevronRight, null, tint = subtle, modifier = Modifier.size(18.dp)) },
                    onClick = onUseLocation,
                )
                HorizontalDivider(color = border, modifier = Modifier.padding(vertical = 4.dp))
            }

            City.ALL.forEach { city ->
                val isActive = city.id == selectedCity.id
                LocationRow(
                    iconBg = if (isActive) tint else (if (isDark) DarkSurfaceAlt else Color(0xFFF1F5F9)),
                    icon = { Icon(SqIcons.LocationOn, null, tint = if (isActive) accent else muted, modifier = Modifier.size(20.dp)) },
                    title = city.title(),
                    titleColor = onSurface,
                    subtitle = if (isActive) t("Выбран сейчас", "Қазір таңдалған", "Selected") else null,
                    subtitleColor = accent,
                    trailing = {
                        if (isActive) Icon(SqIcons.Check, contentDescription = t("Выбран", "Таңдалды", "Selected"), tint = accent, modifier = Modifier.size(20.dp))
                    },
                    onClick = { onCitySelect(city) },
                )
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = t(
                    "Скоро в других городах Казахстана",
                    "Жақында Қазақстанның басқа қалаларында",
                    "Coming soon to other cities of Kazakhstan",
                ),
                color = subtle,
                fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun LocationRow(
    iconBg: Color,
    icon: @Composable () -> Unit,
    title: String,
    titleColor: Color,
    subtitle: String?,
    subtitleColor: Color,
    trailing: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(CircleShape).background(iconBg),
            contentAlignment = Alignment.Center,
        ) { icon() }
        Column(Modifier.weight(1f)) {
            Text(title, color = titleColor, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            if (subtitle != null) Text(subtitle, color = subtitleColor, fontSize = 12.sp)
        }
        trailing()
    }
}
