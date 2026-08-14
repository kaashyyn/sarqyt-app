package com.sarqyt.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.interop.UIKitView
import com.sarqyt.model.Listing
import com.sarqyt.ui.screen.formatTenge
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.MapKit.MKAnnotationProtocol
import platform.MapKit.MKAnnotationView
import platform.MapKit.MKCoordinateRegionMakeWithDistance
import platform.MapKit.MKMapView
import platform.MapKit.MKMapViewDelegateProtocol
import platform.MapKit.MKPointAnnotation
import platform.darwin.NSObject

private const val ALMATY_LAT = 43.2566
private const val ALMATY_LNG = 76.9430

/**
 * MapKit вместо Google Maps: на iOS он не требует ключа API и уже установлен
 * на каждом устройстве. Метки и обработка тапа ведут себя так же, как на Android.
 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun PlatformMap(
    listings: List<Listing>,
    onMarkerClick: (Listing) -> Unit,
    modifier: Modifier
) {
    // Колбэк меняется между рекомпозициями, а делегат создаётся один раз —
    // поэтому храним актуальную ссылку, а не копию первого колбэка.
    val currentOnMarkerClick by rememberUpdatedState(onMarkerClick)
    val currentListings by rememberUpdatedState(listings)

    val delegate = remember {
        object : NSObject(), MKMapViewDelegateProtocol {
            override fun mapView(mapView: MKMapView, didSelectAnnotationView: MKAnnotationView) {
                val title = (didSelectAnnotationView.annotation as? MKPointAnnotation)?.title
                currentListings.firstOrNull { it.name == title }?.let(currentOnMarkerClick)
                // Снимаем выделение, иначе повторный тап по той же метке не сработает.
                didSelectAnnotationView.annotation?.let { mapView.deselectAnnotation(it, true) }
            }
        }
    }

    UIKitView(
        factory = {
            MKMapView().apply {
                setDelegate(delegate)
                setRegion(
                    MKCoordinateRegionMakeWithDistance(
                        centerCoordinate = CLLocationCoordinate2DMake(ALMATY_LAT, ALMATY_LNG),
                        latitudinalMeters = 12_000.0,
                        longitudinalMeters = 12_000.0
                    ),
                    animated = false
                )
            }
        },
        modifier = modifier,
        update = { mapView ->
            @Suppress("UNCHECKED_CAST")
            mapView.removeAnnotations(mapView.annotations as List<MKAnnotationProtocol>)
            listings.forEach { listing ->
                mapView.addAnnotation(
                    MKPointAnnotation().apply {
                        setCoordinate(CLLocationCoordinate2DMake(listing.lat, listing.lng))
                        setTitle(listing.name)
                        setSubtitle("${listing.price.formatTenge()} ₸")
                    }
                )
            }
        }
    )
}
