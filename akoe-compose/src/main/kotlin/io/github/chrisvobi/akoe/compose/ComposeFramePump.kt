package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.MainTestClock
import io.github.chrisvobi.akoe.core.FramePump
import java.util.concurrent.TimeUnit

private const val MAX_ADVANCE_MS = 1_000L

// Why: TalkBack's scroll times out on a frozen test clock, and waitForIdle can block forever on a busy screen.
internal class ComposeFramePump(
    private val clock: MainTestClock,
    private val nowMs: () -> Long = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
) : FramePump {
    private var last = nowMs()

    override fun pump() {
        val now = nowMs()
        clock.advanceTimeBy((now - last).coerceIn(1, MAX_ADVANCE_MS), ignoreFrameDuration = true)
        last = now
    }
}
