package io.github.mohuddle.overhead.ui

import android.app.Application
import android.content.Intent
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.mohuddle.overhead.OverheadApp
import io.github.mohuddle.overhead.domain.fetchWith
import io.github.mohuddle.overhead.sky.DeviceFixResult
import io.github.mohuddle.overhead.sky.OverheadService
import io.github.mohuddle.overhead.sky.REFRESH_WATCH
import io.github.mohuddle.overhead.sky.SkyHolder
import io.github.mohuddle.overhead.sky.httpGet
import io.github.mohuddle.overhead.sky.readDeviceFixResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

class OverheadViewModel(app: Application) : AndroidViewModel(app) {
    private val controller = OverheadController(
        store = (app as OverheadApp).store,
        scope = viewModelScope,
        skyFlow = SkyHolder.sky,
        publishSky = SkyHolder::publish,
        geocode = { url, userAgent -> withContext(Dispatchers.IO) { httpGet(url, userAgent) } },
        fetchSky = { place, rings ->
            withContext(Dispatchers.IO) { fetchWith(::httpGet, place.lat, place.lon, rings) }
        },
        locate = {
            val manager = getApplication<Application>().getSystemService(LocationManager::class.java)
            if (manager == null) {
                LocateOutcome.ServicesOff
            } else {
                when (val result = readDeviceFixResult(manager)) {
                    is DeviceFixResult.Success -> {
                        val fix = result.location
                        val accuracy = if (fix.hasAccuracy()) fix.accuracy.toDouble() else null
                        LocateOutcome.Found(DeviceFix(fix.latitude, fix.longitude, accuracy))
                    }
                    DeviceFixResult.PermissionDenied -> LocateOutcome.Denied
                    DeviceFixResult.ServicesDisabled -> LocateOutcome.ServicesOff
                    DeviceFixResult.Timeout -> LocateOutcome.TimedOut
                }
            }
        },
        startWatchService = { refresh ->
            val context = getApplication<Application>()
            val intent = Intent(context, OverheadService::class.java).apply {
                if (refresh) action = REFRESH_WATCH
            }
            try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (_: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException (API 31+) extends IllegalStateException.
                false
            }
        },
        stopWatchService = {
            val context = getApplication<Application>()
            context.stopService(Intent(context, OverheadService::class.java))
        },
    )

    val screen: StateFlow<ScreenState> = controller.screen

    init {
        controller.resumeOnStart()
    }

    fun set(text: String) = controller.set(text)

    fun toggleWatch(ask: () -> Unit) = controller.toggleWatch(ask)

    fun toggleNotify(ask: () -> Unit) = controller.toggleNotify(ask)

    fun ring(ring: Int) = controller.ring(ring)

    fun clear() = controller.clear()

    fun setNotifyDenied(denied: Boolean, permanentlyDenied: Boolean? = null) =
        controller.setNotifyDenied(denied, permanentlyDenied)

    fun readDevice() = controller.readDevice()

    fun denyDevice(permanentlyDenied: Boolean = false) = controller.denyDevice(permanentlyDenied)

    fun refresh() = controller.refresh()
}
