package com.sarqyt.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreLocation.CLAccuracyAuthorization
import platform.CoreLocation.CLGeocoder
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.CLPlacemark
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLLocationAccuracyBest
import platform.Foundation.NSError
import platform.Foundation.timeIntervalSinceNow
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_SEC
import platform.darwin.NSObject
import platform.darwin.dispatch_after
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time
import kotlin.coroutines.resume

/**
 * Геопозиция через CoreLocation — с точностью до подъезда, а не до района.
 *
 * Расстояние «515 м» на карточке и радиус 1 км в фильтрах имеют смысл
 * только при точной точке. Поэтому:
 * - просим лучшую точность, а не «сотню метров»;
 * - первый фикс часто грубый (вышки, Wi‑Fi), поэтому слушаем обновления
 *   и ждём точку не хуже [GOOD_ENOUGH_METERS], но не дольше [TIMEOUT_SECONDS];
 * - если в настройках выключена «Точная геопозиция», просим временную
 *   точную с объяснением из Info.plist (ключ [PURPOSE_KEY]).
 */

private const val GOOD_ENOUGH_METERS = 100.0
private const val TIMEOUT_SECONDS = 4L
/** Точка, которую система уже знает, годится, если ей не больше двух минут. */
private const val CACHED_MAX_AGE_SECONDS = 120.0
private const val PURPOSE_KEY = "NearbyBoxes"

/**
 * Делегат и менеджер живут в глобальной ссылке, пока идёт запрос.
 *
 * CoreLocation держит делегата слабо, а менеджер в локальной переменной
 * собрал бы сборщик мусора раньше, чем система успела бы ответить.
 */
private var pending: LocationRequest? = null

@OptIn(ExperimentalForeignApi::class)
private class LocationRequest(private val onResult: (GeoPoint?) -> Unit) : NSObject(), CLLocationManagerDelegateProtocol {

    private val manager = CLLocationManager()
    private var finished = false
    private var best: CLLocation? = null
    private var updating = false

    fun start() {
        manager.delegate = this
        manager.desiredAccuracy = kCLLocationAccuracyBest
        when (CLLocationManager.authorizationStatus()) {
            kCLAuthorizationStatusNotDetermined -> manager.requestWhenInUseAuthorization()
            kCLAuthorizationStatusAuthorizedWhenInUse,
            kCLAuthorizationStatusAuthorizedAlways,
            -> begin()
            // Отказ или родительский контроль: ждать нечего.
            else -> finish()
        }
    }

    fun cancel() = finish()

    private fun begin() {
        if (updating) return
        updating = true
        // Система обычно уже знает, где телефон: свежая и точная точка из её
        // кэша отдаётся сразу, без ожидания спутников — кнопка не «думает».
        manager.location?.let { cached ->
            val age = -cached.timestamp.timeIntervalSinceNow
            if (age <= CACHED_MAX_AGE_SECONDS && cached.horizontalAccuracy in 0.0..GOOD_ENOUGH_METERS) {
                best = cached
                finish()
                return
            }
        }
        if (manager.accuracyAuthorization == CLAccuracyAuthorization.CLAccuracyAuthorizationReducedAccuracy) {
            // Приблизительная геопозиция — это круг в несколько километров:
            // «ближайший бокс» по ней может оказаться на другом конце района.
            manager.requestTemporaryFullAccuracyAuthorizationWithPurposeKey(PURPOSE_KEY) { _ -> }
        }
        manager.startUpdatingLocation()
        // Не дождались точной точки — берём лучшую из пришедших.
        dispatch_after(
            dispatch_time(DISPATCH_TIME_NOW, TIMEOUT_SECONDS * NSEC_PER_SEC.toLong()),
            dispatch_get_main_queue(),
        ) { finish() }
    }

    private fun finish() {
        if (finished) return
        finished = true
        manager.stopUpdatingLocation()
        manager.delegate = null
        pending = null
        val location = best
        onResult(location?.coordinate?.useContents { GeoPoint(latitude, longitude) })
        if (location != null) reverseGeocode(location)
    }

    override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
        didUpdateLocations.filterIsInstance<CLLocation>()
            // Отрицательная точность у CoreLocation означает «точки нет».
            .filter { it.horizontalAccuracy >= 0 }
            .forEach { candidate ->
                val current = best
                if (current == null || candidate.horizontalAccuracy < current.horizontalAccuracy) best = candidate
            }
        val accuracy = best?.horizontalAccuracy ?: return
        if (accuracy <= GOOD_ENOUGH_METERS) finish()
    }

    override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {
        // kCLErrorLocationUnknown временная: приёмник ещё ищет спутники,
        // обновления продолжатся. Остальные ошибки ждать бессмысленно.
        if (didFailWithError.code != 0L) finish()
    }

    /**
     * Человек ответил на системный диалог. Разрешил — начинаем слушать,
     * отказал — заканчиваем: иначе запрос повис бы навсегда.
     */
    override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
        when (CLLocationManager.authorizationStatus()) {
            kCLAuthorizationStatusNotDetermined -> Unit
            kCLAuthorizationStatusAuthorizedWhenInUse,
            kCLAuthorizationStatusAuthorizedAlways,
            -> begin()
            else -> finish()
        }
    }
}

/** Улица и дом для шапки: «Аль-Фараби, 25а». */
private var geocoder: CLGeocoder? = null

private fun reverseGeocode(location: CLLocation) {
    val coder = CLGeocoder()
    geocoder = coder
    coder.reverseGeocodeLocation(location) { placemarks, _ ->
        val place = placemarks?.firstOrNull() as? CLPlacemark
        val street = listOfNotNull(place?.thoroughfare, place?.subThoroughfare)
            .filter { it.isNotBlank() }
            .joinToString(", ")
        DeviceLocation.updateAddress(street.ifBlank { place?.name })
        geocoder = null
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
    pending?.cancel()
    val request = LocationRequest { point -> if (cont.isActive) cont.resume(point) }
    pending = request
    cont.invokeOnCancellation { request.cancel() }
    request.start()
}
