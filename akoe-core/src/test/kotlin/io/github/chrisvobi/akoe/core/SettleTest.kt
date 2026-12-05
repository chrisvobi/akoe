package io.github.chrisvobi.akoe.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SettleTest {

    private val clock = FakeClock()
    private val driver = FakeDriverClient()
    private val config = AkoeConfig()
    private var pumps = 0
    private val schedule = mutableListOf<Pair<Long, (Long) -> JournalEvent>>()

    init {
        driver.onEvents = {
            val due = schedule.filter { (at, _) -> at <= clock.now }
            schedule -= due.toSet()
            due.forEach { (_, event) -> driver.record(event) }
        }
    }

    private fun at(ms: Long, event: (Long) -> JournalEvent) {
        schedule += ms to event
    }

    private fun focusAt(ms: Long, identity: Int) {
        at(ms) { JournalEvent.Focused(it, ms, node(identity)) }
        driver.onGesture = { driver.focused = node(identity) }
    }

    private fun speechAt(ms: Long, text: String) = at(ms) { JournalEvent.Speech(it, ms, text, "talkback_1") }

    private fun swipe(expectFocusChange: Boolean = true) = driver.step(config, { pumps++ }, expectFocusChange, clock) {
        driver.swipe(SwipeDirection.RIGHT, config.swipeMs)
    }

    @Test
    fun aFocusMoveSettlesAfterTheQuietWindow() {
        driver.focused = node(1)
        focusAt(0, 2)
        speechAt(0, "Item 2")

        val result = swipe()

        assertTrue(result.moved)
        assertFalse(result.timedOut)
        assertEquals(node(2), result.focused)
        assertEquals(listOf("Item 2"), result.speech)
        assertEquals(config.quietMs, clock.now)
    }

    @Test
    fun noFocusMoveWaitsUntilTheTimeout() {
        driver.focused = node(1)

        val result = swipe()

        assertFalse(result.moved)
        assertTrue(result.timedOut)
        assertEquals(node(1), result.focused)
        assertEquals(config.stepTimeoutMs, clock.now)
    }

    @Test
    fun lateSpeechExtendsTheQuietWindowAndIsKept() {
        focusAt(100, 2)
        speechAt(100, "Item 2")
        speechAt(500, "Double-tap to activate")

        val result = swipe()

        assertEquals(listOf("Item 2", "Double-tap to activate"), result.speech)
        assertEquals(500 + config.quietMs, clock.now)
    }

    @Test
    fun eventsDuringTheQuietWindowRestartIt() {
        focusAt(0, 2)
        at(300) { JournalEvent.Other(it, 300, "scrolled") }

        val result = swipe()

        assertFalse(result.timedOut)
        assertEquals(300 + config.quietMs, clock.now)
    }

    @Test
    fun aStreamThatNeverGoesQuietTimesOutWithWhatItSaw() {
        focusAt(0, 2)
        for (ms in 100L..config.stepTimeoutMs step 100) at(ms) { JournalEvent.Other(it, ms, "scrolled") }

        val result = swipe()

        assertTrue(result.moved)
        assertTrue(result.timedOut)
    }

    @Test
    fun aLateFocusEventForThePreviousNodeIsNotAMove() {
        driver.focused = node(1)
        at(0) { JournalEvent.Focused(it, 0, node(1)) }

        val result = swipe()

        assertFalse(result.moved)
        assertTrue(result.timedOut)
    }

    @Test
    fun focusThatLeavesAndReturnsWithinOneStepIsNotAMove() {
        driver.focused = node(1)
        focusAt(0, 2)
        at(100) { JournalEvent.Focused(it, 100, node(1)) }
        driver.onGesture = { driver.focused = node(1) }

        val result = swipe()

        assertFalse(result.moved)
        assertEquals(node(1), result.focused)
    }

    @Test
    fun focusThatAppearsAndIsClearedAgainIsStillAMove() {
        focusAt(0, 2)
        driver.onGesture = { driver.focused = null }

        assertTrue(swipe().moved)
    }

    @Test
    fun withoutAnExpectedMoveAnyEffectSettles() {
        driver.focused = node(1)
        at(100) { JournalEvent.Clicked(it, 100, node(1)) }

        val result = driver.step(config, { pumps++ }, expectFocusChange = false, clock) { driver.doubleTap() }

        assertFalse(result.moved)
        assertFalse(result.timedOut)
        assertEquals(100 + config.quietMs, clock.now)
    }

    @Test
    fun aLateFocusEventForThePreviousNodeIsNotAnEffect() {
        driver.focused = node(1)
        at(0) { JournalEvent.Focused(it, 0, node(1)) }

        val result = driver.step(config, { pumps++ }, expectFocusChange = false, clock) { driver.doubleTap() }

        assertTrue(result.timedOut)
    }

    @Test
    fun theGestureAloneIsNotAnEffect() {
        val result = swipe(expectFocusChange = false)

        assertTrue(result.timedOut)
    }

    @Test
    fun readsContinueFromTheLastCursorAndPumpWhileWaiting() {
        focusAt(200, 2)

        swipe()

        assertEquals(listOf(0L, 2L, 2L, 3L), driver.reads.take(4))
        assertEquals(driver.reads.size - 1, pumps)
    }

    @Test
    fun configRejectsTimingsTheDriverOrTheSettleLoopCannotUse() {
        assertThrows(IllegalArgumentException::class.java) { AkoeConfig(quietMs = 500, stepTimeoutMs = 400) }
        assertThrows(IllegalArgumentException::class.java) { AkoeConfig(quietMs = 0) }
        assertThrows(IllegalArgumentException::class.java) { AkoeConfig(swipeMs = 0) }
        assertThrows(IllegalArgumentException::class.java) { AkoeConfig(swipeMs = 10_001) }
        AkoeConfig(swipeMs = 10_000, stepTimeoutMs = 20_000)
    }

    @Test
    fun waitForQuietReturnsOnceTheJournalHasBeenQuietForQuietMs() {
        var busy = 0
        val busyThreeTimes = FramePump {
            if (++busy <= 3) driver.record { seq -> JournalEvent.Other(seq, 0, "window") }
        }

        driver.waitForQuiet(config, busyThreeTimes, clock)

        assertEquals(3 * 100L + config.quietMs, clock.now)
    }

    @Test
    fun waitForQuietGivesUpAfterTheStepTimeoutOnABusyScreen() {
        driver.waitForQuiet(config, { driver.record { seq -> JournalEvent.Other(seq, 0, "window") } }, clock)

        assertEquals(config.stepTimeoutMs, clock.now)
    }

    @Test
    fun settledFocusWaitsUntilFocusStaysOnOneNode() {
        var pumps = 0
        val polls = focusSequence(null, null, node(1), node(2))

        assertEquals(SettledFocus(node(2), true), polls.settledFocus(AkoeConfig(), { pumps++ }, "app", clock))
        assertTrue(clock.now >= AkoeConfig().quietMs)
        assertTrue(pumps > 0)
    }

    @Test
    fun settledFocusReturnsTheLatestSnapshotOfTheSettledNode() {
        val unreadable = node(1).copy(isCompose = true)
        val readable = unreadable.copy(composeId = 7)
        val polls = focusSequence(*Array(8) { unreadable }, readable)

        assertEquals(SettledFocus(readable, true), polls.settledFocus(AkoeConfig(), {}, "app", clock))
        assertEquals(800L, clock.now)
    }

    private fun focusSequence(vararg nodes: FocusedNode?): DriverClient {
        val left = nodes.toMutableList()
        val last = nodes.last()
        return object : DriverClient by driver {
            override fun focused() = if (left.isEmpty()) last else left.removeAt(0)
        }
    }

    @Test
    fun settledFocusIsNullWhenNothingGetsFocusInTime() {
        assertEquals(SettledFocus(null, false), driver.settledFocus(AkoeConfig(), {}, "app", clock))
        assertTrue(clock.now >= AkoeConfig().stepTimeoutMs)
    }

    @Test
    fun settledFocusSaysWhenFocusKeptMovingUntilTheTimeout() {
        val polls = focusSequence(*Array(40) { node(it % 2 + 1) })

        val focus = polls.settledFocus(AkoeConfig(), {}, "app", clock)

        assertFalse(focus.settled)
        assertTrue(focus.node in listOf(node(1), node(2)))
    }

    @Test
    fun settledFocusInAnotherAppIsAnEnvironmentError() {
        driver.focused = node(1, packageName = "other")

        assertThrows(AkoeEnvironmentError::class.java) { driver.settledFocus(AkoeConfig(), {}, "app", clock) }
    }

    @Test
    fun settledFocusInTheKeyboardIsNotAnEnvironmentError() {
        val key = node(1, packageName = "keyboard").copy(isKeyboard = true)
        driver.focused = key

        assertEquals(SettledFocus(key, true), driver.settledFocus(AkoeConfig(), {}, "app", clock))
    }
}
