package io.github.mohuddle.overhead.sky

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

private const val CONNECT_TIMEOUT_MS = 8_000
private const val READ_TIMEOUT_MS = 8_000
/** Cap feed/geocode bodies so a runaway response cannot OOM the watch process. */
private const val MAX_BODY_BYTES = 1_500_000

fun httpGet(url: String, userAgent: String, redirectDepth: Int = 0): String {
    require(url.startsWith("https://")) { "HTTPS required" }
    require(redirectDepth < 5) { "too many redirects" }
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        setRequestProperty("User-Agent", userAgent)
        setRequestProperty("Accept", "application/json")
        setRequestProperty("Accept-Encoding", "gzip")
        connectTimeout = CONNECT_TIMEOUT_MS
        readTimeout = READ_TIMEOUT_MS
        instanceFollowRedirects = false
        useCaches = true
    }
    try {
        val code = connection.responseCode
        // Manual redirect so we never follow http:// after an https:// start.
        if (code in 300..399) {
            val next = connection.getHeaderField("Location")
                ?: error("HTTP $code without Location")
            require(next.startsWith("https://")) { "HTTPS redirect required" }
            connection.disconnect()
            return httpGet(next, userAgent, redirectDepth + 1)
        }
        val raw = if (code in 200..299) connection.inputStream else connection.errorStream
        val encoding = connection.contentEncoding.orEmpty().lowercase()
        val stream = when {
            raw == null -> null
            encoding.contains("gzip") -> GZIPInputStream(raw)
            else -> raw
        }
        val body = stream?.use { it.readBounded(MAX_BODY_BYTES) }.orEmpty()
        if (code !in 200..299) error("HTTP $code")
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
        if (total > maxBytes) error("response exceeds ${maxBytes} bytes")
        out.write(buffer, 0, read)
    }
    return out.toString(Charsets.UTF_8.name())
}
