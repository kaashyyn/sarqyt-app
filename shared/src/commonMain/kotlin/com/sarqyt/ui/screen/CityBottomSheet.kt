package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val monogramBg = if (isDark) DarkBorder.copy(alpha = 0.6f) else SlateBackground
    val monogramFg = if (isDark) DarkTextMuted else SlateTextMuted

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                    // Монограмма вместо эмодзи: одна типографика на весь список,
                    // читается одинаково на любой платформе и в любой теме.
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isActive) SarqytGreen else monogramBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            city.initials,
                            color = if (isActive) Color.White else monogramFg,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.5.sp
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
                                Icons.Default.Check,
                                contentDescription = t("Выбран", "Таңдалды", "Selected"),
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    } else {
                        Icon(
                            Icons.Default.ChevronRight,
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
