package com.sarqyt.android.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.android.ui.theme.*
import com.sarqyt.model.Listing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentBottomSheet(
    listing: Listing,
    isLoading: Boolean,
    /** true, пока не настроен мерчант Kaspi (BuildConfig.KASPI_PAY_URL пуст). */
    demoMode: Boolean,
    onPay: () -> Unit,
    onDismiss: () -> Unit,
    sheetState: SheetState
) {
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder
    val inputBg = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC)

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
                .padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Оформление",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 24.sp,
                color = onSurface
            )
            Spacer(Modifier.height(6.dp))
            Row {
                Text("Вы спасаете пакет из ", color = muted, fontSize = 14.sp)
                Text(listing.name, fontWeight = FontWeight.Bold, color = onSurface, fontSize = 14.sp)
            }
            Spacer(Modifier.height(16.dp))

            // В демо-режиме прямо говорим, что списания не будет — иначе это ввод в заблуждение.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (demoMode) Color(0xFFF59E0B).copy(alpha = 0.12f) else inputBg)
                    .border(
                        1.dp,
                        if (demoMode) Color(0xFFF59E0B).copy(alpha = 0.5f) else border,
                        RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    if (demoMode) Icons.Default.Info else Icons.Default.Shield,
                    contentDescription = null,
                    tint = if (demoMode) Color(0xFFD97706) else SarqytGreen,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    if (demoMode) "Демо-режим: деньги не списываются, пакет бронируется в приложении"
                    else "Защищённая оплата · SSL",
                    color = if (demoMode) Color(0xFFD97706) else subtle,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(Modifier.height(16.dp))

            // Price breakdown
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(inputBg)
                    .border(1.dp, border, RoundedCornerShape(20.dp))
                    .padding(16.dp)
            ) {
                PriceRow("Стоимость", "${listing.price.formatTenge()} ₸", onSurface, muted)
                Spacer(Modifier.height(8.dp))
                PriceRow("Эко-сбор", "0 ₸", SarqytGreenDark, muted)
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = border)
                PriceRow(
                    label = if (demoMode) "Итого за пакет" else "Итого к оплате",
                    value = "${listing.price.formatTenge()} ₸",
                    valueColor = SarqytGreenDark,
                    labelColor = onSurface,
                    labelBold = true,
                    valueFontSize = 22
                )
            }

            Spacer(Modifier.height(20.dp))

            Button(
                onClick = onPay,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = if (demoMode) ButtonDefaults.buttonColors(
                    containerColor = SarqytGreen,
                    contentColor = Color.White,
                    disabledContainerColor = SarqytGreen.copy(alpha = 0.6f)
                ) else ButtonDefaults.buttonColors(
                    containerColor = KaspiYellow,
                    contentColor = Color.Black,
                    disabledContainerColor = KaspiYellow.copy(alpha = 0.6f)
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp)
            ) {
                val contentColor = if (demoMode) Color.White else Color.Black
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = contentColor, strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Обработка...", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                } else if (demoMode) {
                    // Без интеграции с Kaspi не показываем его брендинг — кнопка честно бронирует.
                    Text("Забронировать пакет", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                } else {
                    Box(
                        modifier = Modifier.size(24.dp).clip(CircleShape).background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("K", color = KaspiYellow, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text("Оплатить через Kaspi", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }
            }

            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("Отмена", color = subtle, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun PriceRow(
    label: String,
    value: String,
    valueColor: Color,
    labelColor: Color,
    labelBold: Boolean = false,
    valueFontSize: Int = 14
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = labelColor, fontSize = 14.sp, fontWeight = if (labelBold) FontWeight.Bold else FontWeight.Normal)
        Text(value, color = valueColor, fontSize = valueFontSize.sp, fontWeight = FontWeight.Bold)
    }
}

private fun Int.formatTenge(): String =
    this.toString().reversed().chunked(3).joinToString(" ").reversed()
