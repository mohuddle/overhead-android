package io.github.mohuddle.overhead.ui

import io.github.mohuddle.overhead.data.OverheadStore
import io.github.mohuddle.overhead.domain.FeedChoice
import io.github.mohuddle.overhead.domain.Place
import io.github.mohuddle.overhead.domain.SetQuery
import io.github.mohuddle.overhead.domain.USER_AGENT
import io.github.mohuddle.overhead.domain.classifySet
import io.github.mohuddle.overhead.domain.friendlyGeocodeError
import io.github.mohuddle.overhead.domain.placeFromNominatim
import io.github.mohuddle.overhead.domain.resumesOnColdStart
import io.github.mohuddle.overhead.domain.shouldRunService
import io.github.mohuddle.overhead.domain.summarizeCounts
import io.github.mohuddle.overhead.sky.DEVICE_DENIED
import io.github.mohuddle.overhead.sky.DEVICE_SERVICES_OFF
import io.github.mohuddle.overhead.sky.DEVICE_TIMEOUT
import io.github.mohuddle.overhead.sky.SkyState
import io.github.mohuddle.overhead.sky.devicePlace
import io.github.mohuddle.overhead.sky.emptySky
import io.github.mohuddle.overhead.sky.skyAfterTimeout
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DeviceFix(val lat: Double, val lon: Double, val accuracyM: Double?)

sealed class LocateOutcome {
    data class Found(val fix: DeviceFix) : LocateOutcome()
    data object Denied : LocateOutcome()
    data object ServicesOff : LocateOutcome()
    data object TimedOut : LocateOutcome()
}

private data class UiFlags(
    val placeError: String? = null,
    val deviceError: String? = null,
    val deviceSettingsVisible: Boolean = false,
    val notifyDenied: Boolean = false,
    val notifySettingsVisible: Boolean = false,
    val isGeocoding: Boolean = false,
    val isLocating: Boolean = false,
    val isRefreshing: Boolean = false,
)

internal class OverheadController(
    private val store: OverheadStore,
    private val scope: CoroutineScope,
    private val skyFlow: StateFlow<SkyState>,
    private val publishSky: (SkyState) -> Unit,
    private val geocode: suspend (url: String, userAgent: String) -> String,
    private val fetchSky: suspend (Place, List<Int>) -> FeedChoice,
    private val locate: suspend () -> LocateOutcome,
    private val startWatchService: (refresh: Boolean) -> Boolean,
    private val stopWatchService: () -> Unit,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
    private val formatTime: (Long) -> String? = ::defaultTimeLabel,
) {
    private val flags = MutableStateFlow(UiFlags())
    private var placeJob: Job? = null
    private var refreshJob: Job? = null

    val screen: StateFlow<ScreenState> = combine(
        store.config,
        skyFlow,
        flags,
    ) { config, sky, ui ->
        present(
            PresentInput(
                place = config.place,
                rings = config.rings,
                notify = config.notify,
                watch = config.watch,
                aircraft = sky.aircraft,
                error = sky.error,
                counts = summarizeCounts(sky.aircraft),
                lastSuccessProvider = sky.lastSuccessProvider,
                timeLabel = formatTime(sky.lastSuccessEpochMs),
                placeError = ui.placeError,
                deviceError = ui.deviceError,
                notifyDenied = ui.notifyDenied,
                deviceSettingsVisible = ui.deviceSettingsVisible,
                notifySettingsVisible = ui.notifySettingsVisible,
                isGeocoding = ui.isGeocoding,
                isLocating = ui.isLocating,
                isRefreshing = ui.isRefreshing,
                hasPolled = sky.updatedEpochMs > 0L || sky.lastSuccessEpochMs > 0L,
            ),
        )
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), idleScreen())

    fun resumeOnStart() {
        scope.launch {
            val config = store.config.first()
            if (resumesOnColdStart(config.watch, config.place)) {
                launchWatchService(refresh = false)
            }
        }
    }

    fun set(text: String) {
        placeJob?.cancel()
        placeJob = scope.launch {
            when (val query = classifySet(text)) {
                is SetQuery.Manual -> {
                    storePlace(query.place)
                }
                is SetQuery.Rejected -> {
                    updateFlags { copy(placeError = query.message, isGeocoding = false) }
                }
                is SetQuery.Remote -> {
                    updateFlags { copy(placeError = null, isGeocoding = true, isLocating = false) }
                    try {
                        val body = geocode(query.url, USER_AGENT)
                        val place = placeFromNominatim(text.trim(), body)
                        storePlace(place)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        updateFlags { copy(placeError = friendlyGeocodeError(text.trim(), error)) }
                    } finally {
                        updateFlags { copy(isGeocoding = false) }
                    }
                }
            }
        }
    }

    fun toggleWatch(ask: () -> Unit) {
        scope.launch {
            val next = store.toggleWatch()
            if (next) ask()
            syncService()
        }
    }

    fun toggleNotify(ask: () -> Unit) {
        scope.launch {
            val next = store.toggleNotify()
            if (next) ask()
        }
    }

    fun ring(ring: Int) {
        scope.launch {
            store.toggleRing(ring)
        }
    }

    fun clear() {
        placeJob?.cancel()
        refreshJob?.cancel()
        scope.launch {
            store.clearPlace()
            publishSky(emptySky())
            updateFlags {
                copy(
                    placeError = null,
                    deviceError = null,
                    deviceSettingsVisible = false,
                    isGeocoding = false,
                    isLocating = false,
                    isRefreshing = false,
                )
            }
            stopWatchService()
        }
    }

    fun setNotifyDenied(denied: Boolean, permanentlyDenied: Boolean? = null) {
        updateFlags {
            val settings = when {
                !denied -> false
                permanentlyDenied != null -> permanentlyDenied
                else -> notifySettingsVisible
            }
            copy(notifyDenied = denied, notifySettingsVisible = settings)
        }
    }

    fun readDevice() {
        placeJob?.cancel()
        placeJob = scope.launch {
            updateFlags {
                copy(
                    deviceError = null,
                    deviceSettingsVisible = false,
                    isLocating = true,
                    isGeocoding = false,
                )
            }
            try {
                when (val outcome = locate()) {
                    is LocateOutcome.Found -> {
                        val fix = outcome.fix
                        storePlace(devicePlace(fix.lat, fix.lon, fix.accuracyM))
                    }
                    LocateOutcome.Denied -> {
                        updateFlags { copy(deviceError = DEVICE_DENIED) }
                    }
                    LocateOutcome.ServicesOff -> {
                        updateFlags { copy(deviceError = DEVICE_SERVICES_OFF) }
                    }
                    LocateOutcome.TimedOut -> {
                        updateFlags { copy(deviceError = DEVICE_TIMEOUT) }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } finally {
                updateFlags { copy(isLocating = false) }
            }
        }
    }

    fun denyDevice(permanentlyDenied: Boolean = false) {
        updateFlags {
            copy(
                deviceError = DEVICE_DENIED,
                deviceSettingsVisible = permanentlyDenied,
                isLocating = false,
            )
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            val config = store.config.first()
            val place = config.place ?: return@launch
            updateFlags { copy(isRefreshing = true) }
            try {
                val choice = fetchSky(place, config.rings)
                val latest = store.config.first()
                if (latest.place?.lat != place.lat || latest.place.lon != place.lon) return@launch
                val currentSky = skyFlow.value
                val now = nowEpochMs()
                if (choice.replace) {
                    publishSky(
                        currentSky.copy(
                            aircraft = choice.aircraft,
                            provider = choice.provider,
                            error = "",
                            updatedEpochMs = now,
                            lastSuccessProvider = choice.provider,
                            lastSuccessEpochMs = now,
                        ),
                    )
                } else {
                    publishSky(currentSky.copy(provider = "", error = choice.error))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                publishSky(skyFlow.value.copy(provider = "", error = "ADS-B feeds failed (request failed)"))
            } finally {
                updateFlags { copy(isRefreshing = false) }
            }
        }
    }

    private suspend fun storePlace(place: Place) {
        val previous = store.config.first()
        val moved = previous.place == null ||
            previous.place.lat != place.lat ||
            previous.place.lon != place.lon
        store.setPlace(place)
        updateFlags {
            copy(
                placeError = null,
                deviceError = null,
                deviceSettingsVisible = false,
            )
        }
        if (moved) publishSky(emptySky())
        val updated = store.config.first()
        if (shouldRunService(updated.watch, updated.place)) {
            launchWatchService(refresh = moved)
        } else {
            stopWatchService()
            refresh()
        }
    }

    private suspend fun syncService(refresh: Boolean = false) {
        val config = store.config.first()
        if (shouldRunService(config.watch, config.place)) {
            launchWatchService(refresh = refresh)
        } else {
            stopWatchService()
        }
    }

    private suspend fun launchWatchService(refresh: Boolean) {
        if (!startWatchService(refresh)) {
            store.setWatch(false)
            publishSky(skyAfterTimeout(skyFlow.value))
        }
    }

    private inline fun updateFlags(transform: UiFlags.() -> UiFlags) {
        flags.value = flags.value.transform()
    }
}

private fun idleScreen(): ScreenState = present(
    PresentInput(
        place = null,
        rings = listOf(1, 5, 10),
        notify = true,
        watch = false,
        aircraft = emptyList(),
        error = "",
        counts = emptyMap(),
        lastSuccessProvider = "",
        timeLabel = null,
        placeError = null,
        deviceError = null,
        notifyDenied = false,
    ),
)

private val timeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

private fun defaultTimeLabel(epochMs: Long): String? {
    if (epochMs == 0L) return null
    val local = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalTime()
    return timeFormatter.format(local)
}
