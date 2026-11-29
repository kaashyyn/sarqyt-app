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
import platform.UIKit.UIView
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.Foundation.NSError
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
            /**
             * Пока MapKit не нарисовал тайлы, его слой чёрный. Карта лежит
             * прозрачной на сером фоне и проявляется, когда отрисовалась.
             */
            override fun mapViewDidFinishRenderingMap(mapView: MKMapView, fullyRendered: Boolean) {
                reveal(mapView)
            }

            override fun mapViewDidFailLoadingMap(mapView: MKMapView, withError: NSError) {
                reveal(mapView)
            }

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

    // Что уже применено к карте. `update` вызывается на каждой рекомпозиции
    // (а карточка товара рекомпозируется часто), и раньше каждый раз заново
    // ставил метки и запускал анимацию камеры: карта сама перезумливалась,
    // а на экране карты возвращала камеру, которую человек только что сдвинул.
    val applied = remember { AppliedMap() }

    UIKitView(
        factory = {
            // Серая подложка под цвет Sq.Field: её видно, пока карта не
            // отрисовалась, — вместо чёрного прямоугольника.
            val container = UIView().apply { backgroundColor = PLACEHOLDER_COLOR }
            val map = MKMapView().apply {
                setDelegate(delegate)
                setShowsCompass(false)
                alpha = 0.0
                autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
            }
            container.addSubview(map)
            applied.map = map
            container
        },
        modifier = modifier,
        update = { container ->
            val mapView = applied.map ?: return@UIKitView
            mapView.setFrame(container.bounds)
            val markersKey = listings.map { MarkerKey(it.id, it.lat, it.lng, it.name, it.price) } to selected?.id
            val cameraKey = CameraKey(
                lat = selected?.lat ?: focus.lat,
                lng = selected?.lng ?: focus.lng,
                span = if (selected != null) SELECTED_SPAN else focus.spanMeters,
            )

            if (markersKey != applied.markers) {
                applied.markers = markersKey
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

            // Камера: по выбранной метке, иначе — по всем сразу. Первый раз
            // без анимации: карта должна сразу открыться на нужном месте.
            if (cameraKey != applied.camera) {
                val first = applied.camera == null
                applied.camera = cameraKey
                mapView.setRegion(
                    MKCoordinateRegionMakeWithDistance(
                        centerCoordinate = CLLocationCoordinate2DMake(cameraKey.lat, cameraKey.lng),
                        latitudinalMeters = cameraKey.span,
                        longitudinalMeters = cameraKey.span,
                    ),
                    animated = !first,
                )
            }
        }
    )
}

private class AppliedMap {
    var map: MKMapView? = null
    var markers: Any? = null
    var camera: CameraKey? = null
}

private data class MarkerKey(val id: Int, val lat: Double, val lng: Double, val name: String, val price: Int)

private data class CameraKey(val lat: Double, val lng: Double, val span: Double)

private fun reveal(mapView: MKMapView) {
    if (mapView.alpha >= 1.0) return
    UIView.animateWithDuration(0.2) { mapView.alpha = 1.0 }
}

private const val REUSE_ID = "sarqyt-venue"

/** Насколько близко подводить выбранное заведение, метров. */
private const val SELECTED_SPAN = 1_400.0

private val BRAND_COLOR = UIColor.colorWithRed(0.063, green = 0.725, blue = 0.506, alpha = 1.0)
/** Sq.Field (#F8F8F8). */
private val PLACEHOLDER_COLOR = UIColor.colorWithRed(0.973, green = 0.973, blue = 0.973, alpha = 1.0)
private val SELECTED_COLOR = UIColor.colorWithRed(0.231, green = 0.510, blue = 0.965, alpha = 1.0)
