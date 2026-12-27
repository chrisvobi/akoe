package io.github.chrisvobi.akoe.core

internal const val MAX_SWIPE_MS = 10_000L

/**
 * How Akoe times its TalkBack gestures and waits. After each gesture Akoe waits until TalkBack has said a node and
 * its usage hint, or nothing new has happened for [quietMs]. A swipe TalkBack does not react to at all ends after 2 s,
 * because TalkBack can stay silent well over a second before it scrolls; sooner if [stepTimeoutMs] is short, but never
 * before [quietMs]. No step waits longer than [stepTimeoutMs] for focus to move, and as long again for TalkBack to
 * speak once it has. [swipeMs] is the length of one swipe gesture.
 * The defaults suit an emulator; raise them for slow devices.
 */
class AkoeConfig(val swipeMs: Long = 200, val quietMs: Long = 700, val stepTimeoutMs: Long = 3_000) {
    init {
        require(swipeMs in 1..MAX_SWIPE_MS) { "swipeMs must be between 1 and $MAX_SWIPE_MS, was $swipeMs" }
        require(quietMs > 0) { "quietMs must be positive, was $quietMs" }
        require(stepTimeoutMs > quietMs) { "stepTimeoutMs ($stepTimeoutMs) must be longer than quietMs ($quietMs)" }
    }
}
