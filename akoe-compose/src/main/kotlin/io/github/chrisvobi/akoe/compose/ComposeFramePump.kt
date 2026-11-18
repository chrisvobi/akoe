package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.MainTestClock
import io.github.chrisvobi.akoe.core.FramePump
import java.util.concurrent.TimeUnit

private const val MAX_ADVANCE_MS = 1_000L

// Why: the test clock only moves inside waitForIdle, and TalkBack's real-time scroll timeout gives up on a frozen
// LazyColumn; waitForIdle can block forever on a busy screen, so advance by the real time that passed instead.
internal class ComposeFramePump(
    private val clock: MainTestClock,
    private val nowMs: () -> Long = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
) : FramePump {
    private var last = nowMs()

    override fun pump() {
        val now = nowMs()
        clock.advanceTimeBy((now - last).coerceIn(1, MAX_ADVANCE_MS))
        last = now
    }
}
