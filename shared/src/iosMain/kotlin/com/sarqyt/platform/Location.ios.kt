package com.sarqyt.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLLocationAccuracyHundredMeters
import platform.Foundation.NSError
import platform.darwin.NSObject
import kotlin.coroutines.resume

/**
 * Геопозиция через CoreLocation.
 *
 * Однократный `requestLocation()`, а не подписка на поток координат:
 * витрине нужна точка в момент открытия, а не маршрут человека по городу.
 */

/**
 * Делегат и менеджер живут в глобальной ссылке, пока идёт запрос.
 *
 * CoreLocation держит делегата слабо, а менеджер в локальной переменной
 * собрал бы сборщик мусора раньше, чем система успела бы ответить, — и
 * ответа не пришло бы вовсе.
 */
private var pending: LocationRequest? = null

@OptIn(ExperimentalForeignApi::class)
private class LocationRequest(private val onResult: (GeoPoint?) -> Unit) : NSObject(), CLLocationManagerDelegateProtocol {

    private val manager = CLLocationManager()
    private var finished = false

    fun start() {
        manager.delegate = this
        manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
        when (CLLocationManager.authorizationStatus()) {
            kCLAuthorizationStatusNotDetermined -> manager.requestWhenInUseAuthorization()
            kCLAuthorizationStatusAuthorizedWhenInUse,
            kCLAuthorizationStatusAuthorizedAlways,
            -> manager.requestLocation()
            // Отказ или родительский контроль: ждать нечего.
            else -> finish(null)
        }
    }

    fun cancel() = finish(null)

    private fun finish(point: GeoPoint?) {
        if (finished) return
        finished = true
        manager.delegate = null
        pending = null
        onResult(point)
    }

    override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
        val location = didUpdateLocations.lastOrNull() as? CLLocation
        finish(location?.coordinate?.useContents { GeoPoint(latitude, longitude) })
    }

    override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {
        finish(null)
    }

    /**
     * Человек ответил на системный диалог. Разрешил — спрашиваем точку,
     * отказал — заканчиваем: иначе запрос повис бы навсегда.
     */
    override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
        when (CLLocationManager.authorizationStatus()) {
            kCLAuthorizationStatusNotDetermined -> Unit
            kCLAuthorizationStatusAuthorizedWhenInUse,
            kCLAuthorizationStatusAuthorizedAlways,
            -> manager.requestLocation()
            else -> finish(null)
        }
    }
}

actual fun locationPermissionGranted(): Boolean =
    when (CLLocationManager.authorizationStatus()) {
        kCLAuthorizationStatusAuthorizedWhenInUse, kCLAuthorizationStatusAuthorizedAlways -> true
        else -> false
    }

actual suspend fun currentLocation(): GeoPoint? = suspendCancellableCoroutine { cont ->
    if (!CLLocationManager.locationServicesEnabled()) {
        cont.resume(null)
        return@suspendCancellableCoroutine
    }
    val request = LocationRequest { point -> if (cont.isActive) cont.resume(point) }
    pending = request
    cont.invokeOnCancellation { request.cancel() }
    request.start()
}
