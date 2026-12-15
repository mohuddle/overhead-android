package io.github.mohuddle.overhead.domain

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

private const val MI_PER_NM = 1.150779448
private const val LIST_RADIUS_MI = 20.0
private const val QUERY_NM = 25

/** Only the ADS-B Exchange-style fields we read — skip converting the whole aircraft object. */
private val EXCHANGE_KEYS = listOf(
    "lat", "lon", "alt_baro", "alt_geom", "hex", "flight", "r", "t", "desc",
    "gs", "track", "seen_pos", "seen",
)

data class FeedEndpoint(val name: String, val url: String)

data class FeedChoice(
    val replace: Boolean,
    val aircraft: List<Aircraft>,
    val provider: String,
    val error: String,
    val retryAfterSeconds: Long? = null,
)

fun feedUrls(lat: Double, lon: Double): List<FeedEndpoint> {
    val needed = ceil(LIST_RADIUS_MI / MI_PER_NM).toInt()
    val nm = max(5, min(250, max(needed, QUERY_NM)))
    val qLat = round2(lat)
    val qLon = round2(lon)
    val latText = format2(qLat)
    val lonText = format2(qLon)
    return listOf(
        FeedEndpoint("adsb.fi", "https://opendata.adsb.fi/api/v3/lat/$latText/lon/$lonText/dist/$nm"),
        FeedEndpoint("adsb.lol", "https://api.adsb.lol/v2/lat/$latText/lon/$lonText/dist/$nm"),
        FeedEndpoint("opensky", openskyUrl(qLat, qLon, nm.toDouble())),
    )
}

fun fetchWith(
    get: (url: String, userAgent: String) -> String,
    lat: Double,
    lon: Double,
    rings: List<Int>,
    queryOpenskyWhenPrimariesEmpty: Boolean = false,
): FeedChoice {
    val origin = lat to lon
    val endpoints = feedUrls(lat, lon)
    val errors = mutableListOf<String>()
    var retryAfterSeconds: Long? = null
    var remembered: FeedChoice? = null
    for (endpoint in endpoints.take(2)) {
        val aircraft = try {
            readAircraft(endpoint.name, get(endpoint.url, USER_AGENT), origin, rings)
        } catch (error: Exception) {
            if (error is HttpStatusException && error.retryAfterSeconds != null) {
                retryAfterSeconds = maxOf(retryAfterSeconds ?: 0L, error.retryAfterSeconds)
            }
            errors += "${endpoint.name}: ${friendlyNetworkError(error)}"
            continue
        }
        if (aircraft.isNotEmpty()) return FeedChoice(true, aircraft, endpoint.name, "")
        remembered = FeedChoice(true, emptyList(), endpoint.name, "")
    }
    // Skip OpenSky when both primary feeds succeeded cleanly with an empty sky to respect rate limits.
    if (errors.isEmpty() && remembered != null && !queryOpenskyWhenPrimariesEmpty) {
        return remembered
    }
    val opensky = endpoints.last()
    val openskyAircraft = try {
        readAircraft(opensky.name, get(opensky.url, USER_AGENT), origin, rings)
    } catch (error: Exception) {
        if (error is HttpStatusException && error.retryAfterSeconds != null) {
            retryAfterSeconds = maxOf(retryAfterSeconds ?: 0L, error.retryAfterSeconds)
        }
        errors += "${opensky.name}: ${friendlyNetworkError(error)}"
        null
    }
    if (openskyAircraft != null && (openskyAircraft.isNotEmpty() || remembered == null)) {
        return FeedChoice(true, openskyAircraft, opensky.name, "")
    }
    remembered?.let { return it }
    return FeedChoice(
        replace = false,
        aircraft = emptyList(),
        provider = "",
        error = "ADS-B feeds failed (${errors.joinToString("; ")})",
        retryAfterSeconds = retryAfterSeconds,
    )
}

private fun readAircraft(
    name: String,
    body: String,
    origin: Pair<Double, Double>,
    rings: List<Int>,
): List<Aircraft> {
    val parsed = try {
        JsonParser.parseString(body)
    } catch (_: JsonParseException) {
        throw IllegalStateException("unexpected ADS-B payload")
    }
    if (!parsed.isJsonObject) throw IllegalStateException("unexpected ADS-B payload")
    val root = parsed.asJsonObject
    val normalized = if (name == "opensky") {
        val states = root.get("states")
        val rows = if (states is JsonArray) states else JsonArray()
        rows.mapNotNull { element ->
            if (!element.isJsonArray) return@mapNotNull null
            normalizeOpensky(element.asJsonArray.toPrimitiveList(), origin, rings)
        }
    } else {
        val rows = root.get("ac")
        if (rows !is JsonArray) throw IllegalStateException("unexpected ADS-B payload")
        rows.mapNotNull { element ->
            if (!element.isJsonObject) return@mapNotNull null
            normalizeExchange(element.asJsonObject.toExchangeMap(), origin, rings)
        }
    }
    return filterListed(normalized)
}

private fun openskyUrl(lat: Double, lon: Double, nm: Double): String {
    val dLat = nm / 60.0
    val dLon = nm / max(0.2, 60.0 * abs(cos(Math.toRadians(lat))))
    val laMin = max(-90.0, lat - dLat)
    val laMax = min(90.0, lat + dLat)
    val loMin = max(-180.0, lon - dLon)
    val loMax = min(180.0, lon + dLon)
    return "https://opensky-network.org/api/states/all" +
        "?lamin=${format2(laMin)}&lomin=${format2(loMin)}&lamax=${format2(laMax)}&lomax=${format2(loMax)}"
}

private fun round2(value: Double): Double = round(value * 100.0) / 100.0

private fun format2(value: Double): String = String.format(Locale.US, "%.2f", value)

private fun JsonObject.toExchangeMap(): Map<String, Any?> {
    val map = HashMap<String, Any?>(EXCHANGE_KEYS.size)
    for (key in EXCHANGE_KEYS) {
        val value = get(key) ?: continue
        map[key] = value.toPrimitive()
    }
    return map
}

private fun JsonArray.toPrimitiveList(): List<Any?> {
    val list = ArrayList<Any?>(size())
    for (element in this) list += element.toPrimitive()
    return list
}

private fun com.google.gson.JsonElement.toPrimitive(): Any? {
    if (isJsonNull) return null
    if (!isJsonPrimitive) return null
    val primitive = asJsonPrimitive
    return when {
        primitive.isBoolean -> primitive.asBoolean
        primitive.isNumber -> primitive.asDouble
        primitive.isString -> primitive.asString
        else -> null
    }
}
