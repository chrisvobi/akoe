package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.MainTestClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposeFramePumpTest {

    private val advanced = mutableListOf<Long>()
    private var now = 0L

    private val clock = object : MainTestClock {
        override val currentTime = 0L
        override var autoAdvance = true

        override fun advanceTimeByFrame() = Unit

        override fun advanceTimeBy(milliseconds: Long, ignoreFrameDuration: Boolean) {
            assertTrue(ignoreFrameDuration)
            advanced += milliseconds
        }

        override fun advanceTimeUntil(timeoutMillis: Long, condition: () -> Boolean) = Unit
    }

    private val pump = ComposeFramePump(clock) { now }

    @Test
    fun advancesTheTestClockByTheRealTimeSinceTheLastPump() {
        now = 120
        pump.pump()
        now = 220
        pump.pump()

        assertEquals(listOf(120L, 100L), advanced)
    }

    @Test
    fun advancesAtLeastOneMillisecondAndAtMostOneSecond() {
        pump.pump()
        now = 60_000
        pump.pump()

        assertEquals(listOf(1L, 1_000L), advanced)
    }
}
