package com.sarqyt.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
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

@Composable
actual fun PlatformMap(
    listings: List<Listing>,
    focus: MapFocus,
    selected: Listing?,
    onMarkerClick: (Listing) -> Unit,
    modifier: Modifier
) {
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(focus.lat, focus.lng), zoomForSpan(focus))
    }

    // Набор меток сменился (другой город, другая категория) — камера
    // встаёт по ним. Пока набор тот же, карта остаётся там, куда её
    // отодвинул человек.
    LaunchedEffect(focus) {
        cameraPositionState.animate(
            CameraUpdateFactory.newLatLngZoom(LatLng(focus.lat, focus.lng), zoomForSpan(focus)),
        )
    }

    // Выбранное заведение подводим к центру, не меняя масштаб: человек
    // сам решил, насколько близко смотреть.
    LaunchedEffect(selected?.id) {
        val target = selected ?: return@LaunchedEffect
        cameraPositionState.animate(CameraUpdateFactory.newLatLng(LatLng(target.lat, target.lng)))
    }

    GoogleMap(
        modifier = modifier,
        cameraPositionState = cameraPositionState,
        uiSettings = MapUiSettings(zoomControlsEnabled = false, myLocationButtonEnabled = false),
        properties = MapProperties()
    ) {
        listings.forEach { listing ->
            val active = listing.id == selected?.id
            // Состояние метки держим между перерисовками: новый MarkerState
            // на каждый кадр снимал метку с карты и ставил заново — на
            // десятке булавок это заметно морганием.
            val markerState = remember(listing.id, listing.lat, listing.lng) {
                MarkerState(position = LatLng(listing.lat, listing.lng))
            }
            Marker(
                state = markerState,
                title = listing.name,
                snippet = "${listing.price.formatTenge()} ₸",
                // Выбранная метка выделяется цветом: без этого на десятке
                // одинаковых булавок непонятно, о какой из них карточка внизу.
                icon = BitmapDescriptorFactory.defaultMarker(
                    if (active) BitmapDescriptorFactory.HUE_AZURE else MARKER_GREEN,
                ),
                zIndex = if (active) 1f else 0f,
                onClick = {
                    onMarkerClick(listing)
                    // false — карта сама подводит метку и показывает подпись.
                    false
                }
            )
        }
    }
}

/** Оттенок фирменного зелёного в шкале Google Maps (0…360). */
private const val MARKER_GREEN = 152f
