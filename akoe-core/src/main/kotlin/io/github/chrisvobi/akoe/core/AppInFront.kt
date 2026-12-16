package io.github.chrisvobi.akoe.core

internal fun awaitAppInFront(appPackage: String, timeoutMs: Long, clock: Clock, focusedPackage: () -> String?) {
    var focused: String? = null
    if (!waitUntil(timeoutMs, clock) { focusedPackage().also { focused = it } == appPackage }) {
        val window = focused?.let { "a window of $it" } ?: "no readable window"
        throw AkoeEnvironmentError(
            "$appPackage is not in front: $window has input focus, so TalkBack would not read the app. Close what " +
                "covers it, such as a system dialog or TalkBack's tutorial. (waited $timeoutMs ms)",
        )
    }
}
