package io.github.chrisvobi.akoe.core

import java.util.concurrent.TimeUnit

private const val POLL_INTERVAL_MS = 100L

internal interface Clock {
    fun nowMs(): Long

    fun sleep(ms: Long)
}

internal object MonotonicClock : Clock {
    override fun nowMs(): Long = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())

    override fun sleep(ms: Long) = Thread.sleep(ms)
}

internal fun waitUntil(timeoutMs: Long, clock: Clock = MonotonicClock, condition: () -> Boolean): Boolean {
    val deadline = clock.nowMs() + timeoutMs
    while (!condition()) {
        if (clock.nowMs() >= deadline) return false
        clock.sleep(POLL_INTERVAL_MS)
    }
    return true
}
