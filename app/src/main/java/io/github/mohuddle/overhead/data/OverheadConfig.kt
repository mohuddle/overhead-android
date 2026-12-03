package io.github.mohuddle.overhead.data

import com.google.gson.reflect.TypeToken
import io.github.mohuddle.overhead.domain.Place
import io.github.mohuddle.overhead.domain.jsonCodec
import io.github.mohuddle.overhead.domain.normalizeRings

private val alertedType = object : TypeToken<Map<String, List<Int>>>() {}.type

data class OverheadConfig(
    val place: Place?,
    val rings: List<Int>,
    val notify: Boolean,
    val watch: Boolean,
    val alerted: Map<String, List<Int>>,
)

fun afterClear(config: OverheadConfig): OverheadConfig {
    return config.copy(place = null, watch = false, alerted = emptyMap())
}

fun decodeAlerted(raw: String?): Map<String, List<Int>> {
    if (raw.isNullOrBlank()) return emptyMap()
    return try {
        jsonCodec.fromJson<Map<String, List<Int>>>(raw, alertedType) ?: emptyMap()
    } catch (_: Exception) {
        emptyMap()
    }
}

fun encodeAlerted(alerted: Map<String, List<Int>>): String = jsonCodec.toJson(alerted)

fun decodeRings(raw: String?): List<Int> {
    val parsed = raw.orEmpty().split(",").mapNotNull { it.trim().toIntOrNull() }
    return normalizeRings(parsed)
}
