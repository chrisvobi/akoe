package io.github.chrisvobi.akoe.core

import org.junit.Assert.assertEquals
import org.junit.Test

class WalkTest {

    private fun stop(identity: Int, vararg speech: String, windowId: Int = 1) =
        Stop(node(identity, windowId = windowId), speech.toList())

    private fun step(
        moved: Boolean,
        stop: Stop?,
        timedOut: Boolean = false,
        events: List<JournalEvent> = emptyList(),
    ) = TimelineStep("swipe", 0, 0, moved, stop, timedOut, events)

    private fun to(identity: Int, vararg speech: String) = step(moved = true, stop(identity, *speech))

    private fun pauseAt(identity: Int) = step(moved = false, stop(identity))

    private fun pauseWhileTheListScrollsUnder(identity: Int): TimelineStep {
        val moved = node(identity).copy(bounds = Bounds(0, 900, 1, 901))
        return step(moved = false, Stop(moved, emptyList()))
    }

    private fun walkOver(
        start: Int,
        vararg script: TimelineStep,
        maxSteps: Int = 100,
        canScrollDown: Boolean = false,
    ): Walk {
        val steps = script.iterator()
        return walk(stop(start), maxSteps, { canScrollDown }) { steps.next() }
    }

    private fun Walk.ids() = stops.map { it.node.identity }

    @Test
    fun anEdgePauseThenWrapEndsTheWalkInReadingOrder() {
        val walk = walkOver(1, to(2), to(3), pauseAt(3), to(1, "One"))

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(1, 2, 3), walk.ids())
        assertEquals(listOf("One"), walk.stops[0].speech)
    }

    @Test
    fun aWalkStartedMidListIsRotatedToStartAfterTheEdge() {
        val walk = walkOver(3, to(4), pauseAt(4), to(1), to(2), to(3))

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(1, 2, 3, 4), walk.ids())
    }

    @Test
    fun aWalkStartedAtTheLastItemIsRotatedToo() {
        val walk = walkOver(3, pauseAt(3), to(1), to(2), to(3))

        assertEquals(listOf(1, 2, 3), walk.ids())
    }

    @Test
    fun aWrapWithoutEdgePauseKeepsTheOrderFromTheStart() {
        val walk = walkOver(2, to(3), to(1), to(2), to(3), to(1), to(2))

        assertEquals(WalkEnd.WRAP, walk.end)
        assertEquals(listOf(2, 3, 1), walk.ids())
    }

    @Test
    fun focusOnANewNodeAfterAStepTimedOutCountsAsAMove() {
        val walk = walkOver(1, to(2), step(moved = false, stop(3), timedOut = true), pauseAt(3), to(1))

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(1, 2, 3), walk.ids())
    }

    @Test
    fun aNonMoveThatTimedOutWithSpeechIsNotAnEdge() {
        val lap = arrayOf(to(2), to(3), to(1), to(2))
        val walk = walkOver(2, to(3), step(moved = false, stop(3, "Loading"), timedOut = true), to(1), *lap)

        assertEquals(WalkEnd.WRAP, walk.end)
        assertEquals(listOf(2, 3, 1), walk.ids())
    }

    @Test
    fun focusThatLeftAndCameBackInOneStepIsNotAnEdge() {
        val away = JournalEvent.Focused(1, 0, node(4))
        val back = step(moved = false, stop(3, "Three"), events = listOf(away, JournalEvent.Focused(2, 0, node(3))))

        val walk = walkOver(2, to(3), back, to(1), to(2), to(3), to(1), to(2))

        assertEquals(WalkEnd.WRAP, walk.end)
        assertEquals(listOf(2, 3, 1), walk.ids())
    }

    @Test
    fun aSilentPauseThatTimedOutOnABusyScreenIsStillAnEdge() {
        val walk = walkOver(1, to(2), step(moved = false, stop(2), timedOut = true), to(1))

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
    }

    @Test
    fun anEdgePauseThenWrapToTheFirstVisibleRowOfAScrolledListEndsTheWalk() {
        val walk = walkOver(1, to(2), to(3), pauseAt(3), to(2))

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(1, 2, 3), walk.ids())
    }

    @Test
    fun aFocusTrapWithoutAnEdgeIsALoop() {
        val walk = walkOver(5, to(1), to(2), to(1), to(2), to(1))

        assertEquals(WalkEnd.LOOP, walk.end)
        assertEquals(listOf(5, 1, 2), walk.ids())
    }

    @Test
    fun aRowTalkBackFocusesAgainAfterAScrollIsNotALoop() {
        val walk = walkOver(1, to(2, "Two"), to(3), to(2), to(4), to(5), to(4), to(6), pauseAt(6), to(4))

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), walk.ids())
        assertEquals(listOf("Two"), walk.stops[1].speech)
    }

    @Test
    fun twoRowsTalkBackFocusesAgainAfterAScrollAreNotALoop() {
        val walk = walkOver(8, to(1), to(2), to(8), to(2), to(3), pauseAt(3), to(2))

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(8, 1, 2, 3), walk.ids())
    }

    @Test
    fun aStartTalkBackFocusesAgainAfterAScrollIsNotAWrap() {
        val walk = walkOver(1, to(2), to(1), to(3), pauseAt(3), to(1))

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(1, 2, 3), walk.ids())
    }

    @Test
    fun aPauseOnARowTalkBackCameBackToIsAnEdge() {
        val walk = walkOver(1, to(2), to(3), to(2), pauseAt(2), to(1))

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
    }

    @Test
    fun aFocusTrapInNewStopsPastTheEdgeIsALoop() {
        val walk = walkOver(1, to(2), to(3), pauseAt(3), to(4), to(5), to(4), to(5), to(4))

        assertEquals(WalkEnd.LOOP, walk.end)
    }

    @Test
    fun aWrapThroughATopBarThatCollapsedDuringTheWalkEndsIt() {
        val walk = walkOver(1, to(2), to(3), pauseAt(3), to(4), to(2))

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(4, 1, 2, 3), walk.ids())
    }

    @Test
    fun anEdgePauseAtAFloatingButtonDoesNotEndTheWalkWhileTheListGoesOn() {
        val button = 99
        val firstPages = arrayOf(to(9), to(button), pauseAt(button), to(9), to(10), to(11), to(button), pauseAt(button))
        val lastPage = arrayOf(to(9), to(10), to(11), to(12), to(button), pauseAt(button))
        val nothingNew = arrayOf(to(10), to(11), to(12), to(button), pauseAt(button))

        val walk = walkOver(1, *firstPages, *lastPage, *nothingNew, canScrollDown = true)

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(1, 9, button, 10, 11, 12), walk.ids())
    }

    @Test
    fun aJumpToTheTopAfterAScrollDoesNotEndTheWalkWhileTheListGoesOn() {
        val untilTheJump = arrayOf(to(2), to(3), to(4), to(5), to(1))
        val pastIt = arrayOf(to(2), to(3), to(4), to(5), to(6), to(7), pauseAt(7), to(1))

        val walk = walkOver(1, *untilTheJump, *pastIt)

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals((1..7).toList(), walk.ids())
    }

    @Test
    fun aJumpToTheTopWhenTheListScrollsAfterAnEdgePauseDoesNotEndTheWalk() {
        val jump = step(moved = true, stop(1), events = listOf(JournalEvent.Other(1, 0, "scrolled")))

        val walk = walkOver(1, to(2), to(9), pauseAt(9), jump, to(2), to(3), to(9), pauseAt(9), to(1))

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(1, 2, 9, 3), walk.ids())
    }

    @Test
    fun aJumpToTheTopAfterAPauseWhileTheListScrolledDoesNotEndTheWalk() {
        val lastPage = arrayOf(to(2), to(3), pauseAt(3), to(1))

        val walk = walkOver(1, to(2), pauseWhileTheListScrollsUnder(2), to(1), *lastPage)

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(1, 2, 3), walk.ids())
    }

    @Test
    fun aWrapToTheStartDoesNotEndTheWalkWhileAListCanScrollDown() {
        val lastPage = arrayOf(to(1), to(3), pauseAt(3))

        val walk = walkOver(1, to(2), pauseAt(2), *lastPage, *lastPage, canScrollDown = true)

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(1, 2, 3), walk.ids())
    }

    @Test
    fun aWrapToTheStartDoesNotEndTheWalkWhenAListScrolledWithoutAnEvent() {
        val button = 99
        val scrolledSilently = step(
            moved = true,
            stop(button),
            events = listOf(
                JournalEvent.GestureEnded(1, 0, "swipe-right", GestureOutcome.COMPLETED),
                JournalEvent.Focused(2, 1100, node(button)),
            ),
        )
        val lastPage = arrayOf(to(3), to(button), pauseAt(button), to(1), to(3), to(button), pauseAt(button))

        val walk = walkOver(1, to(2), scrolledSilently, pauseAt(button), to(1), *lastPage)

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(1, 2, button, 3), walk.ids())
    }

    @Test
    fun theSamePauseAgainDoesNotEndTheWalkWhenNewStopsCameInBetween() {
        val lastPage = arrayOf(to(3), to(4), to(1), to(2), pauseAt(2))
        val nothingNew = arrayOf(to(3), to(4), to(1), to(2), pauseAt(2))

        val walk = walkOver(1, to(2), pauseAt(2), *lastPage, to(5), *nothingNew, *nothingNew, canScrollDown = true)

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(setOf(1, 2, 3, 4, 5), walk.ids().toSet())
    }

    @Test
    fun aBusyScreenThatHidesTheSecondEdgePauseStillEndsTheWalk() {
        val busy = step(moved = false, stop(4, "Slide 2"), timedOut = true)

        val walk = walkOver(1, to(2), to(3), to(4), pauseAt(4), to(3), to(4), busy, to(3), canScrollDown = true)

        assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals(listOf(1, 2, 3, 4), walk.ids())
    }

    @Test
    fun aFocusTrapReachedFromTheStartIsNotAWrap() {
        val walk = walkOver(1, to(2), to(3), to(1), to(2), to(3), to(2), to(3))

        assertEquals(WalkEnd.LOOP, walk.end)
    }

    @Test
    fun rewindGoesOnWhenAJumpRepeatsStopsBeforeNewOnes() {
        val jump = arrayOf(to(4), to(3), to(5), to(4), to(3), to(2), to(1, "One"), pauseAt(1))

        assertEquals(stop(1, "One") to null, rewindFrom(6, to(5), *jump))
    }

    @Test
    fun twoNonMovesInARowAreStuck() {
        val walk = walkOver(1, to(2), pauseAt(2), pauseAt(2))

        assertEquals(WalkEnd.STUCK, walk.end)
        assertEquals(listOf(1, 2), walk.ids())
    }

    @Test
    fun aWalkThatNeverComesBackEndsAtMaxSteps() {
        val walk = walkOver(1, to(2), to(3), to(4), maxSteps = 3)

        assertEquals(WalkEnd.MAX_STEPS, walk.end)
        assertEquals(null, walk.exit)
        assertEquals(listOf(1, 2, 3, 4), walk.ids())
    }

    @Test
    fun focusInAnotherWindowEndsTheWalkWithThatStopAsTheExit() {
        val keyboard = step(moved = true, stop(9, "Q", windowId = 2))

        val walk = walkOver(1, to(2), pauseAt(2), keyboard)

        assertEquals(WalkEnd.OTHER_WINDOW, walk.end)
        assertEquals(listOf(1, 2), walk.ids())
        assertEquals(keyboard.stop, walk.exit)
    }

    @Test
    fun aWalkThatEndsWithoutAWrapKeepsTheVisitedOrderAfterAnEdge() {
        val keyboard = step(moved = true, stop(9, windowId = 2))

        val walk = walkOver(3, to(4), pauseAt(4), to(1), keyboard)

        assertEquals(WalkEnd.OTHER_WINDOW, walk.end)
        assertEquals(listOf(3, 4, 1), walk.ids())
    }

    @Test
    fun aMoveToNoFocusIsFocusLost() {
        val walk = walkOver(1, to(2), step(moved = true, stop = null))

        assertEquals(WalkEnd.FOCUS_LOST, walk.end)
        assertEquals(listOf(1, 2), walk.ids())
    }

    @Test
    fun focusClearedWithoutAFocusEventIsFocusLostNotAnEdge() {
        val walk = walkOver(1, to(2), step(moved = false, stop = null), to(1))

        assertEquals(WalkEnd.FOCUS_LOST, walk.end)
    }

    private fun rewindFrom(
        start: Int,
        vararg script: TimelineStep,
        maxSteps: Int = 100,
        canScrollUp: () -> Boolean = { false },
    ): Pair<Stop?, WalkEnd?> {
        val steps = script.iterator()
        val rewound = rewind(stop(start, "Start"), maxSteps, canScrollUp) { steps.next() }
        return rewound.top to rewound.missed
    }

    @Test
    fun rewindStopsAtTheEdgePauseAndKeepsTheTopsSpeech() {
        assertEquals(stop(1, "One") to null, rewindFrom(3, to(2), to(1, "One"), pauseAt(1)))
    }

    @Test
    fun rewindAtTheTopKeepsTheStartAsItWas() {
        assertEquals(stop(1, "Start") to null, rewindFrom(1, pauseAt(1)))
    }

    @Test
    fun rewindKeepsGoingAfterALateFocus() {
        val late = step(moved = false, stop(2, "Two"), timedOut = true)

        assertEquals(stop(1, "One") to null, rewindFrom(3, late, to(1, "One"), pauseAt(1)))
    }

    @Test
    fun rewindThatRevisitsAStopMissedTheTop() {
        assertEquals(stop(1) to WalkEnd.LOOP, rewindFrom(2, to(1), to(5), to(2), to(1), to(5), to(2), to(1)))
    }

    @Test
    fun rewindKeepsGoingWhenTalkBackFocusesARowAgainAfterAScroll() {
        assertEquals(stop(1, "One") to null, rewindFrom(5, to(4), to(3), to(4), to(2), to(1, "One"), pauseAt(1)))
    }

    @Test
    fun rewindThatWrapsFromAPausedTopClimbsBackToIt() {
        assertEquals(stop(1, "One") to null, rewindFrom(1, to(3), to(2), to(1, "One"), pauseAt(1)))
    }

    @Test
    fun rewindThatLeavesTheWindowReportsTheExit() {
        val behind = stop(9, "Delete", windowId = 2)
        val rewound = rewind(
            stop(3, "Start"),
            100,
            { false },
            listOf(to(2, "Two"), step(moved = true, behind)).iterator()::next,
        )

        assertEquals(stop(2, "Two"), rewound.top)
        assertEquals(WalkEnd.OTHER_WINDOW, rewound.missed)
        assertEquals(behind, rewound.exit)
    }

    @Test
    fun rewindDoesNotTakeAPauseWhileTheListScrollsForTheTop() {
        val scrolls = pauseWhileTheListScrollsUnder(2)

        assertEquals(stop(1, "One") to null, rewindFrom(3, to(2, "Two"), scrolls, to(1, "One"), pauseAt(1)))
    }

    @Test
    fun rewindFindsATopThatKeepsMovingOnTheScreen() {
        val pulses = pauseWhileTheListScrollsUnder(1)
        val round = arrayOf(to(3), to(2), to(1, "One"), pulses)

        assertEquals(stop(1, "One") to null, rewindFrom(2, to(1, "One"), pulses, *round, *round))
    }

    @Test
    fun rewindGoesOnPastAPauseOnABarWhileTheListUnderItIsScrolledDown() {
        val scrolledUp = listOf(true, false).iterator()
        val script = arrayOf(pauseAt(1), to(9), to(3), to(2), to(1, "Bar"), pauseAt(1))

        assertEquals(stop(1, "Bar") to null, rewindFrom(1, *script, canScrollUp = scrolledUp::next))
        assertEquals(false, scrolledUp.hasNext())
    }

    @Test
    fun rewindTakesTheSamePauseTwiceForTheTopWhenTalkBackScrollsNothingUp() {
        val round = arrayOf(to(9), to(3), to(2), to(1, "Bar"), pauseAt(1))

        val rewound = rewindFrom(2, to(1, "Bar"), pauseAt(1), *round, *round, canScrollUp = { true })

        assertEquals(stop(1, "Bar") to null, rewound)
    }

    @Test
    fun rewindTakesAPauseWithALateHintAsTheTop() {
        val pause = step(moved = false, stop(1, "Double-tap to activate"))

        assertEquals(stop(1, "One") to null, rewindFrom(2, to(1, "One"), pause))
    }

    @Test
    fun rewindKeepsGoingAfterABusyStepThatDidNotMove() {
        val busy = step(moved = false, stop(2, "Two"), timedOut = true)

        assertEquals(stop(1, "One") to null, rewindFrom(3, to(2, "Two"), busy, to(1, "One"), pauseAt(1)))
    }

    @Test
    fun rewindTakesASecondBusyNonMoveAtTheSameStopAsTheTop() {
        val busy = step(moved = false, stop(1, "Slide 2"), timedOut = true)

        assertEquals(stop(1, "One") to null, rewindFrom(2, to(1, "One"), busy, busy))
    }

    @Test
    fun rewindTakesASilentPauseOnABusyScreenAsTheTop() {
        val busy = step(moved = false, stop(1), timedOut = true)

        assertEquals(stop(1, "One") to null, rewindFrom(2, to(1, "One"), busy))
    }

    @Test
    fun rewindReportsLostFocus() {
        assertEquals(null to WalkEnd.FOCUS_LOST, rewindFrom(2, step(moved = true, stop = null)))
    }

    @Test
    fun rewindThatRunsOutOfStepsMissedTheTop() {
        assertEquals(stop(2) to WalkEnd.MAX_STEPS, rewindFrom(4, to(3), to(2), to(1), maxSteps = 2))
    }
}
