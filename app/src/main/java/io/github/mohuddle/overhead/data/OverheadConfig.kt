package io.github.mohuddle.overhead.data

import com.google.gson.JsonParser
import io.github.mohuddle.overhead.domain.Place
import io.github.mohuddle.overhead.domain.jsonCodec
import io.github.mohuddle.overhead.domain.normalizeRings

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
        val parsed = JsonParser.parseString(raw)
        if (!parsed.isJsonObject) return emptyMap()
        val result = linkedMapOf<String, List<Int>>()
        for ((key, value) in parsed.asJsonObject.entrySet()) {
            val hex = key?.trim().orEmpty()
            if (hex.isEmpty() || value == null || !value.isJsonArray) continue
            val rings = value.asJsonArray.mapNotNull { element ->
                if (element == null || element.isJsonNull || !element.isJsonPrimitive) {
                    null
                } else {
                    val primitive = element.asJsonPrimitive
                    when {
                        primitive.isNumber -> runCatching { primitive.asInt }.getOrNull()
                        primitive.isString -> primitive.asString.trim().toIntOrNull()
                        else -> null
                    }
                }
            }
            if (rings.isNotEmpty()) result[hex] = rings
        }
        result
    } catch (_: Exception) {
        emptyMap()
    }
}

fun encodeAlerted(alerted: Map<String, List<Int>>): String = jsonCodec.toJson(alerted)

fun decodeRings(raw: String?): List<Int> {
    val parsed = raw.orEmpty().split(",").mapNotNull { it.trim().toIntOrNull() }
    return normalizeRings(parsed)
}
