package io.github.mohuddle.overhead.sky

import io.github.mohuddle.overhead.data.OverheadConfig
import io.github.mohuddle.overhead.domain.Aircraft
import io.github.mohuddle.overhead.domain.AlertEvent
import io.github.mohuddle.overhead.domain.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotifyPlanTest {
    @Test fun channelsMatchTheFourRows() {
        val specs = channels()
        assertEquals(
            listOf("overhead-watch", "overhead-1", "overhead-5", "overhead-10"),
            specs.map { it.id },
        )
        assertEquals(listOf("low", "high", "default", "low"), specs.map { it.importance })
        assertEquals(listOf("overhead-watch"), specs.filter { it.silent && it.ongoing }.map { it.id })
        assertTrue(specs.drop(1).all { !it.silent && !it.ongoing })
    }

    @Test fun singlePlaneOpensTheGlobe() {
        val open = alertOpen(event(extra = 0))
        assertEquals(AlertOpen.Globe("https://globe.adsbexchange.com/?icao=acdfe5"), open)
    }

    @Test fun groupedAlertOpensTheApp() {
        assertEquals(AlertOpen.App, alertOpen(event(extra = 2)))
    }

    @Test fun deniedPermissionDoesNotSpendTheRing() {
        val toast = event(extra = 0)
        assertFalse(shouldPersistAlerted(toast, notificationsAllowed = false))
        assertTrue(shouldPersistAlerted(toast, notificationsAllowed = true))
        assertTrue(shouldPersistAlerted(null, notificationsAllowed = false))
    }

    @Test fun notificationLineFollowsThePermission() {
        assertTrue(notificationsDenied(33, granted = false))
        assertFalse(notificationsDenied(33, granted = true))
        assertFalse(notificationsDenied(29, granted = false))
    }

    @Test fun timeoutKeepsTheListAndSaysWhy() {
        val sky = emptySky().copy(lastSuccessProvider = "adsb.fi", lastSuccessEpochMs = 50)
        val next = skyAfterTimeout(sky)
        assertEquals(WATCH_TIMEOUT, next.error)
        assertEquals("adsb.fi", next.lastSuccessProvider)
        assertEquals(50L, next.lastSuccessEpochMs)
        assertEquals(
            "Watch stopped. Android limits how long this can run in the background.",
            WATCH_TIMEOUT,
        )
    }

    @Test fun watchTitle() {
        assertEquals("Overhead is watching", WATCH_TITLE)
    }

    @Test fun dismissKeepsThePlaceAndStopsWatch() {
        val place = Place(36.0626, -94.1574, "manual", "Fayetteville", null)
        val config = OverheadConfig(
            place = place,
            rings = listOf(1, 5, 10),
            notify = true,
            watch = true,
            alerted = mapOf("acdfe5" to listOf(1, 5, 10)),
        )
        val next = afterWatchDismissed(config)
        assertFalse(next.watch)
        assertEquals(place, next.place)
        assertEquals(config.rings, next.rings)
        assertTrue(next.notify)
        assertEquals(config.alerted, next.alerted)
    }

    @Test fun bootDataSyncBlockedOnAndroid15Plus() {
        assertTrue(canStartDataSyncFromBoot(34))
        assertFalse(canStartDataSyncFromBoot(35))
        assertFalse(canStartDataSyncFromBoot(36))
    }

    @Test fun alertNotificationIdsAreDistinctPerRing() {
        assertEquals(101, alertNotificationId(1))
        assertEquals(105, alertNotificationId(5))
        assertEquals(110, alertNotificationId(10))
    }

    @Test fun watchSummaryReflectsLiveSkyState() {
        val place = Place(36.0626, -94.1574, "manual", "Fayetteville", null)
        assertEquals("Fayetteville · No aircraft in range", watchSummary(place, emptyList(), ""))
        assertEquals("ADS-B feeds failed", watchSummary(place, emptyList(), "ADS-B feeds failed"))
        val one = Aircraft(
            hex = "a5d28c", callsign = "UAL2373", registration = "", type = "B39M", desc = "",
            lat = 36.07, lon = -94.16, altFt = 4200, ground = false, gsKt = null, track = null,
            miles = 0.8, bearing = 45.0, ring = 1, seen = 1.0,
        )
        assertEquals("Fayetteville · UAL2373 · 0.8 mi NE", watchSummary(place, listOf(one), ""))
        assertEquals(
            "Fayetteville · 2 in range · UAL2373 · 0.8 mi NE",
            watchSummary(place, listOf(one, one.copy(hex = "bc1234", miles = 3.2)), ""),
        )
    }

    private fun event(extra: Int) = AlertEvent(
        hex = "acdfe5",
        callsign = "N123",
        type = "C172",
        miles = 0.4,
        ring = 1,
        altFt = 1200,
        ground = false,
        gsKt = null,
        extra = extra,
    )
}
