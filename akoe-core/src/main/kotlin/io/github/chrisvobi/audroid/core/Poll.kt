package io.github.chrisvobi.audroid.core

private const val POLL_INTERVAL_MS = 100L

internal fun waitUntil(timeoutMs: Long, condition: () -> Boolean): Boolean {
    val deadline = System.nanoTime() + timeoutMs * 1_000_000
    while (!condition()) {
        if (System.nanoTime() >= deadline) return false
        Thread.sleep(POLL_INTERVAL_MS)
    }
    return true
}
