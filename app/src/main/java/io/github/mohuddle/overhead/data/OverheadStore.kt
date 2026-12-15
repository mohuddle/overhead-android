package io.github.mohuddle.overhead.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.mohuddle.overhead.domain.Place
import io.github.mohuddle.overhead.domain.normalizeRings
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

class OverheadStore internal constructor(
    private val preferences: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>,
) {
    val config: Flow<OverheadConfig> = preferences.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs -> prefs.toConfig() }

    suspend fun setPlace(place: Place?) {
        preferences.edit { prefs ->
            val moved = place == null || prefs[LAT] != place.lat || prefs[LON] != place.lon
            if (place == null) {
                prefs.remove(LAT)
                prefs.remove(LON)
                prefs.remove(SOURCE)
                prefs.remove(LABEL)
                prefs.remove(ACCURACY)
            } else {
                prefs[LAT] = place.lat
                prefs[LON] = place.lon
                prefs[SOURCE] = place.source
                prefs[LABEL] = place.label
                if (place.accuracyM == null) prefs.remove(ACCURACY) else prefs[ACCURACY] = place.accuracyM
            }
            if (moved) prefs.remove(ALERTED)
        }
    }

    suspend fun setRings(rings: List<Int>) {
        preferences.edit { prefs ->
            prefs[RINGS] = normalizeRings(rings).joinToString(",")
        }
    }

    suspend fun toggleRing(ring: Int): List<Int> {
        var updated = listOf(1, 5, 10)
        preferences.edit { prefs ->
            val current = decodeRings(prefs[RINGS])
            val toggled = if (ring in current) current.filter { it != ring } else current + ring
            updated = normalizeRings(toggled)
            prefs[RINGS] = updated.joinToString(",")
        }
        return updated
    }

    suspend fun setNotify(on: Boolean) {
        preferences.edit { prefs -> prefs[NOTIFY] = on }
    }

    suspend fun toggleNotify(): Boolean {
        var updated = true
        preferences.edit { prefs ->
            updated = !(prefs[NOTIFY] ?: true)
            prefs[NOTIFY] = updated
        }
        return updated
    }

    suspend fun setWatch(on: Boolean) {
        preferences.edit { prefs -> prefs[WATCH] = on }
    }

    suspend fun toggleWatch(): Boolean {
        var updated = false
        preferences.edit { prefs ->
            val current = prefs[WATCH] ?: false
            val hasPlace = prefs[LAT] != null && prefs[LON] != null
            if (!current && !hasPlace) {
                updated = false
            } else {
                updated = !current
                prefs[WATCH] = updated
            }
        }
        return updated
    }

    suspend fun setAlerted(alerted: Map<String, List<Int>>) {
        preferences.edit { prefs ->
            prefs[ALERTED] = encodeAlerted(alerted)
        }
    }

    suspend fun clearPlace() {
        preferences.edit { prefs ->
            val cleared = afterClear(prefs.toConfig())
            prefs.clear()
            prefs.write(cleared)
        }
    }

    companion object {
        fun create(context: Context): OverheadStore {
            return create(File(context.filesDir, "overhead.preferences_pb"))
        }

        fun create(file: File): OverheadStore {
            return OverheadStore(
                PreferenceDataStoreFactory.create(
                    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                    produceFile = { file },
                ),
            )
        }
    }
}

private val LAT = doublePreferencesKey("lat")
private val LON = doublePreferencesKey("lon")
private val SOURCE = stringPreferencesKey("source")
private val LABEL = stringPreferencesKey("label")
private val ACCURACY = doublePreferencesKey("accuracyM")
private val RINGS = stringPreferencesKey("rings")
private val NOTIFY = booleanPreferencesKey("notify")
private val WATCH = booleanPreferencesKey("watch")
private val ALERTED = stringPreferencesKey("alerted")

private fun androidx.datastore.preferences.core.Preferences.toConfig(): OverheadConfig {
    val lat = this[LAT]
    val lon = this[LON]
    val place = if (lat == null || lon == null) {
        null
    } else {
        Place(lat, lon, this[SOURCE].orEmpty(), this[LABEL].orEmpty(), this[ACCURACY])
    }
    return OverheadConfig(
        place = place,
        rings = decodeRings(this[RINGS]),
        notify = this[NOTIFY] ?: true,
        watch = this[WATCH] ?: false,
        alerted = decodeAlerted(this[ALERTED]),
    )
}

private fun androidx.datastore.preferences.core.MutablePreferences.write(config: OverheadConfig) {
    val place = config.place
    if (place == null) {
        remove(LAT)
        remove(LON)
        remove(SOURCE)
        remove(LABEL)
        remove(ACCURACY)
    } else {
        this[LAT] = place.lat
        this[LON] = place.lon
        this[SOURCE] = place.source
        this[LABEL] = place.label
        if (place.accuracyM == null) remove(ACCURACY) else this[ACCURACY] = place.accuracyM
    }
    this[RINGS] = config.rings.joinToString(",")
    this[NOTIFY] = config.notify
    this[WATCH] = config.watch
    this[ALERTED] = encodeAlerted(config.alerted)
}
