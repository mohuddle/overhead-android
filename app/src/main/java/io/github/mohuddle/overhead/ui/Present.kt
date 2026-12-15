package io.github.mohuddle.overhead.ui

import io.github.mohuddle.overhead.domain.Aircraft
import io.github.mohuddle.overhead.domain.Place
import io.github.mohuddle.overhead.domain.aircraftLine
import io.github.mohuddle.overhead.domain.compassPoint
import io.github.mohuddle.overhead.domain.formatAlt
import io.github.mohuddle.overhead.domain.formatMiles
import io.github.mohuddle.overhead.domain.globeUrlOrNull
import io.github.mohuddle.overhead.domain.nearestLine
import java.util.Locale

data class RingChip(val ring: Int, val label: String, val count: Int, val selected: Boolean)

data class PlaneRow(
    val hex: String,
    val distanceLabel: String,
    val compass: String,
    val callsign: String,
    val subtitle: String,
    val altitudeLabel: String,
    val line: String,
    val contentDescription: String,
    val insideOneMile: Boolean,
    val url: String,
)

data class ScreenState(
    val badge: String,
    val watching: Boolean,
    val statusLine: String,
    val statusAccent: Boolean,
    val placeholder: String,
    val placeLine: String?,
    val rings: List<RingChip>,
    val watchLabel: String,
    val watchEnabled: Boolean,
    val notifyLabel: String,
    val notifyOn: Boolean,
    val clearVisible: Boolean,
    val emptyCopy: String?,
    val rows: List<PlaneRow>,
    val caption: String?,
    val placeError: String?,
    val deviceError: String?,
    val deviceSettingsVisible: Boolean,
    val notifyError: String?,
    val notifySettingsVisible: Boolean,
    val isGeocoding: Boolean,
    val isLocating: Boolean,
    val isRefreshing: Boolean,
    val canRefresh: Boolean,
)

data class PresentInput(
    val place: Place?,
    val rings: List<Int>,
    val notify: Boolean,
    val watch: Boolean,
    val aircraft: List<Aircraft>,
    val error: String,
    val counts: Map<String, Int>,
    val lastSuccessProvider: String,
    val timeLabel: String?,
    val placeError: String?,
    val deviceError: String?,
    val notifyDenied: Boolean,
    val deviceSettingsVisible: Boolean = false,
    val notifySettingsVisible: Boolean = false,
    val isGeocoding: Boolean = false,
    val isLocating: Boolean = false,
    val isRefreshing: Boolean = false,
    val hasPolled: Boolean = false,
)

private const val PLACEHOLDER = "90401, Santa Monica, or 34.0195, -118.4912"

fun present(input: PresentInput): ScreenState {
    val hasPlace = input.place != null
    val watching = input.watch && hasPlace
    val nearest = input.aircraft.firstOrNull()
    val isInitialFetch = hasPlace &&
        !input.hasPolled &&
        input.error.isBlank() &&
        nearest == null &&
        (watching || input.isRefreshing)
    val statusLine = when {
        input.error.isNotBlank() -> input.error
        isInitialFetch -> "Checking sky..."
        else -> nearestLine(hasPlace, nearest)
    }
    val rows = if (hasPlace) {
        input.aircraft.mapNotNull { plane ->
            val url = globeUrlOrNull(plane.hex) ?: return@mapNotNull null
            val distance = formatMiles(plane.miles)
            val compass = compassPoint(plane.bearing)
            val altitude = formatAlt(plane.altFt, plane.ground)
            val subtitleBits = mutableListOf<String>()
            if (plane.type.isNotBlank()) subtitleBits += plane.type
            plane.gsKt?.let { speed ->
                subtitleBits += String.format(Locale.US, "%.0f kt", speed)
            }
            PlaneRow(
                hex = plane.hex,
                distanceLabel = distance,
                compass = compass,
                callsign = plane.callsign,
                subtitle = subtitleBits.joinToString(" · "),
                altitudeLabel = altitude,
                line = aircraftLine(plane),
                contentDescription = planeContentDescription(plane, distance, compass, altitude),
                insideOneMile = plane.miles <= 1.0,
                url = url,
            )
        }
    } else {
        emptyList()
    }
    val place = input.place
    val placeLine = when {
        place == null -> null
        input.lastSuccessProvider.isBlank() -> place.label
        else -> "${place.label} · ${input.lastSuccessProvider}"
    }
    val caption = if (input.lastSuccessProvider.isBlank() || input.timeLabel == null) {
        null
    } else {
        "${input.lastSuccessProvider} · ${input.timeLabel}"
    }
    return ScreenState(
        badge = if (watching) "Watching" else "Idle",
        watching = watching,
        statusLine = statusLine,
        statusAccent = watching && input.error.isBlank() && nearest != null,
        placeholder = PLACEHOLDER,
        placeLine = placeLine,
        rings = listOf(1, 5, 10).map { ring ->
            RingChip(ring, "$ring mi", input.counts[ring.toString()] ?: 0, ring in input.rings)
        },
        watchLabel = if (watching) "Stop" else "Watch",
        watchEnabled = hasPlace,
        notifyLabel = if (input.notify) "Turn alerts off" else "Turn alerts on",
        notifyOn = input.notify,
        clearVisible = hasPlace,
        emptyCopy = when {
            rows.isNotEmpty() -> null
            !hasPlace -> "Set a location to list nearby flights."
            isInitialFetch -> "Checking sky..."
            else -> "No aircraft in range."
        },
        rows = rows,
        caption = caption,
        placeError = input.placeError,
        deviceError = input.deviceError,
        deviceSettingsVisible = input.deviceError != null && input.deviceSettingsVisible,
        notifyError = if (input.notifyDenied) "Notifications are off." else null,
        notifySettingsVisible = input.notifyDenied && input.notifySettingsVisible,
        isGeocoding = input.isGeocoding,
        isLocating = input.isLocating,
        isRefreshing = input.isRefreshing,
        canRefresh = hasPlace,
    )
}

private fun planeContentDescription(
    plane: Aircraft,
    distance: String,
    compass: String,
    altitude: String,
): String {
    val parts = mutableListOf<String>()
    parts += plane.callsign
    if (plane.type.isNotBlank()) parts += plane.type
    parts += "${distance.replace(" mi", " miles")} ${spokenCompass(compass)}"
    if (altitude == "ground") {
        parts += "on the ground"
    } else if (altitude.isNotBlank()) {
        parts += altitude.replace(" ft", " feet")
    }
    plane.gsKt?.let { speed ->
        parts += String.format(Locale.US, "%.0f knots", speed)
    }
    return parts.joinToString(", ")
}

private fun spokenCompass(point: String): String = when (point) {
    "N" -> "north"
    "NE" -> "northeast"
    "E" -> "east"
    "SE" -> "southeast"
    "S" -> "south"
    "SW" -> "southwest"
    "W" -> "west"
    "NW" -> "northwest"
    else -> point
}
