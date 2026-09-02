package com.sarqyt.platform

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Геопозиция через системный `LocationManager`.
 *
 * Без Play Services намеренно: приложение живёт и на устройствах без
 * сервисов Google, а для «какие боксы ближе» хватает точности сети —
 * это километры пешком, а не разметка полосы движения.
 */

private const val PERMISSION_FINE = Manifest.permission.ACCESS_FINE_LOCATION
private const val PERMISSION_COARSE = Manifest.permission.ACCESS_COARSE_LOCATION

private var permissionLauncher: (() -> Unit)? = null
private var permissionResult: ((Boolean) -> Unit)? = null

/**
 * Вызывается из `MainActivity` до первой композиции: launcher разрешений
 * регистрируется только пока Activity ещё не в состоянии STARTED.
 */
fun initLocationPermission(activity: ComponentActivity) {
    val launcher = activity.registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        permissionResult?.invoke(granted.values.any { it })
        permissionResult = null
    }
    permissionLauncher = { launcher.launch(arrayOf(PERMISSION_FINE, PERMISSION_COARSE)) }
}

actual fun locationPermissionGranted(): Boolean {
    val context = sarqytAppContext()
    return ContextCompat.checkSelfPermission(context, PERMISSION_FINE) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, PERMISSION_COARSE) == PackageManager.PERMISSION_GRANTED
}

actual suspend fun currentLocation(): GeoPoint? {
    if (!locationPermissionGranted() && !requestPermission()) return null
    return readLocation()
}

private suspend fun requestPermission(): Boolean = suspendCancellableCoroutine { cont ->
    val launcher = permissionLauncher
    if (launcher == null) {
        cont.resume(false)
        return@suspendCancellableCoroutine
    }
    permissionResult = { granted -> if (cont.isActive) cont.resume(granted) }
    cont.invokeOnCancellation { permissionResult = null }
    launcher()
}

/**
 * Свежая точка, а при её отсутствии — последняя известная.
 *
 * `getCurrentLocation` включает приёмник и ждёт ответа, поэтому первым
 * идёт кэш: в городе он почти всегда есть и свежий, а лишний раз будить
 * GPS ради сортировки витрины не стоит.
 */
private suspend fun readLocation(): GeoPoint? {
    val manager = sarqytAppContext()
        .getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = listOf(
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER,
        LocationManager.PASSIVE_PROVIDER,
    ).filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
    if (providers.isEmpty()) return null

    val known = providers.firstNotNullOfOrNull { provider ->
        runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
    }
    if (known != null) return GeoPoint(known.latitude, known.longitude)

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val provider = providers.first()
    return suspendCancellableCoroutine { cont ->
        val signal = CancellationSignal()
        cont.invokeOnCancellation { signal.cancel() }
        runCatching {
            manager.getCurrentLocation(provider, signal, sarqytAppContext().mainExecutor) { location ->
                if (cont.isActive) {
                    cont.resume(location?.let { GeoPoint(it.latitude, it.longitude) })
                }
            }
        }.onFailure { if (cont.isActive) cont.resume(null) }
    }
}
