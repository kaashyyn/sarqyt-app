package com.sarqyt.android.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.vector.ImageVector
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

private val features = listOf(
    Triple(Icons.Default.Inventory2, "Фиксированное число пакетов", "по выгодной цене"),
    Triple(Icons.Default.Storefront, "Ранний доступ к новым заведениям", ""),
    Triple(Icons.Default.AccessTime, "Приоритет за 1 час до открытия", ""),
    Triple(Icons.Default.Eco, "Эко-сертификат и статистика CO₂", "")
)

@Composable
fun SarqytPlusScreen(onSubscribe: () -> Unit, onDismiss: () -> Unit) {
    var selectedPlan by remember { mutableStateOf(plans[1]) }
    val isDark = isSystemInDarkTheme()

    val bgColor = MaterialTheme.colorScheme.background
    val cardColor = MaterialTheme.colorScheme.surface
    val textColor = MaterialTheme.colorScheme.onBackground
    val mutedColor = if (isDark) DarkTextMuted else SlateTextMuted
    val borderColor = MaterialTheme.colorScheme.outline

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp)
    ) {
        // Header gradient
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

        // Features
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            features.forEach { (icon, title, subtitle) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SarqytGreen.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = null, tint = SarqytGreen, modifier = Modifier.size(18.dp))
                    }
                    Column {
                        Text(title, color = textColor, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        if (subtitle.isNotEmpty()) {
                            Text(subtitle, color = mutedColor, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Plan selector header
        Text(
            "Выберите план",
            color = mutedColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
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
                    cardColor = cardColor,
                    textColor = textColor,
                    mutedColor = mutedColor,
                    borderColor = borderColor,
                    onClick = { selectedPlan = plan }
                )
            }
        }

        // Summary
        val pricePerBag = selectedPlan.price / selectedPlan.bags
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp)
        ) {
            HorizontalDivider(color = borderColor, modifier = Modifier.padding(bottom = 16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Итого в месяц", color = mutedColor, fontSize = 14.sp)
                Text(
                    "${selectedPlan.price.formatTenge()} ₸",
                    color = textColor,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Один пакет", color = mutedColor, fontSize = 12.sp)
                Text(
                    "${pricePerBag.formatTenge()} ₸/пак",
                    color = SarqytGreen,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }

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
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SarqytGreen)
            ) {
                Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Подключить Sarqyt Plus",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(44.dp)
            ) {
                Text(
                    "Не сейчас",
                    color = mutedColor,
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
    cardColor: Color,
    textColor: Color,
    mutedColor: Color,
    borderColor: Color,
    onClick: () -> Unit
) {
    val borderCol = if (isSelected) SarqytGreen else borderColor
    val borderWidth = if (isSelected) 2.dp else 1.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardColor)
            .border(borderWidth, borderCol, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        if (plan.isPopular) {
            Text(
                "Хит",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(RoundedCornerShape(20.dp))
                    .background(SarqytGreen)
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Radio indicator
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .border(2.dp, if (isSelected) SarqytGreen else mutedColor, androidx.compose.foundation.shape.CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(SarqytGreen)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(plan.name, color = textColor, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    if (plan.bonusBags > 0) {
                        Text(
                            "+${plan.bonusBags}",
                            color = SarqytGreen,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(SarqytGreen.copy(alpha = 0.12f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(plan.tagline, color = mutedColor, fontSize = 12.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "${plan.oldPrice.formatTenge()} ₸",
                    color = mutedColor,
                    fontSize = 11.sp,
                    textDecoration = TextDecoration.LineThrough
                )
                Text(
                    "${plan.price.formatTenge()} ₸",
                    color = textColor,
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
