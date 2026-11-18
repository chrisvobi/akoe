package io.github.chrisvobi.akoe.core

private const val MAX_SWIPE_MS = 10_000L

/**
 * How Akoe times its TalkBack gestures and waits. After each gesture Akoe waits until nothing new has
 * happened for [quietMs], or at most [stepTimeoutMs]. [swipeMs] is the length of one swipe gesture.
 * The defaults suit an emulator; raise them for slow devices.
 */
data class AkoeConfig(val swipeMs: Long = 200, val quietMs: Long = 500, val stepTimeoutMs: Long = 3_000) {
    init {
        require(swipeMs in 1..MAX_SWIPE_MS) { "swipeMs must be between 1 and $MAX_SWIPE_MS, was $swipeMs" }
        require(quietMs > 0) { "quietMs must be positive, was $quietMs" }
        require(stepTimeoutMs > quietMs) { "stepTimeoutMs ($stepTimeoutMs) must be longer than quietMs ($quietMs)" }
    }
}
