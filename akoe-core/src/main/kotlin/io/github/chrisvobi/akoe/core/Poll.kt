package io.github.chrisvobi.akoe.core

import android.os.SystemClock

private const val POLL_INTERVAL_MS = 100L

/** The clock Akoe's waits run on, in ms. On a device it is `SystemClock.elapsedRealtime()`, like journal times. */
@InternalAkoeApi
interface Clock {
    /** Now, in ms. */
    fun nowMs(): Long

    /** Waits [ms]. */
    fun sleep(ms: Long)
}

// Why: the driver stamps journal events with elapsedRealtime, so quiet windows can start at an event's own time.
internal object MonotonicClock : Clock {
    override fun nowMs(): Long = SystemClock.elapsedRealtime()

    override fun sleep(ms: Long) = Thread.sleep(ms)
}

internal fun waitUntil(timeoutMs: Long, clock: Clock, condition: () -> Boolean): Boolean {
    val deadline = clock.nowMs() + timeoutMs
    while (!condition()) {
        if (clock.nowMs() >= deadline) return false
        clock.sleep(POLL_INTERVAL_MS)
    }
    return true
}
