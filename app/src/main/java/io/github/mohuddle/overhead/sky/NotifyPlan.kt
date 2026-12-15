package io.github.mohuddle.overhead.sky

import io.github.mohuddle.overhead.data.OverheadConfig
import io.github.mohuddle.overhead.domain.Aircraft
import io.github.mohuddle.overhead.domain.AlertEvent
import io.github.mohuddle.overhead.domain.Place
import io.github.mohuddle.overhead.domain.globeUrlOrNull
import io.github.mohuddle.overhead.domain.nearestLine

data class ChannelSpec(
    val id: String,
    val importance: String,
    val silent: Boolean,
    val ongoing: Boolean,
)

fun channels(): List<ChannelSpec> = listOf(
    ChannelSpec("overhead-watch", "low", silent = true, ongoing = true),
    ChannelSpec("overhead-1", "high", silent = false, ongoing = false),
    ChannelSpec("overhead-5", "default", silent = false, ongoing = false),
    ChannelSpec("overhead-10", "low", silent = false, ongoing = false),
)

sealed class AlertOpen {
    data class Globe(val url: String) : AlertOpen()
    data object App : AlertOpen()
}

fun alertOpen(event: AlertEvent): AlertOpen {
    if (event.extra > 0) return AlertOpen.App
    val url = globeUrlOrNull(event.hex) ?: return AlertOpen.App
    return AlertOpen.Globe(url)
}

const val WATCH_TITLE = "Overhead is watching"
const val WATCH_TIMEOUT = "Watch stopped. Android limits how long this can run in the background."
const val OFFLINE_ERROR = "Offline — waiting for network."
const val STOP_WATCH = "io.github.mohuddle.overhead.action.STOP_WATCH"
const val REFRESH_WATCH = "io.github.mohuddle.overhead.action.REFRESH_WATCH"
const val BOOT_RESUME_TITLE = "Overhead paused after reboot"
const val BOOT_RESUME_BODY = "Tap to open Overhead and resume watching."
const val TIMEOUT_RESUME_TITLE = "Overhead watch paused"
const val TIMEOUT_RESUME_BODY = "Android paused background watching. Tap to open Overhead and resume."

fun alertNotificationId(ring: Int): Int = 100 + ring

fun canStartDataSyncFromBoot(sdkInt: Int): Boolean = sdkInt < 35

fun watchSummary(place: Place?, aircraft: List<Aircraft>, error: String): String {
    if (error.isNotBlank()) return error
    if (place == null) return "Set a location to watch the sky"
    if (aircraft.isEmpty()) return "${place.label} · No aircraft in range"
    val nearest = nearestLine(true, aircraft.first())
    if (aircraft.size == 1) return "${place.label} · $nearest"
    return "${place.label} · ${aircraft.size} in range · $nearest"
}

fun shouldPersistAlerted(toast: AlertEvent?, notificationsAllowed: Boolean): Boolean {
    return toast == null || notificationsAllowed
}

fun notificationsDenied(sdkInt: Int, granted: Boolean): Boolean = sdkInt >= 33 && !granted

fun skyAfterTimeout(sky: SkyState): SkyState = sky.copy(error = WATCH_TIMEOUT)

fun afterWatchDismissed(config: OverheadConfig): OverheadConfig = config.copy(watch = false)
