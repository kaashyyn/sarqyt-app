package com.sarqyt.android.ui.screen

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.sarqyt.android.ui.theme.*
import com.sarqyt.android.viewmodel.ConnectionStatus
import com.sarqyt.android.viewmodel.SarqytUiState
import com.sarqyt.model.Category
import com.sarqyt.model.Listing
import kotlin.math.*
import androidx.compose.foundation.isSystemInDarkTheme

@Composable
fun FeedScreen(
    uiState: SarqytUiState,
    onCategorySelect: (Category) -> Unit,
    onListingClick: (Listing) -> Unit,
    onRetry: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val bg = if (isDark) DarkBackground else SlateBackground
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(bg),
        contentPadding = PaddingValues(bottom = 100.dp)
    ) {
        // Eco stats card
        item {
            EcoStatsCard(
                savedMoney = uiState.totalSavedMoney,
                savedCo2 = uiState.totalSavedCo2
            )
        }

        // Category filters
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = "Что спасаем сегодня?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = if (isDark) DarkText else SlateText,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    items(Category.entries.filter { it != Category.ALL } + listOf(Category.ALL)) { cat ->
                        CategoryChip(
                            category = cat,
                            isSelected = cat == uiState.selectedCategory,
                            onClick = { onCategorySelect(cat) }
                        )
                    }
                }
            }
        }

        // Stack badge
        item {
            StackBadge(status = uiState.connectionStatus)
        }

        // Content
        if (uiState.isLoading) {
            items(3) { SkeletonCard() }
        } else if (uiState.listings.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "В этой категории пока ничего нет.",
                        color = if (isDark) DarkTextMuted else SlateTextMuted
                    )
                }
            }
        } else {
            items(uiState.listings, key = { it.id }) { listing ->
                ListingCard(
                    listing = listing,
                    onClick = { onListingClick(listing) }
                )
            }
        }
    }
}

@Composable
private fun EcoStatsCard(savedMoney: Int, savedCo2: Float) {
    Box(
        modifier = Modifier
            .padding(20.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(SarqytGreen, SarqytGreenDarker),
                    start = Offset(0f, 0f),
                    end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
                )
            )
            .padding(20.dp)
    ) {
        // Background leaf icon (decorative)
        Icon(
            Icons.Default.Eco,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.08f),
            modifier = Modifier
                .size(100.dp)
                .align(Alignment.BottomEnd)
                .offset(x = 20.dp, y = 20.dp)
        )
        Column {
            Text(
                "Твой эко-вклад 🌍",
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 20.sp
            )
            Text(
                "Спасая еду, ты бережёшь планету.",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatPill(
                    label = "Сэкономлено",
                    value = "${savedMoney.formatTenge()} ₸",
                    modifier = Modifier.weight(1f)
                )
                StatPill(
                    label = "CO₂ предотвращено",
                    value = "${String.format("%.1f", savedCo2)} кг",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.2f))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Column {
            Text(label, color = Color.White.copy(alpha = 0.8f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(value, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun CategoryChip(category: Category, isSelected: Boolean, onClick: () -> Unit) {
    val isDark = isSystemInDarkTheme()
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val border = if (isDark) DarkBorder else SlateBorder
    val bg = if (isSelected) onSurface else surface
    val textColor = if (isSelected) if (isDark) DarkBackground else Color.White else muted
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .border(1.dp, if (isSelected) onSurface else border, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val icon = when (category) {
            Category.ALL -> Icons.Default.Explore
            Category.BAKERY -> Icons.Default.BakeryDining
            Category.CAFE -> Icons.Default.Restaurant
            Category.FASTFOOD -> Icons.Default.LunchDining
        }
        Icon(icon, contentDescription = null, tint = if (isSelected) SarqytGreenLight else muted, modifier = Modifier.size(14.dp))
        Text(category.displayName, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StackBadge(status: ConnectionStatus) {
    val isDark = isSystemInDarkTheme()
    val surface = if (isDark) DarkCard else SlateCard
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val border = if (isDark) DarkBorder else SlateBorder
    val dotColor = when (status) {
        ConnectionStatus.ONLINE -> SarqytGreen
        ConnectionStatus.LOADING -> Color(0xFFF59E0B)
        ConnectionStatus.OFFLINE -> Color(0xFFEF4444)
    }
    Row(
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(surface)
            .border(1.dp, border, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (isDark) Color(0xFF1E3A5F) else Color(0xFFEFF6FF)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Cloud, contentDescription = null, tint = Color(0xFF3B82F6), modifier = Modifier.size(16.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text("Архитектура", color = subtle, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text("KMM · GCP Cloud Run · PostgreSQL", color = muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
    }
}

@Composable
private fun ListingCard(listing: Listing, onClick: () -> Unit) {
    val isDark = isSystemInDarkTheme()
    val surface = if (isDark) DarkCard else SlateCard
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val iconBg = if (isDark) DarkBackground else Color(0xFFF8FAFC)
    Card(
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column {
            // Image with gradient overlay
            Box(modifier = Modifier.fillMaxWidth().height(160.dp)) {
                AsyncImage(
                    model = listing.imageUrl,
                    contentDescription = listing.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)),
                                startY = 0.3f * 160.dp.value
                            )
                        )
                )
                // Category badge (top-left)
                Text(
                    text = listing.category.displayName.uppercase(),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White.copy(alpha = 0.2f))
                        .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    letterSpacing = 1.sp
                )
                // Bags left badge (top-right)
                Text(
                    text = "Осталось: ${listing.bagsLeft}",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFFEF4444))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                // Name + distance (bottom)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp)
                ) {
                    Text(
                        text = listing.name,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        lineHeight = 24.sp
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.LocationOn, contentDescription = null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(12.dp))
                        Text(
                            text = "${haversine(43.2566, 76.9430, listing.lat, listing.lng)} км от вас",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 12.sp
                        )
                    }
                }
            }
            // Bottom info row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(iconBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.AccessTime, contentDescription = null, tint = muted, modifier = Modifier.size(16.dp))
                    }
                    Text(listing.pickupTime, color = muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${listing.oldPrice.formatTenge()} ₸",
                        color = subtle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.LineThrough
                    )
                    Text(
                        text = "${listing.price.formatTenge()} ₸",
                        color = SarqytGreenDark,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

@Composable
private fun SkeletonCard() {
    val shimmerColors = listOf(
        MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
        MaterialTheme.colorScheme.outline.copy(alpha = 0.1f),
        MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    )
    val transition = rememberInfiniteTransition(label = "shimmer")
    val xOffset by transition.animateFloat(
        initialValue = -400f, targetValue = 400f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "shimmer"
    )
    val shimmerBrush = Brush.linearGradient(shimmerColors, start = Offset(xOffset, 0f), end = Offset(xOffset + 400f, 0f))

    Card(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = if (isSystemInDarkTheme()) DarkCard else SlateCard)
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().height(160.dp).background(shimmerBrush))
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.width(96.dp).height(16.dp).clip(RoundedCornerShape(8.dp)).background(shimmerBrush))
                Box(modifier = Modifier.width(64.dp).height(24.dp).clip(RoundedCornerShape(8.dp)).background(shimmerBrush))
            }
        }
    }
}

private fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): String {
    val R = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return String.format("%.1f", R * 2 * atan2(sqrt(a), sqrt(1 - a)))
}

private fun Int.formatTenge(): String {
    return this.toString().reversed().chunked(3).joinToString(" ").reversed()
}
