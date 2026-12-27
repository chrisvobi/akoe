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

    private fun speechAt(ms: Long, text: String, utterance: String = "talkback_1") =
        at(ms) { JournalEvent.Speech(it, ms, text, utterance) }

    private fun swipe() = driver.step(config, { pumps++ }, activation = false, clock) {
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
    fun aSwipeTalkBackIgnoresEndsSilentAfterTheReactionWait() {
        driver.focused = node(1)

        val result = swipe()

        assertFalse(result.moved)
        assertFalse(result.timedOut)
        assertEquals(node(1), result.focused)
        assertEquals(NO_REACTION_MS, clock.now)
    }

    @Test
    fun aQuietTimeLongerThanTheReactionWaitWins() {
        driver.focused = node(1)

        driver.step(AkoeConfig(quietMs = 2_500), {}, activation = false, clock) {
            driver.swipe(SwipeDirection.RIGHT, config.swipeMs)
        }

        assertEquals(2_500L, clock.now)
    }

    @Test
    fun aSilentSwipeWithALateHintEndsBeforeAShortStepTimeout() {
        driver.focused = node(1)
        speechAt(200, "Double-tap to activate")

        val result = driver.step(AkoeConfig(stepTimeoutMs = 1_500), {}, activation = false, clock) {
            driver.swipe(SwipeDirection.RIGHT, config.swipeMs)
        }

        assertFalse(result.timedOut)
        assertEquals(900L, clock.now)
    }

    @Test
    fun aFocusMoveAfterASlowSilentScrollBelongsToItsOwnStep() {
        driver.focused = node(1)
        at(1_400) {
            driver.focused = node(2)
            JournalEvent.Focused(it, 1_400, node(2))
        }
        speechAt(1_400, "Item 2")

        val result = swipe()

        assertTrue(result.moved)
        assertFalse(result.timedOut)
        assertEquals(node(2), result.focused)
        assertEquals(listOf("Item 2"), result.speech)
    }

    @Test
    fun speechAloneDoesNotMakeAPauseBusy() {
        driver.focused = node(1)
        speechAt(100, "Double-tap to activate", "talkback_2")

        val result = swipe()

        assertFalse(result.timedOut)
        assertEquals(listOf("Double-tap to activate"), result.speech)
        assertEquals(NO_REACTION_MS, clock.now)
    }

    @Test
    fun aScreenThatKeepsSpeakingDoesNotTimeOutAPause() {
        for (interval in listOf(800L, 1_000L, 1_500L, 1_800L)) {
            clock.now = 0
            schedule.clear()
            driver.focused = node(1)
            for (ms in interval..config.stepTimeoutMs step interval) speechAt(ms, "Timer", "talkback_$ms")

            val result = swipe()

            assertFalse("every $interval ms", result.moved)
            assertFalse("every $interval ms", result.timedOut)
        }
    }

    @Test
    fun activityWithoutAMoveWaitsForTheMoveUntilTheTimeout() {
        driver.focused = node(1)
        at(100) { JournalEvent.Other(it, 100, "scrolled") }

        val result = swipe()

        assertFalse(result.moved)
        assertTrue(result.timedOut)
        assertEquals(config.stepTimeoutMs, clock.now)
    }

    @Test
    fun aKeyboardThatOpensDuringTheEdgePauseDoesNotTimeItOut() {
        driver.focused = node(1)
        speechAt(196, "Error: Invalid input", "talkback_101")
        at(271) { JournalEvent.Other(it, 271, "windows-changed") }
        at(290) { JournalEvent.Other(it, 290, "window-state-changed") }
        speechAt(1_076, "Showing English (US) (QWERTY)", "talkback_102")

        val result = swipe()

        assertFalse(result.moved)
        assertFalse(result.timedOut)
        assertEquals(NO_REACTION_MS, clock.now)
    }

    @Test
    fun aMoveJustAsTheReactionWaitEndsKeepsItsSpeech() {
        driver.read = { node(if (clock.now >= NO_REACTION_MS) 2 else 1) }
        at(NO_REACTION_MS + 50) { JournalEvent.Focused(it, NO_REACTION_MS + 50, node(2)) }
        speechAt(NO_REACTION_MS + 60, "Seed article 9")

        val result = swipe()

        assertTrue(result.moved)
        assertFalse(result.timedOut)
        assertEquals(listOf("Seed article 9"), result.speech)
    }

    @Test
    fun aMoveJustBeforeTheStepTimeoutKeepsItsSpeech() {
        driver.focused = node(1)
        at(132) { JournalEvent.Other(it, 132, "scrolled") }
        focusAt(2_900, 2)
        speechAt(3_050, "Seed article 9")
        speechAt(3_500, "Double-tap to activate", "talkback_2")

        val result = swipe()

        assertFalse(result.timedOut)
        assertEquals(listOf("Seed article 9", "Double-tap to activate"), result.speech)
        assertEquals(3_500L, clock.now)
    }

    @Test
    fun aMoveTalkBackSpeaksLateKeepsItsSpeech() {
        driver.focused = node(1)
        at(942) { JournalEvent.FocusCleared(it, 942) }
        focusAt(1_023, 2)
        speechAt(3_865, "Notes")

        val result = swipe()

        assertEquals(listOf("Notes"), result.speech)
    }

    @Test
    fun aMoveTalkBackSaysNothingAboutEndsAStepTimeoutAfterIt() {
        driver.focused = node(1)
        focusAt(500, 2)

        val result = swipe()

        assertTrue(result.moved)
        assertTrue(result.timedOut)
        assertEquals(500 + config.stepTimeoutMs, clock.now)
    }

    @Test
    fun theUsageHintEndsTheStepWithoutTheQuietWindow() {
        focusAt(100, 2)
        speechAt(100, "Item 2")
        speechAt(150, "Button")
        speechAt(600, "Double-tap to activate", "talkback_2")

        val result = swipe()

        assertEquals(listOf("Item 2", "Button", "Double-tap to activate"), result.speech)
        assertEquals(600L, clock.now)
    }

    @Test
    fun aDoubleTapWaitsForTheQuietWindowEvenAfterTwoUtterances() {
        driver.focused = node(1)
        focusAt(100, 2)
        speechAt(100, "Delete it?")
        speechAt(300, "Cancel", "talkback_2")

        driver.step(config, { pumps++ }, activation = true, clock) { driver.doubleTap() }

        assertEquals(300 + config.quietMs, clock.now)
    }

    @Test
    fun aDoubleTapOnAClickableNodeWaitsForTheClickEvenAfterALateHint() {
        driver.focused = node(1).copy(isClickable = true)
        speechAt(850, "Double-tap to activate")
        at(2_000) { JournalEvent.Clicked(it, 2_000, node(1)) }

        val result = driver.step(config, { pumps++ }, activation = true, clock) { driver.doubleTap() }

        assertTrue(result.events.last() is JournalEvent.Clicked)
        assertEquals(2_000 + config.quietMs, clock.now)
    }

    @Test
    fun aHintTheDoubleTapCutsOffDoesNotEndTheWaitForTheClick() {
        driver.focused = node(1).copy(isClickable = true)
        speechAt(100, "Double-tap to activate")
        at(150) { JournalEvent.SpeechStopped(it, 150) }
        at(2_000) { JournalEvent.Clicked(it, 2_000, node(1)) }

        val result = driver.step(config, { pumps++ }, activation = true, clock) { driver.doubleTap() }

        assertTrue(result.events.last() is JournalEvent.Clicked)
    }

    @Test
    fun withoutAHintTheStepEndsAfterTheQuietWindow() {
        focusAt(100, 2)
        speechAt(100, "Item 2")

        swipe()

        assertEquals(100 + config.quietMs, clock.now)
    }

    @Test
    fun speechBeforeTheGestureEndsBelongsToTheStopBefore() {
        focusAt(100, 2)
        driver.onGesture = {
            driver.record { seq -> JournalEvent.Speech(seq, 0, "Double-tap to activate", "talkback_0") }
            driver.focused = node(2)
        }
        speechAt(100, "Item 2")

        val result = swipe()

        assertEquals(listOf("Item 2"), result.speech)
        assertEquals(100 + config.quietMs, clock.now)
    }

    @Test
    fun speechJournaledJustBeforeTheFocusEventIsKept() {
        speechAt(100, "Item 2")
        focusAt(100, 2)
        speechAt(600, "Double-tap to activate", "talkback_2")

        val result = swipe()

        assertEquals(listOf("Item 2", "Double-tap to activate"), result.speech)
        assertEquals(600L, clock.now)
    }

    @Test
    fun eventsDuringTheQuietWindowRestartIt() {
        focusAt(0, 2)
        speechAt(0, "Item 2")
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
        assertFalse(result.timedOut)
        assertEquals(NO_REACTION_MS, clock.now)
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

        val result = driver.step(config, { pumps++ }, activation = true, clock) { driver.doubleTap() }

        assertFalse(result.moved)
        assertFalse(result.timedOut)
        assertEquals(100 + config.quietMs, clock.now)
    }

    @Test
    fun withoutAnExpectedMoveNoEffectEndsAfterTheQuietWindow() {
        val result = driver.step(config, { pumps++ }, activation = true, clock) { driver.doubleTap() }

        assertFalse(result.timedOut)
        assertEquals(config.quietMs, clock.now)
    }

    @Test
    fun readsContinueFromTheLastCursorAndPumpWhileWaiting() {
        focusAt(200, 2)
        speechAt(200, "Item 2")

        swipe()

        assertEquals(listOf(0L, 2L, 2L, 4L), driver.reads.take(4))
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

    private fun window() = driver.record { seq -> JournalEvent.Other(seq, clock.now, "window") }

    @Test
    fun waitForQuietReturnsAtOnceWhenTheNewestEventIsOlderThanQuietMs() {
        window()
        clock.now = config.quietMs

        driver.waitForQuiet(config, { pumps++ }, clock)

        assertEquals(config.quietMs, clock.now)
        assertEquals(0, pumps)
    }

    @Test
    fun waitForQuietReturnsOnceTheJournalHasBeenQuietForQuietMs() {
        window()
        var busy = 0

        driver.waitForQuiet(config, { if (++busy <= 3) window() }, clock)

        assertEquals(2 * 100L + config.quietMs, clock.now)
    }

    @Test
    fun waitForQuietReturnsAtOnceOnAnEmptyJournal() {
        driver.waitForQuiet(config, { pumps++ }, clock)

        assertEquals(0L, clock.now)
    }

    @Test
    fun waitForQuietWaitsAFullWindowWhenTheNewestEventIsHidden() {
        window()
        clock.now = config.quietMs
        val foreign = object : DriverClient by driver {
            override fun events(afterSeq: Long) = Events(emptyList(), maxOf(afterSeq, lastSeq()))
        }

        foreign.waitForQuiet(config, { pumps++ }, clock)

        assertEquals(2 * config.quietMs, clock.now)
    }

    @Test
    fun waitForQuietGivesUpAfterTheStepTimeoutOnABusyScreen() {
        window()
        driver.waitForQuiet(config, { window() }, clock)

        assertEquals(config.stepTimeoutMs, clock.now)
    }

    @Test
    fun waitForQuietCountsItsTimeoutFromTheCallNotFromTheNewestEvent() {
        window()
        clock.now = 10_000
        driver.onEvents = { if (it.reads.size == 2) window() }

        driver.waitForQuiet(config, { pumps++ }, clock)

        assertEquals(10_000 + config.quietMs, clock.now)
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
        driver.read = { if (left.isEmpty()) last else left.removeAt(0) }
        return driver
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
