package io.github.mohuddle.overhead.sky

import io.github.mohuddle.overhead.domain.HttpStatusException
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.GZIPInputStream

private const val CONNECT_TIMEOUT_MS = 8_000
private const val READ_TIMEOUT_MS = 8_000
/** Cap feed/geocode bodies so a runaway response cannot OOM the watch process. */
internal const val MAX_BODY_BYTES = 1_500_000

val ALLOWED_API_HOSTS: Set<String> = setOf(
    "opendata.adsb.fi",
    "api.adsb.lol",
    "opensky-network.org",
    "nominatim.openstreetmap.org",
)

fun httpGet(url: String, userAgent: String, redirectDepth: Int = 0): String {
    return httpGetInternal(
        url = url,
        userAgent = userAgent,
        redirectDepth = redirectDepth,
        requireHttps = true,
        allowedHosts = ALLOWED_API_HOSTS,
    )
}

internal fun resolveRedirectUrl(
    currentUrl: String,
    location: String,
    requireHttps: Boolean = true,
    allowedHosts: Set<String> = ALLOWED_API_HOSTS,
): String {
    val base = URL(currentUrl)
    val resolved = URL(base, location.trim())
    if (requireHttps) {
        require(resolved.protocol.equals("https", ignoreCase = true)) { "HTTPS redirect required" }
    } else {
        val scheme = resolved.protocol.lowercase(Locale.US)
        require(scheme == "https" || scheme == "http") { "Unsupported redirect scheme" }
    }
    val baseHost = base.host.lowercase(Locale.US)
    val nextHost = resolved.host.lowercase(Locale.US)
    require(nextHost == baseHost || nextHost in allowedHosts) { "Redirect host not allowed" }
    return resolved.toString()
}

internal fun parseRetryAfterSeconds(header: String?, nowEpochSec: Long = System.currentTimeMillis() / 1000L): Long? {
    val raw = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    raw.toLongOrNull()?.let { seconds ->
        return seconds.coerceIn(1L, 3600L)
    }
    return runCatching {
        val targetEpochSec = ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond()
        (targetEpochSec - nowEpochSec).coerceIn(1L, 3600L)
    }.getOrNull()
}

internal fun httpGetInternal(
    url: String,
    userAgent: String,
    redirectDepth: Int = 0,
    requireHttps: Boolean = true,
    allowedHosts: Set<String> = ALLOWED_API_HOSTS,
): String {
    if (requireHttps) {
        require(url.startsWith("https://")) { "HTTPS required" }
    }
    require(redirectDepth < 5) { "too many redirects" }
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        setRequestProperty("User-Agent", userAgent)
        setRequestProperty("Accept", "application/json")
        setRequestProperty("Accept-Encoding", "gzip")
        connectTimeout = CONNECT_TIMEOUT_MS
        readTimeout = READ_TIMEOUT_MS
        instanceFollowRedirects = false
        useCaches = false
    }
    try {
        val code = connection.responseCode
        // Manual redirect so we resolve relative targets safely and never downgrade or leave the host allowlist.
        if (code in 300..399) {
            val location = connection.getHeaderField("Location")
                ?: throw HttpStatusException(code)
            val next = resolveRedirectUrl(url, location, requireHttps = requireHttps, allowedHosts = allowedHosts)
            connection.disconnect()
            return httpGetInternal(
                url = next,
                userAgent = userAgent,
                redirectDepth = redirectDepth + 1,
                requireHttps = requireHttps,
                allowedHosts = allowedHosts,
            )
        }
        val raw = if (code in 200..299) connection.inputStream else connection.errorStream
        val encoding = connection.contentEncoding.orEmpty().lowercase(Locale.US)
        val stream = when {
            raw == null -> null
            encoding.contains("gzip") -> GZIPInputStream(raw)
            else -> raw
        }
        val body = stream?.use { it.readBounded(MAX_BODY_BYTES) }.orEmpty()
        if (code !in 200..299) {
            val retryAfter = if (code == 429 || code == 503) {
                parseRetryAfterSeconds(connection.getHeaderField("Retry-After"))
            } else {
                null
            }
            throw HttpStatusException(code, retryAfter)
        }
        return body
    } finally {
        connection.disconnect()
    }
}

private fun InputStream.readBounded(maxBytes: Int): String {
    val out = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
    val buffer = ByteArray(8 * 1024)
    var total = 0
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        total += read
        if (total > maxBytes) error("response exceeds $maxBytes bytes")
        out.write(buffer, 0, read)
    }
    return out.toString(Charsets.UTF_8.name())
}
