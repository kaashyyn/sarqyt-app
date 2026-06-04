package com.sarqyt.android.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.sarqyt.android.ui.theme.*
import com.sarqyt.model.Order

@Composable
fun OrdersScreen(orders: List<Order>) {
    val isDark = isSystemInDarkTheme()
    val bg = if (isDark) DarkBackground else SlateBackground
    val onBg = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(horizontal = 20.dp)
    ) {
        Text(
            text = "Мои спасения",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 30.sp,
            color = onBg,
            modifier = Modifier.padding(top = 16.dp, bottom = 20.dp)
        )

        if (orders.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.ConfirmationNumber,
                        contentDescription = null,
                        tint = subtle,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("У вас пока нет активных заказов.", color = muted, fontWeight = FontWeight.Medium)
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 100.dp)
            ) {
                items(orders, key = { it.id }) { order ->
                    OrderCard(order, isDark)
                }
            }
        }
    }
}

@Composable
private fun OrderCard(order: Order, isDark: Boolean) {
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder
    val inputBg = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Заказ ${order.id}",
                        color = subtle,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = order.listing.name,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        color = onSurface
                    )
                }
                Box(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))) {
                    AsyncImage(
                        model = order.listing.imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            HorizontalDivider(color = border)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFDC2626).copy(alpha = if (isDark) 0.2f else 0.1f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.AccessTime, contentDescription = null, tint = Color(0xFFDC2626), modifier = Modifier.size(20.dp))
                }
                Column {
                    Text("Заберите сегодня в интервале:", color = subtle, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text(order.listing.pickupTime, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = onSurface)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(inputBg)
                    .border(1.dp, border, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Icon(
                    Icons.Default.QrCode2,
                    contentDescription = "QR код",
                    tint = onSurface,
                    modifier = Modifier.size(56.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("Покажите этот экран на кассе", color = muted, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isDark) SarqytGreenDarker else SarqytGreenExtraLight),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Свайп для получения →",
                            color = if (isDark) SarqytGreen else SarqytGreenDark,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}
