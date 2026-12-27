package io.github.chrisvobi.akoe.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivateTest {

    private val clock = FakeClock()
    private val driver = FakeDriverClient()
    private val config = AkoeConfig()
    private val session = AkoeSession(driver, config, {}, "app", {}, clock)

    private fun gestures() = driver.journal.filterIsInstance<JournalEvent.GestureStarted>().map { it.gesture }

    @Test
    fun activateDoesNotBlameTheAppForASlowDoubleTapTalkBackIgnored() {
        driver.focused = node(1)
        driver.gestureMs = 711

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.activate() }

        assertTrue(error.message, "The double tap took 711 ms instead of 200 ms" in error.message!!)
        assertEquals(listOf("double-tap"), gestures())
    }

    @Test
    fun activateAcceptsASlowDoubleTapThatClicked() {
        driver.focused = node(1).copy(isClickable = true)
        driver.gestureMs = 711
        driver.onGesture = { it.record { seq -> JournalEvent.Clicked(seq, 0, node(1)) } }

        session.activate()

        assertEquals(listOf("double-tap"), gestures())
    }

    @Test
    fun aSlowDoubleTapOnAClickableNodeWithoutAClickWasIgnored() {
        driver.focused = node(1).copy(isClickable = true)
        driver.gestureMs = 711
        driver.onGesture = { it.record { seq -> JournalEvent.Other(seq, 0, "scrolled") } }

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.activate() }

        assertTrue(error.message, "The double tap took 711 ms instead of 200 ms" in error.message!!)
    }

    @Test
    fun activateRefusesWhenALateSwipeMovedFocusPastTheLastStop() {
        driver.focused = node(1)
        driver.onGesture = {
            it.focused = node(2)
            it.record { seq -> JournalEvent.Focused(seq, 0, node(2)) }
            it.record { seq -> JournalEvent.Speech(seq, 0, "Tasks", "u") }
        }
        session.navigateTo { it.says("Tasks") }
        driver.focused = node(3)

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.activate() }

        assertTrue(error.message, "tag-2" in error.message!! && "tag-3" in error.message!!)
        assertEquals(listOf("swipe-right"), gestures())
    }

    @Test
    fun activateAcceptsANodeFocusOnTagFoundFocusedAlready() {
        driver.focused = node(1)
        session.navigateNext()
        driver.focused = node(2)

        session.focusOnTag("tag-2")
        session.activate()

        assertEquals(listOf("swipe-right", "double-tap"), gestures())
    }

    @Test
    fun activateFailsWhenOnlyALateHintFollowsTheDoubleTap() {
        driver.focused = node(1).copy(isClickable = true)
        driver.onGesture = {
            it.record { seq -> JournalEvent.Speech(seq, 0, "Double-tap to activate", "u") }
            it.record { seq -> JournalEvent.SpeechStopped(seq, 0) }
        }

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.activate() }

        assertTrue(error.message, "did not click testTag 'tag-1'" in error.message!!)
        assertEquals(listOf("double-tap"), gestures())
    }

    @Test
    fun activateFailsWhenTheDoubleTapClickedAnotherNode() {
        driver.focused = node(1).copy(isClickable = true)
        driver.onGesture = { it.record { seq -> JournalEvent.Clicked(seq, 0, node(2)) } }

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.activate() }

        assertTrue(error.message, "tag-1" in error.message!! && "tag-2" in error.message!!)
    }

    @Test
    fun activateAcceptsFocusThatMovedAfterTheLastDoubleTap() {
        driver.focused = node(1)
        session.activate()
        driver.focused = node(2)

        session.activate()

        assertEquals(listOf("double-tap", "double-tap"), gestures())
    }

    @Test
    fun aSlowDoubleTapWhoseClickHasNoNodeWasNotIgnored() {
        driver.focused = node(1).copy(isClickable = true)
        driver.gestureMs = 711
        driver.onGesture = { it.record { seq -> JournalEvent.Unreadable(seq, 0, "clicked", "No value for node") } }

        session.activate()

        assertEquals(listOf("double-tap"), gestures())
    }

    @Test
    fun activateDoubleTapsAndSettlesOnTheClick() {
        driver.focused = node(1)
        driver.onGesture = { it.record { seq -> JournalEvent.Clicked(seq, 0, node(1)) } }

        session.activate()

        assertEquals(listOf("double-tap"), gestures())
        assertEquals("double tap", session.timeline.single().action)
        assertFalse(session.timeline.single().timedOut)
    }

    @Test
    fun activateDoubleTapsAgainWhenNothingFollowsOnAClickableNode() {
        driver.focused = node(1).copy(isClickable = true)
        var taps = 0
        driver.onGesture = { if (++taps == 2) it.record { seq -> JournalEvent.Clicked(seq, 0, node(1)) } }

        session.activate()

        assertEquals(listOf("double-tap", "double-tap"), gestures())
        assertEquals(listOf("double tap", "double tap again"), session.timeline.map { it.action })
        assertTrue(session.timeline.first().timedOut)
        assertTrue(clock.now >= config.stepTimeoutMs)
    }

    @Test
    fun activateFailsWithAnEnvironmentErrorWhenTwoDoubleTapsAreMissed() {
        driver.focused = node(1).copy(isClickable = true)

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.activate() }

        assertTrue(error.message, error.message!!.contains("did not react to two double taps"))
        assertEquals(listOf("double-tap", "double-tap"), gestures())
    }

    @Test
    fun activateNeverRetriesOnANodeWithoutAClickAction() {
        driver.focused = node(1)

        session.activate()

        assertEquals(listOf("double-tap"), gestures())
        assertFalse(session.timeline.single().timedOut)
        assertEquals(config.quietMs, clock.now)
    }

    @Test
    fun activateWaitsForALateClickInsteadOfTappingAgain() {
        driver.focused = node(1).copy(isClickable = true)
        driver.onEvents = { fake ->
            if (clock.now >= 2_000 && fake.journal.none { it is JournalEvent.Clicked }) {
                fake.record { seq -> JournalEvent.Clicked(seq, clock.now, node(1)) }
            }
        }

        session.activate()

        assertEquals(listOf("double-tap"), gestures())
        assertFalse(session.timeline.single().timedOut)
    }

    @Test
    fun activateChecksTheGestureOutcome() {
        driver.outcome = GestureOutcome.CANCELLED

        assertThrows(AkoeEnvironmentError::class.java) { session.activate() }
    }
}
