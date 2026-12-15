package io.github.mohuddle.overhead.data

import io.github.mohuddle.overhead.domain.Place
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OverheadStoreTest {
    @Rule @JvmField val tmp = TemporaryFolder()
    @Test fun defaults() = runBlocking {
        val store = OverheadStore.create(tempFile())
        val config = store.config.first()
        assertNull(config.place)
        assertEquals(listOf(1, 5, 10), config.rings)
        assertEquals(true, config.notify)
        assertEquals(false, config.watch)
        assertEquals(emptyMap<String, List<Int>>(), config.alerted)
    }

    @Test fun roundTripAndEmptyRingsRestore() = runBlocking {
        val store = OverheadStore.create(tempFile())
        store.setPlace(Place(36.0, -94.1, "manual", "Fayetteville", null))
        store.setRings(listOf(5))
        store.setNotify(false)
        store.setWatch(true)
        store.setAlerted(mapOf("aa" to listOf(1, 5)))
        val saved = store.config.first()
        assertEquals(Place(36.0, -94.1, "manual", "Fayetteville", null), saved.place)
        assertEquals(listOf(5), saved.rings)
        assertEquals(false, saved.notify)
        assertEquals(true, saved.watch)
        assertEquals(mapOf("aa" to listOf(1, 5)), saved.alerted)
        store.setRings(emptyList())
        assertEquals(listOf(1, 5, 10), store.config.first().rings)
    }

    @Test fun clearKeepsRingsAndNotify() = runBlocking {
        val store = OverheadStore.create(tempFile())
        store.setPlace(Place(36.0, -94.1, "manual", "Fayetteville", null))
        store.setRings(listOf(5))
        store.setNotify(false)
        store.setWatch(true)
        store.setAlerted(mapOf("aa" to listOf(1, 5)))
        store.clearPlace()
        val cleared = store.config.first()
        assertNull(cleared.place)
        assertEquals(false, cleared.watch)
        assertEquals(emptyMap<String, List<Int>>(), cleared.alerted)
        assertEquals(listOf(5), cleared.rings)
        assertEquals(false, cleared.notify)
    }

    @Test fun corruptValuesFallBack() {
        assertEquals(emptyMap<String, List<Int>>(), decodeAlerted("not json"))
        assertEquals(listOf(1, 5, 10), decodeRings("nope"))
    }

    @Test fun afterClearDropsPlaceWatchAndAlerts() {
        val place = Place(36.0, -94.1, "manual", "Fayetteville", null)
        val config = OverheadConfig(place, listOf(5), notify = false, watch = true, alerted = mapOf("aa" to listOf(1)))
        val cleared = afterClear(config)
        assertNull(cleared.place)
        assertEquals(false, cleared.watch)
        assertEquals(emptyMap<String, List<Int>>(), cleared.alerted)
        assertEquals(listOf(5), cleared.rings)
        assertEquals(false, cleared.notify)
    }

    @Test fun movingPlaceClearsAlertedWhileSameCoordsKeepIt() = runBlocking {
        val store = OverheadStore.create(tempFile())
        val first = Place(36.0, -94.1, "manual", "Fayetteville", null)
        store.setPlace(first)
        store.setAlerted(mapOf("a5d28c" to listOf(1, 5)))
        store.setPlace(first.copy(label = "Fayetteville, AR"))
        assertEquals(mapOf("a5d28c" to listOf(1, 5)), store.config.first().alerted)
        store.setPlace(Place(34.0195, -118.4912, "manual", "Santa Monica", null))
        assertEquals(emptyMap<String, List<Int>>(), store.config.first().alerted)
    }

    @Test fun corruptDataStoreFileRecoversToDefaults() = runBlocking {
        val file = tempFile()
        file.writeBytes(byteArrayOf(0x00, 0xFF.toByte(), 0x13, 0x37, 0x7F))
        val store = OverheadStore.create(file)
        val config = store.config.first()
        assertNull(config.place)
        assertEquals(listOf(1, 5, 10), config.rings)
        assertEquals(true, config.notify)
        assertEquals(false, config.watch)
        assertEquals(emptyMap<String, List<Int>>(), config.alerted)
    }

    @Test fun decodeAlertedFiltersJsonNullsAndInvalidEntries() {
        val decoded = decodeAlerted("""{"aa":null,"bb":[1,null,5,"10","bad"],"":[1],"cc":"not-array"}""")
        assertEquals(mapOf("bb" to listOf(1, 5, 10)), decoded)
    }

    @Test fun atomicTogglesUpdateStoreSafely() = runBlocking {
        val store = OverheadStore.create(tempFile())
        assertFalse(store.toggleWatch())
        assertFalse(store.config.first().watch)

        store.setPlace(Place(36.0, -94.1, "manual", "Fayetteville", null))
        assertTrue(store.toggleWatch())
        assertTrue(store.config.first().watch)
        assertFalse(store.toggleWatch())

        assertFalse(store.toggleNotify())
        assertFalse(store.config.first().notify)
        assertTrue(store.toggleNotify())

        assertEquals(listOf(5, 10), store.toggleRing(1))
        assertEquals(listOf(10), store.toggleRing(5))
        assertEquals(listOf(1, 5, 10), store.toggleRing(10))
    }

    private fun tempFile(): File = File(tmp.newFolder(), "overhead-store.preferences_pb")
}
