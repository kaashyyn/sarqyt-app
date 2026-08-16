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
import platform.MapKit.MKMarkerAnnotationView
import platform.MapKit.MKPointAnnotation
import platform.UIKit.UIColor
import platform.darwin.NSObject

/**
 * MapKit вместо Google Maps: на iOS он не требует ключа API и уже установлен
 * на каждом устройстве. Метки и обработка тапа ведут себя так же, как на Android.
 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun PlatformMap(
    listings: List<Listing>,
    focus: MapFocus,
    selected: Listing?,
    onMarkerClick: (Listing) -> Unit,
    modifier: Modifier
) {
    // Колбэк меняется между рекомпозициями, а делегат создаётся один раз —
    // поэтому храним актуальную ссылку, а не копию первого колбэка.
    val currentOnMarkerClick by rememberUpdatedState(onMarkerClick)
    val currentListings by rememberUpdatedState(listings)
    val currentSelected by rememberUpdatedState(selected)

    val delegate = remember {
        object : NSObject(), MKMapViewDelegateProtocol {
            override fun mapView(mapView: MKMapView, didSelectAnnotationView: MKAnnotationView) {
                val title = (didSelectAnnotationView.annotation as? MKPointAnnotation)?.title
                currentListings.firstOrNull { it.name == title }?.let(currentOnMarkerClick)
                // Снимаем выделение, иначе повторный тап по той же метке не сработает.
                didSelectAnnotationView.annotation?.let { mapView.deselectAnnotation(it, true) }
            }

            /**
             * Своя булавка вместо стандартной красной: зелёная — фирменная,
             * выбранная — синяя, чтобы на десятке одинаковых меток было
             * видно, о какой из них карточка внизу.
             */
            override fun mapView(mapView: MKMapView, viewForAnnotation: MKAnnotationProtocol): MKAnnotationView? {
                val point = viewForAnnotation as? MKPointAnnotation ?: return null
                val active = point.title != null && point.title == currentSelected?.name
                val view = MKMarkerAnnotationView(annotation = point, reuseIdentifier = REUSE_ID)
                view.markerTintColor = if (active) SELECTED_COLOR else BRAND_COLOR
                view.displayPriority = 1000f
                view.canShowCallout = true
                return view
            }
        }
    }

    UIKitView(
        factory = {
            MKMapView().apply {
                setDelegate(delegate)
                setShowsCompass(false)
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

            // Камера: по выбранной метке, иначе — по всем сразу.
            val center = selected?.let { CLLocationCoordinate2DMake(it.lat, it.lng) }
                ?: CLLocationCoordinate2DMake(focus.lat, focus.lng)
            val span = if (selected != null) SELECTED_SPAN else focus.spanMeters
            mapView.setRegion(
                MKCoordinateRegionMakeWithDistance(
                    centerCoordinate = center,
                    latitudinalMeters = span,
                    longitudinalMeters = span,
                ),
                animated = true
            )
        }
    )
}

private const val REUSE_ID = "sarqyt-venue"

/** Насколько близко подводить выбранное заведение, метров. */
private const val SELECTED_SPAN = 1_400.0

private val BRAND_COLOR = UIColor.colorWithRed(0.063, green = 0.725, blue = 0.506, alpha = 1.0)
private val SELECTED_COLOR = UIColor.colorWithRed(0.231, green = 0.510, blue = 0.965, alpha = 1.0)
