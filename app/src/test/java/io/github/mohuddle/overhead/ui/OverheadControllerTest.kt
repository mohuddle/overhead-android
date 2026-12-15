package io.github.mohuddle.overhead.ui

import io.github.mohuddle.overhead.data.OverheadStore
import io.github.mohuddle.overhead.domain.Aircraft
import io.github.mohuddle.overhead.domain.FeedChoice
import io.github.mohuddle.overhead.sky.DEVICE_DENIED
import io.github.mohuddle.overhead.sky.DEVICE_SERVICES_OFF
import io.github.mohuddle.overhead.sky.emptySky
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OverheadControllerTest {
    @Rule @JvmField val tmp = TemporaryFolder()

    @Test fun settingPlaceWhileIdleRunsOneShotFetchAndClearsBothErrors() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val store = OverheadStore.create(File(tmp.newFolder(), "store.preferences_pb"))
            val sky = MutableStateFlow(emptySky())
            var fetchCalls = 0
            val controller = OverheadController(
                store = store,
                scope = scope,
                skyFlow = sky,
                publishSky = { sky.value = it },
                geocode = { _, _ -> """[{"lat":"34.0195","lon":"-118.4912","display_name":"Santa Monica"}]""" },
                fetchSky = { _, _ ->
                    fetchCalls += 1
                    FeedChoice(true, listOf(samplePlane()), "adsb.fi", "")
                },
                locate = { LocateOutcome.TimedOut },
                startWatchService = { true },
                stopWatchService = {},
                nowEpochMs = { 1_700_000_000_000L },
                formatTime = { if (it == 0L) null else "3:04 PM" },
            )
            val collector = scope.launch { controller.screen.collect {} }

            controller.denyDevice(permanentlyDenied = true)
            val deniedState = withTimeout(5_000) {
                controller.screen.first { it.deviceError == DEVICE_DENIED }
            }
            assertTrue(deniedState.deviceSettingsVisible)

            controller.set("Santa Monica")
            val loaded = withTimeout(5_000) {
                controller.screen.first { it.rows.size == 1 && !it.isRefreshing }
            }

            assertEquals(1, fetchCalls)
            assertNull(loaded.placeError)
            assertNull(loaded.deviceError)
            assertFalse(loaded.deviceSettingsVisible)
            assertEquals("UAL2373", loaded.rows.single().callsign)
            collector.cancel()
        } finally {
            scope.cancel()
        }
    }

    @Test fun concurrentSetCancelsEarlierSlowGeocode() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val store = OverheadStore.create(File(tmp.newFolder(), "store.preferences_pb"))
            val sky = MutableStateFlow(emptySky())
            val firstStarted = CompletableDeferred<Unit>()
            val firstGate = CompletableDeferred<String>()
            var geocodeCalls = 0
            val controller = OverheadController(
                store = store,
                scope = scope,
                skyFlow = sky,
                publishSky = { sky.value = it },
                geocode = { _, _ ->
                    val call = ++geocodeCalls
                    if (call == 1) {
                        firstStarted.complete(Unit)
                        firstGate.await()
                    } else {
                        """[{"lat":"36.0626","lon":"-94.1574","display_name":"Fayetteville"}]"""
                    }
                },
                fetchSky = { _, _ -> FeedChoice(true, emptyList(), "adsb.fi", "") },
                locate = { LocateOutcome.TimedOut },
                startWatchService = { true },
                stopWatchService = {},
                nowEpochMs = { 1_700_000_000_000L },
                formatTime = { null },
            )
            val collector = scope.launch { controller.screen.collect {} }

            controller.set("Slow City")
            withTimeout(5_000) {
                firstStarted.await()
                controller.screen.first { it.isGeocoding }
            }

            controller.set("Fayetteville")
            withTimeout(5_000) {
                controller.screen.first { it.placeLine?.startsWith("Fayetteville") == true && !it.isGeocoding }
            }

            firstGate.complete("""[{"lat":"40.7128","lon":"-74.0060","display_name":"New York"}]""")
            assertEquals("Fayetteville", store.config.first().place?.label)
            collector.cancel()
        } finally {
            scope.cancel()
        }
    }

    @Test fun deviceServicesOffAndToggleWatchWithoutPlace() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val store = OverheadStore.create(File(tmp.newFolder(), "store.preferences_pb"))
            val sky = MutableStateFlow(emptySky())
            var asked = 0
            var started = 0
            val controller = OverheadController(
                store = store,
                scope = scope,
                skyFlow = sky,
                publishSky = { sky.value = it },
                geocode = { _, _ -> "[]" },
                fetchSky = { _, _ -> FeedChoice(true, emptyList(), "adsb.fi", "") },
                locate = { LocateOutcome.ServicesOff },
                startWatchService = {
                    started += 1
                    true
                },
                stopWatchService = {},
                nowEpochMs = { 1_700_000_000_000L },
                formatTime = { null },
            )
            val collector = scope.launch { controller.screen.collect {} }

            controller.toggleWatch { asked += 1 }
            controller.readDevice()
            val errorState = withTimeout(5_000) {
                controller.screen.first { it.deviceError == DEVICE_SERVICES_OFF && !it.isLocating }
            }
            assertEquals(DEVICE_SERVICES_OFF, errorState.deviceError)
            assertEquals(0, asked)
            assertEquals(0, started)
            assertFalse(store.config.first().watch)
            collector.cancel()
        } finally {
            scope.cancel()
        }
    }

    private fun samplePlane() = Aircraft(
        hex = "a5d28c",
        callsign = "UAL2373",
        registration = "N47412",
        type = "B39M",
        desc = "BOEING 737 MAX 9",
        lat = 34.02,
        lon = -118.49,
        altFt = 4200,
        ground = false,
        gsKt = 288.0,
        track = 268.0,
        miles = 0.8,
        bearing = 45.0,
        ring = 1,
        seen = 1.2,
    )
}
