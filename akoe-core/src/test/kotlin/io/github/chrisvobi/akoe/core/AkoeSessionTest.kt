package io.github.chrisvobi.akoe.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AkoeSessionTest {

    private val clock = FakeClock()
    private val driver = FakeDriverClient()
    private val config = AkoeConfig()
    private var pumps = 0
    private val observed = mutableListOf<Stop>()
    private val session = AkoeSession(driver, config, { pumps++ }, "app", observed::add, clock)

    private fun focusOnGesture(node: FocusedNode, vararg speech: String) {
        driver.onGesture = {
            it.focused = node
            it.record { seq -> JournalEvent.Focused(seq, 0, node) }
            speech.forEach { text -> it.record { seq -> JournalEvent.Speech(seq, 0, text, "u") } }
        }
    }

    private fun focusOnGestures(vararg nodes: FocusedNode?) {
        val script = nodes.iterator()
        driver.onGesture = { fake ->
            script.next()?.let { node ->
                fake.focused = node
                fake.record { seq -> JournalEvent.Focused(seq, 0, node) }
            }
        }
    }

    // Why: TalkBack pauses once at either edge of the window and wraps on the next swipe in that direction.
    private fun screen(vararg nodes: FocusedNode) {
        var paused = false
        driver.onGesture = { fake ->
            val forward = gestures().last() == "swipe-right"
            val at = nodes.indexOf(fake.focused)
            val edge = if (forward) nodes.lastIndex else 0
            val target = when {
                at == -1 || (at == edge && paused) -> nodes.lastIndex - edge
                at != edge -> at + if (forward) 1 else -1
                else -> null
            }
            paused = target == null
            target?.let { nodes[it] }?.let { node ->
                fake.focused = node
                fake.record { seq -> JournalEvent.Focused(seq, 0, node) }
                fake.record { seq -> JournalEvent.Speech(seq, 0, "Item ${node.identity}", "u") }
            }
        }
    }

    private fun gestures() = driver.journal.filterIsInstance<JournalEvent.GestureStarted>().map { it.gesture }

    @Test
    fun navigateNextSwipesRightAndRecordsTheStop() {
        driver.focused = node(1)
        clock.now = 1_000
        focusOnGesture(node(2), "Item 2", "Button")

        val navigation = session.navigateNext()

        assertEquals(Navigation(moved = true, Stop(node(2), listOf("Item 2", "Button"))), navigation)
        assertEquals(listOf("swipe-right"), gestures())
        val step = session.timeline.single()
        assertEquals("swipe right", step.action)
        assertEquals(1_000L, step.startMs)
        assertEquals(1_000 + config.quietMs, step.endMs)
        assertEquals(navigation.stop, step.stop)
        assertFalse(step.timedOut)
        assertEquals(listOfNotNull(navigation.stop), observed)
    }

    @Test
    fun navigatePreviousSwipesLeft() {
        focusOnGesture(node(2))

        session.navigatePrevious()

        assertEquals(listOf("swipe-left"), gestures())
    }

    @Test
    fun aSwipeThatDoesNotMoveFocusIsNotAnError() {
        driver.focused = node(1)

        val navigation = session.navigateNext()

        assertEquals(Navigation(moved = false, Stop(node(1), emptyList())), navigation)
        assertFalse(session.timeline.single().timedOut)
    }

    @Test
    fun aGestureThatDidNotCompleteIsAnEnvironmentError() {
        driver.outcome = GestureOutcome.REJECTED

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.navigateNext() }

        assertEquals("The swipe right gesture ended REJECTED, so TalkBack did not get it.", error.message)
        assertEquals(0L, clock.now)
        assertEquals(
            TimelineStep("swipe right", 0, 0, false, null, false, emptyList(), error.message),
            session.timeline.single(),
        )
    }

    @Test
    fun aSlowSwipeTalkBackIgnoresIsAnEnvironmentError() {
        driver.focused = node(1)
        driver.gestureMs = 711

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.navigateNext() }

        assertTrue(error.message, "The swipe right took 711 ms instead of 200 ms" in error.message!!)
        assertEquals(1, session.timeline.size)
    }

    @Test
    fun aSlowSwipeWithOnlyALateHintIsIgnoredToo() {
        driver.focused = node(1)
        driver.gestureMs = 711
        driver.onGesture = { it.record { seq -> JournalEvent.Speech(seq, 0, "Double-tap to activate", "u") } }

        assertThrows(AkoeEnvironmentError::class.java) { session.navigatePrevious() }
    }

    @Test
    fun aSlowSwipeThatMovesFocusIsNotAnError() {
        driver.focused = node(1)
        driver.gestureMs = 1_337
        focusOnGesture(node(2))

        assertTrue(session.navigateNext().moved)
    }

    @Test
    fun aSlowSwipeWhoseMoveCameWithoutAFocusEventWasNotIgnored() {
        driver.focused = node(1)
        driver.gestureMs = 711
        driver.onGesture = { it.focused = node(2) }

        assertEquals(Navigation(moved = true, Stop(node(2), emptyList())), session.navigateNext())
    }

    @Test
    fun aSlowSwipeWhoseFocusLeftAndCameBackWasNotIgnored() {
        driver.focused = node(1)
        driver.gestureMs = 711
        driver.onGesture = {
            it.record { seq -> JournalEvent.Focused(seq, 0, node(2)) }
            it.record { seq -> JournalEvent.Focused(seq, 0, node(1)) }
        }

        assertFalse(session.navigateNext().moved)
    }

    @Test
    fun aSwipeIsSlowOnlyComparedWithTheDurationAskedFor() {
        driver.focused = node(1)
        driver.gestureMs = 711
        val slowSwipes = AkoeSession(driver, AkoeConfig(swipeMs = 700), {}, "app", {}, clock)

        assertFalse(slowSwipes.navigateNext().moved)
    }

    @Test
    fun navigateToDoesNotBlameTheAppForASlowSwipe() {
        driver.focused = node(1)
        driver.gestureMs = 711

        assertThrows(AkoeEnvironmentError::class.java) { session.navigateTo { false } }
    }

    @Test
    fun walkWindowDoesNotTakeAnIgnoredSlowSwipeForTheEdge() {
        screen(node(1), node(2), node(3))
        val onScreen = driver.onGesture
        driver.onGesture = { fake ->
            fake.gestureMs = if (gestures().size == 5) 711 else 0
            if (fake.gestureMs == 0L) onScreen(fake)
        }
        driver.focused = node(1)

        assertThrows(AkoeEnvironmentError::class.java) { session.walkWindow() }
        assertEquals(5, gestures().size)
    }

    @Test
    fun walkWindowTriesAgainWhenItsFirstSwipeWasSlowAndFocusedNothing() {
        screen(node(1), node(2))
        val onScreen = driver.onGesture
        driver.onGesture = { fake ->
            fake.gestureMs = if (gestures().size == 1) 711 else 0
            if (fake.gestureMs == 0L) onScreen(fake)
        }

        assertEquals(WalkEnd.EDGE_THEN_WRAP, session.walkWindow().end)
    }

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
        driver.onGesture = { it.scrollWithoutAMove() }

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.activate() }

        assertTrue(error.message, "The double tap took 711 ms instead of 200 ms" in error.message!!)
    }

    @Test
    fun activateRefusesWhenALateSwipeMovedFocusPastTheLastStop() {
        driver.focused = node(1)
        focusOnGesture(node(2), "Tasks")
        session.navigateTo { it.says("Tasks") }
        driver.focused = node(3)

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.activate() }

        assertTrue(error.message, "tag-2" in error.message!! && "tag-3" in error.message!!)
        assertEquals(listOf("swipe-right"), gestures())
    }

    @Test
    fun activateFailsWhenFocusMovedDuringTheDoubleTapAndAnotherNodeWasClicked() {
        driver.focused = node(1).copy(isClickable = true)
        driver.onGesture = {
            it.moveThrough(node(2))
            it.record { seq -> JournalEvent.Clicked(seq, 0, node(2)) }
        }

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
    fun aMoveAfterASwipeThatEndedWithoutOneIsAnEnvironmentErrorAtTheNextSwipe() {
        driver.focused = node(1)
        session.navigateNext()
        driver.moveThrough(node(2))
        driver.onGesture = { it.moveThrough(node(3)) }

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.navigateNext() }

        assertTrue(error.message, "tag-2" in error.message!!)
    }

    private fun FakeDriverClient.scrollWithoutAMove() = record { seq -> JournalEvent.Other(seq, 0, "scrolled") }

    private fun FakeDriverClient.moveThrough(vararg nodes: FocusedNode) = nodes.forEach { node ->
        focused = node
        record { seq -> JournalEvent.Focused(seq, 0, node) }
    }

    @Test
    fun twoMovesInOneSwipeAfterASwipeThatTimedOutAreAnEnvironmentError() {
        driver.focused = node(1)
        driver.onGesture = { it.scrollWithoutAMove() }
        session.navigateNext()
        driver.onGesture = { it.moveThrough(node(2), node(3)) }

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.navigateNext() }

        assertTrue(error.message, error.message!!.startsWith("TalkBack is behind"))
        assertTrue(error.message, "tag-2" in error.message!!)
    }

    @Test
    fun aMoveBetweenTwoSwipesAfterASwipeThatTimedOutIsAnEnvironmentError() {
        driver.focused = node(1)
        driver.onGesture = { it.scrollWithoutAMove() }
        session.navigateNext()
        driver.moveThrough(node(2))
        driver.onGesture = { it.moveThrough(node(3)) }

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.navigateNext() }

        assertTrue(error.message, error.message!!.startsWith("TalkBack is behind"))
        assertTrue(error.message, "tag-2" in error.message!!)
    }

    @Test
    fun twoMovesInOneSwipeAreFineWhenNoSwipeTimedOut() {
        driver.focused = node(1)
        driver.onGesture = { it.moveThrough(node(2), node(3)) }

        assertEquals(node(3), session.navigateNext().stop?.node)
    }

    @Test
    fun aStaleFocusEventAfterASwipeThatTimedOutIsNotASecondMove() {
        driver.focused = node(1)
        driver.onGesture = { it.scrollWithoutAMove() }
        session.navigateNext()
        driver.onGesture = { it.moveThrough(node(1), node(2)) }

        assertEquals(node(2), session.navigateNext().stop?.node)
    }

    @Test
    fun settledFocusIsAStepOfTheTimeline() {
        driver.focused = node(1)

        assertEquals(SettledFocus(node(1), true), session.settledFocus())
        assertEquals(
            TimelineStep("wait for focus", 0, clock.now, false, Stop(node(1), emptyList()), false, emptyList()),
            session.timeline.single(),
        )
    }

    @Test
    fun settledFocusOutsideTheAppIsAFailedStepOfTheTimeline() {
        driver.focused = node(1, packageName = "com.android.systemui")

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.settledFocus() }

        assertEquals(
            TimelineStep("wait for focus", 0, clock.now, false, null, false, emptyList(), error.message),
            session.timeline.single(),
        )
    }

    @Test
    fun focusLandingInAnotherPackageIsAnEnvironmentError() {
        focusOnGesture(node(2, packageName = "com.android.systemui"))

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.navigateNext() }

        assertTrue(error.message, error.message!!.contains("in a window of com.android.systemui"))
    }

    @Test
    fun focusStayingInAnotherPackageIsAnEnvironmentErrorToo() {
        driver.focused = node(1, packageName = "com.android.systemui")

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.navigateNext() }

        assertTrue(error.message, error.message!!.contains("in a window of com.android.systemui"))
        assertFalse(session.timeline.single().moved)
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

    @Test
    fun focusOnTagRetriesWhileTheNodeRefusesFocus() {
        driver.nodesByTag = mapOf("tag-2" to node(2))
        driver.refusals = 3

        session.focusOnTag("tag-2")

        assertEquals(node(2), session.currentFocus())
        assertEquals("focus tag-2", session.timeline.single().action)
        assertEquals(node(2), session.timeline.single().stop?.node)
        assertTrue(pumps >= 3)
    }

    @Test
    fun focusOnTagAcceptsTalkBackFocusingTheNodeFirst() {
        driver.nodesByTag = mapOf("tag-2" to node(2))
        driver.onFocusByTestTag = { it.focused = node(2) }

        session.focusOnTag("tag-2")

        assertEquals(node(2), session.currentFocus())
        assertEquals(1, session.timeline.size)
    }

    @Test
    fun focusOnTagFocusesAgainWhenTalkBackMovesFocusAwayWhileItSettles() {
        driver.nodesByTag = mapOf("tag-2" to node(2))
        var stolen = false
        driver.onEvents = { fake ->
            if (!stolen && fake.focused == node(2)) {
                stolen = true
                fake.focused = node(1)
                fake.record { seq -> JournalEvent.Focused(seq, 0, node(1)) }
            }
        }

        session.focusOnTag("tag-2")

        assertEquals(node(2), session.currentFocus())
        assertEquals(listOf(node(1), node(2)), session.timeline.map { it.stop?.node })
    }

    @Test
    fun focusOnTagGivesUpWhenTalkBackKeepsMovingFocusAway() {
        driver.nodesByTag = mapOf("tag-2" to node(2))
        driver.onEvents = { fake ->
            if (fake.focused == node(2)) {
                fake.focused = node(1)
                fake.record { seq -> JournalEvent.Focused(seq, 0, node(1)) }
            }
        }

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.focusOnTag("tag-2") }

        assertTrue(error.message, error.message!!.startsWith("TalkBack moved its focus from the node with testTag"))
        assertEquals(2, session.timeline.size)
    }

    @Test
    fun focusOnTagDoesNothingWhenTheNodeHasFocusAlready() {
        driver.focused = node(2)

        session.focusOnTag("tag-2")

        assertTrue(session.timeline.isEmpty())
    }

    @Test
    fun focusOnTagReportsAMissingTagAfterTheTimeout() {
        val error = assertThrows(AkoeEnvironmentError::class.java) { session.focusOnTag("nope") }

        assertTrue(error.message, error.message!!.startsWith("No node has testTag 'nope'."))
        assertEquals(config.stepTimeoutMs, clock.now)
    }

    @Test
    fun focusOnTagReportsANodeThatNeverTakesFocusAsRefusedNotMissing() {
        driver.nodesByTag = mapOf("tag-2" to node(2))
        driver.refusals = Int.MAX_VALUE

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.focusOnTag("tag-2") }

        assertTrue(
            error.message,
            error.message!!.startsWith("The node with testTag 'tag-2' did not take TalkBack focus within 3000 ms."),
        )
        assertEquals(error.message, session.timeline.single().error)
    }

    @Test
    fun walkWindowRewindsToTheTopOfTheWindowBeforeWalking() {
        screen(node(1), node(2), node(3), node(4))
        driver.focused = node(3)

        val walk = session.walkWindow()

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(node(1), node(2), node(3), node(4)), walk.stops.map { it.node })
        assertEquals(listOf("Item 1"), walk.stops.first().speech)
        assertEquals(List(3) { "swipe-left" } + List(5) { "swipe-right" }, gestures())
    }

    @Test
    fun walkWindowWithNothingFocusedStartsAtTheFirstSwipeThatFocusesSomething() {
        screen(node(1), node(2), node(3))

        val walk = session.walkWindow()

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(node(1), node(2), node(3)), walk.stops.map { it.node })
        assertEquals(listOf("swipe-right", "swipe-left") + List(4) { "swipe-right" }, gestures())
    }

    @Test
    fun walkWindowReportsEveryStopItSettlesOn() {
        screen(node(1), node(2))
        driver.focused = node(1)

        val walk = session.walkWindow()

        assertEquals(
            listOf(node(1), node(2), node(1), node(2), node(2), node(1)),
            observed.map { it.node },
        )
        assertTrue(walk.stops.all { stop -> observed.any { it === stop } })
    }

    @Test
    fun walkWindowAtTheTopStepsOffAndBackToHearTheFirstStop() {
        screen(node(1), node(2), node(3))
        driver.focused = node(1)

        val walk = session.walkWindow()

        assertEquals(listOf("Item 1"), walk.stops.first().speech)
        assertEquals(listOf("swipe-left", "swipe-right", "swipe-left"), gestures().take(3))
    }

    @Test
    fun walkWindowAfterAnEdgePauseAtTheBottomStillStartsAtTheTop() {
        screen(node(1), node(2), node(3))
        driver.focused = node(3)
        session.navigateNext()

        val walk = session.walkWindow()

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(node(1), node(2), node(3)), walk.stops.map { it.node })
    }

    @Test
    fun walkWindowAfterAnEdgePauseAtTheTopStillCoversTheWindow() {
        screen(node(1), node(2), node(3))
        driver.focused = node(1)
        session.navigatePrevious()

        val walk = session.walkWindow()

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(node(1), node(2), node(3)), walk.stops.map { it.node })
    }

    @Test
    fun aWalkWhoseRewindLostFocusStartsOverButIsNotComplete() {
        screen(node(1), node(2))
        val onScreen = driver.onGesture
        driver.onGesture = { fake ->
            fake.focused = null
            fake.onGesture = onScreen
        }
        driver.focused = node(2)

        val walk = session.walkWindow()

        assertEquals(WalkEnd.FOCUS_LOST, walk.end)
        assertEquals(listOf(node(1), node(2)), walk.stops.map { it.node })
    }

    @Test
    fun aWalkWhoseRewindRanOutOfStepsIsNotComplete() {
        screen(node(1), node(2), node(3), node(4))
        driver.focused = node(4)

        val walk = session.walkWindow(maxSteps = 2)

        assertEquals(WalkEnd.MAX_STEPS, walk.end)
    }

    @Test
    fun walkWindowLeavingForAWindowWithNoPackageIsAnEnvironmentError() {
        screen(node(1), node(2), FocusedNode(9, null, null, null, null, null, Bounds(0, 0, 1, 1), windowId = 2))
        driver.focused = node(1)

        assertThrows(AkoeEnvironmentError::class.java) { session.walkWindow() }
    }

    @Test
    fun walkWindowGivesUpAfterThreeSwipesThatFocusNothing() {
        val error = assertThrows(AkoeEnvironmentError::class.java) { session.walkWindow() }

        assertTrue(error.message, error.message!!.startsWith("TalkBack focused nothing after 3 swipes right."))
        assertEquals(3, gestures().size)
    }

    @Test
    fun walkWindowWhoseWarmUpFocusesAnotherAppIsAnEnvironmentError() {
        focusOnGestures(null, node(1, packageName = "com.android.systemui"))

        assertThrows(AkoeEnvironmentError::class.java) { session.walkWindow() }
        assertEquals(2, gestures().size)
    }

    @Test
    fun walkWindowStartingOutsideTheAppIsAnEnvironmentError() {
        driver.focused = node(1, packageName = "com.android.systemui")

        assertThrows(AkoeEnvironmentError::class.java) { session.walkWindow() }
        assertTrue(gestures().isEmpty())
    }

    @Test
    fun walkWindowEndsWhenFocusMovesIntoTheKeyboard() {
        screen(node(1), node(2), node(9, packageName = "keyboard", windowId = 2).copy(isKeyboard = true))
        driver.focused = node(1)

        val walk = session.walkWindow()

        assertEquals(WalkEnd.OTHER_WINDOW, walk.end)
        assertEquals(listOf(node(1), node(2)), walk.stops.map { it.node })
        assertEquals("keyboard", walk.exit?.node?.packageName)
    }

    @Test
    fun walkWindowStartingInTheKeyboardIsAnEnvironmentError() {
        driver.focused = node(9, packageName = "keyboard").copy(isKeyboard = true)

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.walkWindow() }

        assertTrue(error.message, "in the on-screen keyboard" in error.message!!)
        assertTrue(gestures().isEmpty())
    }

    @Test
    fun walkWindowEndsWhenFocusMovesIntoAnotherWindowOfTheApp() {
        screen(node(1), node(2, windowId = 2))
        driver.focused = node(1)

        assertEquals(WalkEnd.OTHER_WINDOW, session.walkWindow().end)
    }

    @Test
    fun walkWindowLeavingForSystemUiIsAnEnvironmentError() {
        screen(node(1), node(2), node(9, packageName = "com.android.systemui", windowId = 2))
        driver.focused = node(1)

        val error = assertThrows(AkoeEnvironmentError::class.java) { session.walkWindow() }

        assertTrue(error.message, "com.android.systemui" in error.message!!)
    }

    @Test
    fun walkWindowThatRewindsOutOfTheWindowEndsThere() {
        driver.focused = node(1)
        focusOnGestures(node(9, windowId = 2))

        val walk = session.walkWindow()

        assertEquals(WalkEnd.OTHER_WINDOW, walk.end)
        assertEquals(node(9, windowId = 2), walk.exit?.node)
        assertEquals(listOf("swipe-left"), gestures())
    }

    @Test
    fun navigateToSwipesUntilThePredicateHolds() {
        driver.focused = node(1)
        screen(node(1), node(2), node(3))

        val stop = session.navigateTo { "Item 3" in it.speech }

        assertEquals(node(3), stop.node)
        assertEquals(listOf("swipe-right", "swipe-right"), gestures())
    }

    @Test
    fun navigateToFailsOnceTalkBackGoesRoundTheWindow() {
        driver.focused = node(1)
        screen(node(1), node(2), node(3))

        val error = assertThrows(AkoeAssertionError::class.java) { session.navigateTo { false } }

        assertTrue(error.message, error.message!!.contains("went round the window. It visited 4 stops"))
        assertTrue(error.message, error.message!!.contains("3. [Item 1]"))
        assertEquals(5, gestures().size)
    }

    @Test
    fun navigateToGoesOnWhenTalkBackFocusesARowAgainAfterAScroll() {
        driver.focused = node(1)
        focusOnGestures(node(2), node(3), node(2), node(4))

        assertEquals(node(4), session.navigateTo { it.node == node(4) }.node)
    }

    @Test
    fun navigateToFailsWhenFocusStaysPutTwice() {
        driver.focused = node(1)

        val error = assertThrows(AkoeAssertionError::class.java) { session.navigateTo { false } }

        assertTrue(error.message, error.message!!.contains("Two swipes in a row"))
        assertEquals(2, gestures().size)
    }

    @Test
    fun navigateToFailsWhenASwipeLeavesNothingFocused() {
        driver.focused = node(1)
        driver.onGesture = { it.focused = null }

        val error = assertThrows(AkoeAssertionError::class.java) { session.navigateTo { true } }

        assertTrue(error.message, error.message!!.contains("TalkBack focused nothing after a swipe."))
    }

    @Test
    fun navigateToCountsFocusOnAnotherNodeAsAMoveWithoutAFocusEvent() {
        driver.focused = node(1)
        val late = mutableListOf(node(2), node(3), node(2), node(3)).iterator()
        driver.onGesture = { it.focused = late.next() }

        val error = assertThrows(AkoeAssertionError::class.java) { session.navigateTo { false } }

        assertTrue(error.message, error.message!!.contains("went round the window. It visited 4 stops"))
    }

    @Test
    fun navigateToFailsAfterMaxSteps() {
        driver.focused = node(1)
        screen(*(1..10).map { node(it) }.toTypedArray())

        val error = assertThrows(AkoeAssertionError::class.java) { session.navigateTo(maxSteps = 3) { false } }

        assertTrue(error.message, error.message!!.contains("No match within 3 swipes"))
    }
}
