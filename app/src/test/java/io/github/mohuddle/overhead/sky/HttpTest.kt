package io.github.mohuddle.overhead.sky

import io.github.mohuddle.overhead.domain.HttpStatusException
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpTest {
    @Test fun httpGetRequiresHttps() {
        assertThrows(IllegalArgumentException::class.java) {
            httpGet("http://opendata.adsb.fi/api/v3/lat/34.02/lon/-118.49/dist/25", "test-agent")
        }
    }

    @Test fun resolveRedirectHandlesRelativeSameHostAndAllowlist() {
        assertEquals(
            "https://opendata.adsb.fi/api/v4/next",
            resolveRedirectUrl("https://opendata.adsb.fi/api/v3/lat/34.02/lon/-118.49/dist/25", "/api/v4/next"),
        )
        assertEquals(
            "https://api.adsb.lol/v2/test",
            resolveRedirectUrl("https://opendata.adsb.fi/api/v3/test", "https://api.adsb.lol/v2/test"),
        )
    }

    @Test fun resolveRedirectRejectsDowngradeAndExternalHosts() {
        assertThrows(IllegalArgumentException::class.java) {
            resolveRedirectUrl("https://opendata.adsb.fi/api/v3/test", "http://opendata.adsb.fi/api/v3/test")
        }
        assertThrows(IllegalArgumentException::class.java) {
            resolveRedirectUrl("https://opendata.adsb.fi/api/v3/test", "https://evil.example.com/steal")
        }
        assertThrows(IllegalArgumentException::class.java) {
            resolveRedirectUrl("https://opendata.adsb.fi/api/v3/test", "https://127.0.0.1/internal")
        }
    }

    @Test fun parseRetryAfterHandlesSecondsDatesAndInvalid() {
        assertEquals(45L, parseRetryAfterSeconds("45"))
        assertEquals(3600L, parseRetryAfterSeconds("99999"))
        assertEquals(1L, parseRetryAfterSeconds("0"))
        assertEquals(120L, parseRetryAfterSeconds("Mon, 14 Dec 2026 00:02:00 GMT", nowEpochSec = 1797206400L))
        assertNull(parseRetryAfterSeconds("not-a-date"))
        assertNull(parseRetryAfterSeconds(null))
    }

    @Test fun loopbackServerRoundTripGzipRedirectRateLimitAndSizeCap() {
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val worker = thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use { client ->
                    val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                    val requestLine = reader.readLine() ?: return@use
                    while (true) {
                        val header = reader.readLine() ?: break
                        if (header.isEmpty()) break
                    }
                    val path = requestLine.split(" ").getOrNull(1).orEmpty()
                    val out = client.getOutputStream()
                    when (path) {
                        "/ok" -> writeHttp(out, "200 OK", emptyMap(), """{"ac":[]}""".toByteArray())
                        "/gzip" -> {
                            val gz = ByteArrayOutputStream().apply {
                                GZIPOutputStream(this).use { it.write("""{"ac":[{"hex":"a5d28c"}]}""".toByteArray()) }
                            }.toByteArray()
                            writeHttp(out, "200 OK", mapOf("Content-Encoding" to "gzip"), gz)
                        }
                        "/redir" -> writeHttp(out, "302 Found", mapOf("Location" to "/ok"), ByteArray(0))
                        "/loop" -> writeHttp(out, "302 Found", mapOf("Location" to "/loop"), ByteArray(0))
                        "/rate" -> writeHttp(out, "429 Too Many Requests", mapOf("Retry-After" to "45"), ByteArray(0))
                        "/huge" -> writeHttp(out, "200 OK", emptyMap(), ByteArray(MAX_BODY_BYTES + 1024) { 'a'.code.toByte() })
                        else -> writeHttp(out, "404 Not Found", emptyMap(), ByteArray(0))
                    }
                }
            }
        }
        try {
            val base = "http://127.0.0.1:${server.localPort}"

            assertEquals("""{"ac":[]}""", httpGetInternal("$base/ok", "test-agent", requireHttps = false))
            assertEquals("""{"ac":[{"hex":"a5d28c"}]}""", httpGetInternal("$base/gzip", "test-agent", requireHttps = false))
            assertEquals("""{"ac":[]}""", httpGetInternal("$base/redir", "test-agent", requireHttps = false))

            assertThrows(IllegalArgumentException::class.java) {
                httpGetInternal("$base/loop", "test-agent", requireHttps = false)
            }

            val rateError = assertThrows(HttpStatusException::class.java) {
                httpGetInternal("$base/rate", "test-agent", requireHttps = false)
            }
            assertEquals(429, rateError.statusCode)
            assertEquals(45L, rateError.retryAfterSeconds)

            val hugeError = assertThrows(IllegalStateException::class.java) {
                httpGetInternal("$base/huge", "test-agent", requireHttps = false)
            }
            assertTrue(hugeError.message.orEmpty().contains("exceeds"))
        } finally {
            server.close()
            worker.join(1_000)
        }
    }

    private fun writeHttp(
        out: java.io.OutputStream,
        status: String,
        headers: Map<String, String>,
        body: ByteArray,
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(status).append("\r\n")
        sb.append("Content-Length: ").append(body.size).append("\r\n")
        sb.append("Connection: close\r\n")
        for ((k, v) in headers) {
            sb.append(k).append(": ").append(v).append("\r\n")
        }
        sb.append("\r\n")
        out.write(sb.toString().toByteArray(Charsets.US_ASCII))
        if (body.isNotEmpty()) out.write(body)
        out.flush()
    }
}
