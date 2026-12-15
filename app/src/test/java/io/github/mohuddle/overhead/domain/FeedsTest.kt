package io.github.mohuddle.overhead.domain

import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedsTest {
    @Test fun feedUrlsRoundOutboundCoordsToTwoDecimals() {
        assertEquals(
            listOf(
                FeedEndpoint("adsb.fi", "https://opendata.adsb.fi/api/v3/lat/34.02/lon/-118.49/dist/25"),
                FeedEndpoint("adsb.lol", "https://api.adsb.lol/v2/lat/34.02/lon/-118.49/dist/25"),
                FeedEndpoint(
                    "opensky",
                    "https://opensky-network.org/api/states/all?lamin=33.60&lomin=-118.99&lamax=34.44&lomax=-117.99",
                ),
            ),
            feedUrls(34.0195, -118.4912),
        )
    }

    @Test fun fallbackUsesOpenskyWhenPrimaryErrors() {
        val agents = mutableListOf<String>()
        val choice = fetchWith(
            get = { url, agent ->
                agents += agent
                when {
                    "opendata.adsb.fi" in url -> throw SocketTimeoutException("timeout")
                    "adsb.lol" in url -> """{"ac":[]}"""
                    else -> """{"states":[["a5d28c","UAL2373 ","United States",0,0,-118.49,34.02,1280.16,false,148.0,270.0]]}"""
                }
            },
            lat = 34.0195,
            lon = -118.4912,
            rings = listOf(1, 5, 10),
        )
        assertEquals(listOf(USER_AGENT, USER_AGENT, USER_AGENT), agents)
        assertTrue(choice.replace)
        assertEquals("opensky", choice.provider)
        assertEquals("", choice.error)
        assertEquals(listOf("a5d28c"), choice.aircraft.map { it.hex })
    }

    @Test fun bothPrimaryEmptySkipsOpensky() {
        val urls = mutableListOf<String>()
        val choice = fetchWith(
            get = { url, _ ->
                urls += url
                """{"ac":[]}"""
            },
            lat = 34.0195,
            lon = -118.4912,
            rings = listOf(1, 5, 10),
        )
        assertTrue(choice.replace)
        assertEquals("adsb.lol", choice.provider)
        assertEquals(emptyList<Aircraft>(), choice.aircraft)
        assertFalse(urls.any { "opensky" in it })
    }

    @Test fun allFeedsFailedUsesFriendlyErrorWithoutLeakingUrls() {
        val choice = fetchWith(
            get = { url, _ -> throw IOException("failed connecting to $url") },
            lat = 34.0195,
            lon = -118.4912,
            rings = listOf(1, 5, 10),
        )
        assertEquals(false, choice.replace)
        assertEquals(
            "ADS-B feeds failed (adsb.fi: network error; adsb.lol: network error; opensky: network error)",
            choice.error,
        )
        assertFalse(choice.error.contains("34.02"))
        assertEquals("", choice.provider)
    }

    @Test fun rateLimitPropagatesRetryAfterAndMalformedJsonIsFriendly() {
        val choice = fetchWith(
            get = { url, _ ->
                when {
                    "opendata.adsb.fi" in url -> "<html>not json</html>"
                    "adsb.lol" in url -> throw HttpStatusException(429, retryAfterSeconds = 90L)
                    else -> "[]"
                }
            },
            lat = 34.0195,
            lon = -118.4912,
            rings = listOf(1, 5, 10),
        )
        assertFalse(choice.replace)
        assertEquals(90L, choice.retryAfterSeconds)
        assertEquals(
            "ADS-B feeds failed (adsb.fi: invalid response; adsb.lol: rate limited (HTTP 429); opensky: invalid response)",
            choice.error,
        )
    }
}
