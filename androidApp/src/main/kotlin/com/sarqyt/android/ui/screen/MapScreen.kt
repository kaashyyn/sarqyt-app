package com.sarqyt.android.ui.screen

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
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.*
import com.sarqyt.android.ui.theme.*
import com.sarqyt.model.Listing

// Almaty center coordinates
private val ALMATY = LatLng(43.2566, 76.9430)

@Composable
fun MapScreen(
    listings: List<Listing>,
    onListingClick: (Listing) -> Unit
) {
    var selectedListing by remember { mutableStateOf<Listing?>(null) }

    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(ALMATY, 13.5f)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = cameraPositionState,
            uiSettings = MapUiSettings(zoomControlsEnabled = false, myLocationButtonEnabled = false),
            properties = MapProperties()
        ) {
            listings.forEach { listing ->
                Marker(
                    state = MarkerState(position = LatLng(listing.lat, listing.lng)),
                    title = listing.name,
                    snippet = "${listing.price.formatTenge()} ₸",
                    onClick = {
                        selectedListing = listing
                        false
                    }
                )
            }
        }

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
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = SlateCard),
        elevation = CardDefaults.cardElevation(defaultElevation = 12.dp),
        onClick = onOpen
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(listing.name, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = SlateText)
                Text(listing.pickupTime, color = SlateTextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "Ост: ${listing.bagsLeft}",
                    color = Color(0xFFDC2626),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .background(Color(0xFFFEE2E2), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text("${listing.price.formatTenge()} ₸", color = SarqytGreenDark, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
            }
        }
    }
}

private fun Int.formatTenge(): String =
    this.toString().reversed().chunked(3).joinToString(" ").reversed()
