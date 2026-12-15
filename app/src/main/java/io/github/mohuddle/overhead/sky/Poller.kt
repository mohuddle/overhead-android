package io.github.mohuddle.overhead.sky

import io.github.mohuddle.overhead.domain.AlertEvent
import io.github.mohuddle.overhead.domain.FeedChoice
import io.github.mohuddle.overhead.domain.POLL_INTERVAL_MS
import io.github.mohuddle.overhead.domain.Place
import io.github.mohuddle.overhead.domain.alertable
import io.github.mohuddle.overhead.domain.newAlerts
import io.github.mohuddle.overhead.domain.selectToast

private const val MAX_BACKOFF_SHIFT = 3
private const val MIN_RETRY_AFTER_SEC = 5L
private const val MAX_RETRY_AFTER_SEC = 600L

data class PollResult(
    val sky: SkyState,
    val alerted: Map<String, List<Int>>,
    val toast: AlertEvent?,
    val fetched: Boolean,
    val succeeded: Boolean = true,
    val retryAfterSeconds: Long? = null,
)

fun nextPollDelayMs(
    consecutiveFailures: Int,
    retryAfterSeconds: Long? = null,
    baseIntervalMs: Long = POLL_INTERVAL_MS,
): Long {
    val backoffMs = if (consecutiveFailures <= 0) {
        baseIntervalMs
    } else {
        val shift = minOf(consecutiveFailures, MAX_BACKOFF_SHIFT)
        baseIntervalMs shl shift
    }
    val retryMs = retryAfterSeconds?.coerceIn(MIN_RETRY_AFTER_SEC, MAX_RETRY_AFTER_SEC)?.times(1_000L)
    return if (retryMs != null) maxOf(backoffMs, retryMs) else backoffMs
}

fun poll(
    place: Place?,
    rings: List<Int>,
    notify: Boolean,
    alerted: Map<String, List<Int>>,
    sky: SkyState,
    secondsSinceLast: Double,
    nowEpochMs: Long,
    fetch: (Place, List<Int>) -> FeedChoice,
): PollResult {
    if (place == null) {
        return PollResult(sky, alerted, toast = null, fetched = false, succeeded = true)
    }
    val choice = fetch(place, rings)
    if (!choice.replace) {
        return PollResult(
            sky = sky.copy(provider = "", error = choice.error),
            alerted = alerted,
            toast = null,
            fetched = true,
            succeeded = false,
            retryAfterSeconds = choice.retryAfterSeconds,
        )
    }
    val next = sky.copy(
        aircraft = choice.aircraft,
        provider = choice.provider,
        error = "",
        updatedEpochMs = nowEpochMs,
        lastSuccessProvider = choice.provider,
        lastSuccessEpochMs = nowEpochMs,
    )
    val (events, memory) = newAlerts(alerted, choice.aircraft.filter(::alertable), rings)
    return PollResult(
        sky = next,
        alerted = memory,
        toast = selectToast(events, notify, secondsSinceLast),
        fetched = true,
        succeeded = true,
    )
}
