package io.github.mohuddle.overhead.sky

import android.annotation.SuppressLint
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import io.github.mohuddle.overhead.data.OverheadConfig
import io.github.mohuddle.overhead.domain.Place
import java.util.Locale
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

const val DEVICE_DENIED = "Location permission is off. A ZIP or city works too."
const val DEVICE_SERVICES_OFF = "Location services are off. Turn on Location or enter a ZIP or city."
const val DEVICE_TIMEOUT = "Couldn't read a device location."
private const val FIX_TIMEOUT_MS = 10_000L

sealed class DeviceFixResult {
    data class Success(val location: Location) : DeviceFixResult()
    data object PermissionDenied : DeviceFixResult()
    data object ServicesDisabled : DeviceFixResult()
    data object Timeout : DeviceFixResult()
}

fun devicePlace(lat: Double, lon: Double, accuracyM: Double?): Place {
    val label = String.format(Locale.US, "%.4f, %.4f", lat, lon)
    return Place(lat, lon, "device", label, accuracyM)
}

fun onPermissionDenied(config: OverheadConfig): OverheadConfig = config

fun locationProvider(): String {
    return if (Build.VERSION.SDK_INT >= 31) {
        LocationManager.FUSED_PROVIDER
    } else {
        LocationManager.GPS_PROVIDER
    }
}

@SuppressLint("InlinedApi")
fun candidateProviders(sdkInt: Int, available: Collection<String>): List<String> {
    val preferred = if (sdkInt >= 31) {
        listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    } else {
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    }
    return preferred.filter { it in available }
}

@SuppressLint("MissingPermission")
suspend fun readDeviceFixResult(manager: LocationManager, timeoutMs: Long = FIX_TIMEOUT_MS): DeviceFixResult {
    if (!runCatching { LocationManagerCompat.isLocationEnabled(manager) }.getOrDefault(true)) {
        return DeviceFixResult.ServicesDisabled
    }
    val providers = candidateProviders(Build.VERSION.SDK_INT, manager.allProviders)
    if (providers.isEmpty()) return DeviceFixResult.ServicesDisabled
    val enabled = providers.filter { provider ->
        runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
    }
    if (enabled.isEmpty()) return DeviceFixResult.ServicesDisabled
    var lastSecurityError: SecurityException? = null
    for (provider in enabled) {
        try {
            val location = withTimeoutOrNull(timeoutMs) {
                if (Build.VERSION.SDK_INT >= 30) {
                    readCurrent(manager, provider)
                } else {
                    readOneShot(manager, provider)
                }
            }
            if (location != null) return DeviceFixResult.Success(location)
        } catch (error: CancellationException) {
            throw error
        } catch (error: SecurityException) {
            lastSecurityError = error
        } catch (_: Exception) {
            // Try the next available provider.
        }
    }
    if (lastSecurityError != null) return DeviceFixResult.PermissionDenied
    return DeviceFixResult.Timeout
}

@SuppressLint("MissingPermission")
suspend fun readDeviceFix(manager: LocationManager, timeoutMs: Long = FIX_TIMEOUT_MS): Location? {
    return when (val result = readDeviceFixResult(manager, timeoutMs)) {
        is DeviceFixResult.Success -> result.location
        DeviceFixResult.PermissionDenied -> throw SecurityException("Location permission denied")
        DeviceFixResult.ServicesDisabled, DeviceFixResult.Timeout -> null
    }
}

@RequiresApi(Build.VERSION_CODES.R)
@SuppressLint("MissingPermission")
private suspend fun readCurrent(manager: LocationManager, provider: String): Location? {
    return suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        manager.getCurrentLocation(provider, signal, Executor { it.run() }) { location ->
            if (continuation.isActive) continuation.resume(location)
        }
    }
}

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private suspend fun readOneShot(manager: LocationManager, provider: String): Location? {
    return suspendCancellableCoroutine { continuation ->
        val listener = object : LocationListenerCompat {
            override fun onLocationChanged(location: Location) {
                manager.removeUpdates(this)
                if (continuation.isActive) continuation.resume(location)
            }

            override fun onProviderDisabled(disabledProvider: String) {
                if (disabledProvider == provider) {
                    manager.removeUpdates(this)
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }
        continuation.invokeOnCancellation { manager.removeUpdates(listener) }
        manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
    }
}
