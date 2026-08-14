package com.sarqyt.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import com.sarqyt.model.Listing
import com.sarqyt.ui.screen.formatTenge

private val ALMATY = LatLng(43.2566, 76.9430)

@Composable
actual fun PlatformMap(
    listings: List<Listing>,
    onMarkerClick: (Listing) -> Unit,
    modifier: Modifier
) {
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(ALMATY, 13.5f)
    }

    GoogleMap(
        modifier = modifier,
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
                    onMarkerClick(listing)
                    false
                }
            )
        }
    }
}
