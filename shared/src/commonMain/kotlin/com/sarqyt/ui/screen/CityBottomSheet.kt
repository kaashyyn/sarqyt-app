package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.icons.CityIcons
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.theme.*
import com.sarqyt.model.City

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CityBottomSheet(
    selectedCity: City,
    onCitySelect: (City) -> Unit,
    onDismiss: () -> Unit,
    sheetState: SheetState
) {
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val activeBg = if (isDark) SarqytGreenDarker.copy(alpha = 0.35f) else SarqytGreenExtraLight
    val activeBorder = if (isDark) SarqytGreenDark else SarqytGreenLight
    // Плитка невыбранного города: приглушённая, но не блёклая — силуэт в ней
    // должен читаться, а не угадываться.
    val glyphBg = if (isDark) DarkSurfaceAlt else SlateSurfaceAlt
    val glyphFg = if (isDark) SarqytGreenBright else SarqytGreenDark

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = t("Выберите город", "Қаланы таңдаңыз", "Choose your city"),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 24.sp,
                color = onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = t("Показываем заведения поблизости", "Маңайдағы мекемелерді көрсетеміз", "We show venues near you"),
                color = muted,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(20.dp))

            City.ALL.forEach { city ->
                val isActive = city.id == selectedCity.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isActive) activeBg else Color.Transparent)
                        .then(
                            if (isActive) Modifier.border(1.dp, activeBorder, RoundedCornerShape(16.dp))
                            else Modifier
                        )
                        .clickable { onCitySelect(city) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Силуэт города вместо монограммы: горы, высотки, солнце,
                    // трубы — город виден в самой плитке, а не только в подписи.
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isActive) SarqytGreen else glyphBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            CityIcons.forCity(city.id),
                            contentDescription = null,
                            tint = if (isActive) Color.White else glyphFg,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(city.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = onSurface)
                        Text(city.subtitle, color = subtle, fontSize = 12.sp)
                    }
                    if (isActive) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(SarqytGreen),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                SqIcons.Check,
                                contentDescription = t("Выбран", "Таңдалды", "Selected"),
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    } else {
                        Icon(
                            SqIcons.ChevronRight,
                            contentDescription = null,
                            tint = subtle,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = t(
                    "Скоро в других городах Казахстана",
                    "Жақында Қазақстанның басқа қалаларында",
                    "Coming soon to other cities of Kazakhstan",
                ),
                color = subtle,
                fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}
