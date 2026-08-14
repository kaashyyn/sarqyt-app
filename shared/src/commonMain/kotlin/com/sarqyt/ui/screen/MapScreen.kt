package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.platform.PlatformMap
import com.sarqyt.ui.theme.*
import com.sarqyt.model.Listing

@Composable
fun MapScreen(
    listings: List<Listing>,
    onListingClick: (Listing) -> Unit
) {
    var selectedListing by remember { mutableStateOf<Listing?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        PlatformMap(
            listings = listings,
            onMarkerClick = { selectedListing = it },
            modifier = Modifier.fillMaxSize()
        )

        // Quick view card for selected listing
        selectedListing?.let { listing ->
            QuickViewCard(
                listing = listing,
                onOpen = { onListingClick(listing) },
                onClose = { selectedListing = null },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 104.dp)
            )
        }
    }
}

@Composable
private fun QuickViewCard(
    listing: Listing,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Экран единственный, где цвета были захардкожены светлыми: в тёмной
    // теме поверх тёмной карты всплывала белая карточка со светлым текстом.
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val leftFg = if (isDark) Color(0xFFFCA5A5) else Color(0xFFDC2626)
    val leftBg = if (isDark) Color(0xFF7F1D1D).copy(alpha = 0.35f) else Color(0xFFFEE2E2)
    val priceFg = if (isDark) SarqytGreen else SarqytGreenDark

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 12.dp),
        onClick = onOpen
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(listing.name, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = onSurface)
                Text(listing.pickupTime, color = muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "Ост: ${listing.bagsLeft}",
                    color = leftFg,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .background(leftBg, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text("${listing.price.formatTenge()} ₸", color = priceFg, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
            }
        }
    }
}

