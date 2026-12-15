package io.github.mohuddle.overhead.domain

import com.google.gson.JsonParseException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class HttpStatusException(
    val statusCode: Int,
    val retryAfterSeconds: Long? = null,
) : IOException("HTTP $statusCode")

fun friendlyNetworkError(error: Throwable): String {
    return when (error) {
        is HttpStatusException -> when (error.statusCode) {
            429 -> "rate limited (HTTP 429)"
            else -> "HTTP ${error.statusCode}"
        }
        is SocketTimeoutException -> "timed out"
        is UnknownHostException -> "offline or DNS failed"
        is SSLException -> "TLS error"
        is JsonParseException, is IllegalStateException -> "invalid response"
        is IllegalArgumentException -> "invalid request"
        is IOException -> "network error"
        else -> "request failed"
    }
}
