package com.sarqyt.android.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.android.ui.theme.*

private data class PlusPlan(
    val id: String,
    val name: String,
    val tagline: String,
    val price: Int,
    val oldPrice: Int,
    val discount: Int,
    val bags: Int,
    val bonusBags: Int = 0,
    val isPopular: Boolean = false
)

private val plans = listOf(
    PlusPlan("starter", "Стартер", "Попробуй без риска", 4_990, 7_200, 31, 4),
    PlusPlan("plus", "Plus", "Самый популярный выбор", 12_990, 21_600, 40, 12, bonusBags = 6, isPopular = true),
    PlusPlan("max", "Max", "Максимальная экономия", 22_990, 43_200, 47, 24, bonusBags = 18)
)

@Composable
fun SarqytPlusScreen(onSubscribe: () -> Unit, onDismiss: () -> Unit) {
    var selectedPlan by remember { mutableStateOf(plans[1]) }
    val isDark = isSystemInDarkTheme()

    // Explicit color choices that work in both light and dark
    val bg = if (isDark) DarkBackground else SlateBackground
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp)
    ) {
        // Header gradient — always works, uses white text on green bg
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(SarqytGreen, SarqytGreenDarker),
                        start = Offset(0f, 0f),
                        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
                    )
                )
                .padding(horizontal = 24.dp, vertical = 32.dp)
        ) {
            Icon(
                Icons.Default.Eco,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.07f),
                modifier = Modifier
                    .size(120.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 20.dp, y = (-10).dp)
            )
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Star, contentDescription = null, tint = KaspiYellow, modifier = Modifier.size(20.dp))
                    Text("Sarqyt Plus", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
                }
                Text(
                    "Экономь больше каждый месяц",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        // Features list
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val features = listOf(
                Icons.Default.Inventory2 to "Фиксированное число пакетов по выгодной цене",
                Icons.Default.Storefront to "Ранний доступ к новым заведениям",
                Icons.Default.AccessTime to "Приоритет за 1 час до открытия",
                Icons.Default.Eco to "Эко-сертификат и статистика CO₂"
            )
            features.forEach { (icon, title) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SarqytGreen.copy(alpha = if (isDark) 0.2f else 0.1f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = null, tint = SarqytGreen, modifier = Modifier.size(18.dp))
                    }
                    Text(title, color = onSurface, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                }
            }
        }

        // Section header
        Text(
            "Выберите план",
            color = onSurface,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
        )

        // Plan cards
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            plans.forEach { plan ->
                PlanCard(
                    plan = plan,
                    isSelected = plan.id == selectedPlan.id,
                    isDark = isDark,
                    surface = surface,
                    onSurface = onSurface,
                    muted = muted,
                    border = border,
                    onClick = { selectedPlan = plan }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Summary card — explicit surface background so text is always visible
        val pricePerBag = selectedPlan.price / selectedPlan.bags
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(surface)
                .border(1.dp, border, RoundedCornerShape(16.dp))
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Text(
                "ИТОГО В МЕСЯЦ",
                color = muted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    "${selectedPlan.price.formatTenge()} ₸",
                    color = onSurface,          // explicit — always readable
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 28.sp
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text("Один пакет", color = muted, fontSize = 11.sp)
                    Text(
                        "${pricePerBag.formatTenge()} ₸/пак",
                        color = SarqytGreen,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // CTA buttons
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onSubscribe,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SarqytGreen)
            ) {
                Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Подключить Sarqyt Plus",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    color = Color.White
                )
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(44.dp)
            ) {
                Text(
                    "Не сейчас",
                    color = muted,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp
                )
            }
        }
    }
}

@Composable
private fun PlanCard(
    plan: PlusPlan,
    isSelected: Boolean,
    isDark: Boolean,
    surface: Color,
    onSurface: Color,
    muted: Color,
    border: Color,
    onClick: () -> Unit
) {
    // Selected background: dark tinted green in dark mode, light green in light mode
    val cardBg = when {
        isSelected && isDark  -> Color(0xFF0D2818)   // dark green tint — text stays visible
        isSelected && !isDark -> SarqytGreenExtraLight
        else                  -> surface
    }
    val borderCol = if (isSelected) SarqytGreen else border
    val borderWidth = if (isSelected) 2.dp else 1.dp
    // Text must contrast with cardBg — use explicit colors, not inherited
    val nameColor = if (isSelected && !isDark) SarqytGreenDarker else onSurface
    val tagColor  = if (isSelected && !isDark) SarqytGreenDark.copy(alpha = 0.75f) else muted
    val priceColor = if (isSelected && !isDark) SarqytGreenDarker else onSurface

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .border(borderWidth, borderCol, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        if (plan.isPopular) {
            Text(
                "ХИТ",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.5.sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(RoundedCornerShape(20.dp))
                    .background(SarqytGreen)
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Radio
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .border(2.dp, if (isSelected) SarqytGreen else muted, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(SarqytGreen)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(plan.name, color = nameColor, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    if (plan.bonusBags > 0) {
                        Text(
                            "+${plan.bonusBags}",
                            color = SarqytGreen,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(SarqytGreen.copy(alpha = if (isDark) 0.25f else 0.12f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(plan.tagline, color = tagColor, fontSize = 12.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "${plan.oldPrice.formatTenge()} ₸",
                    color = muted,
                    fontSize = 11.sp,
                    textDecoration = TextDecoration.LineThrough
                )
                Text(
                    "${plan.price.formatTenge()} ₸",
                    color = priceColor,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp
                )
                Text(
                    "−${plan.discount}% · ${plan.bags} пак.",
                    color = SarqytGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private fun Int.formatTenge(): String =
    this.toString().reversed().chunked(3).joinToString(" ").reversed()
