package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.SemanticsMatcher
import io.github.chrisvobi.akoe.core.AkoeAssertionError
import io.github.chrisvobi.akoe.core.AkoeEnvironmentError
import io.github.chrisvobi.akoe.core.Bounds
import io.github.chrisvobi.akoe.core.FocusedNode
import io.github.chrisvobi.akoe.core.Stop
import io.github.chrisvobi.akoe.core.Walk
import io.github.chrisvobi.akoe.core.WalkEnd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenWalkTest {

    private fun stop(tag: String, vararg speech: String) =
        Stop(FocusedNode(tag.hashCode(), tag, "app", null, null, null, Bounds(0, 0, 1, 1), 0), speech.toList())

    private val back = stop("back", "Back", "Button")
    private val title = stop("title", "Cart")
    private val search = stop("search", "Search", "Button", "Double-tap to activate")

    private fun tag(tag: String) = SemanticsMatcher(tag) { false }

    private fun walkOf(
        vararg stops: Stop,
        end: WalkEnd = WalkEnd.EDGE_THEN_WRAP,
        onScreen: Set<String> = setOf(),
        exit: Stop? = null,
    ) = ScreenWalk(Walk(stops.toList(), end, exit), FakeStopLookup(onScreen))

    private fun failure(assertion: () -> Unit): String =
        assertThrows(AkoeAssertionError::class.java, assertion).message!!

    private fun assertFailure(prefix: String, assertion: () -> Unit) {
        val message = failure(assertion)
        assertTrue(message, message.startsWith(prefix))
    }

    @Test
    fun assertionsChainOnAWalkThatPasses() {
        val walk = walkOf(back, title, search, onScreen = setOf("icon"))

        walk.assertReaches(tag("search"))
            .assertSkips(tag("icon"))
            .assertOrder(tag("back"), tag("search"))
            .assertStopsSpeak("Back", "Cart", "Search")
            .assertStaysInWindow()
    }

    @Test
    fun assertReachesFailsWithTheWalkInTheMessage() {
        val message = failure { walkOf(back, title).assertReaches(tag("search")) }

        assertEquals(
            "TalkBack never stopped at search.\nThe walk ended EDGE_THEN_WRAP after 2 stops:\n" +
                "  1. [\"Back\", \"Button\"]\n  2. [\"Cart\"]",
            message,
        )
    }

    @Test
    fun assertReachesNamesTheLikelyCauseAsAGuess() {
        assertFailure(
            "TalkBack never stopped at icon.\n" +
                "Likely cause (Akoe's guess from the Compose semantics, not TalkBack's): it has no label.\n" +
                "The walk ended",
        ) { walkOf(back).assertReaches(tag("icon")) }
    }

    @Test
    fun assertReachesOnAnIncompleteWalkSaysSo() {
        assertFailure("TalkBack never stopped at search. The walk did not cover the whole window.") {
            walkOf(back, end = WalkEnd.LOOP).assertReaches(tag("search"))
        }
    }

    @Test
    fun assertReachesPassesOnAnIncompleteWalkThatReachedTheNode() {
        walkOf(back, title, end = WalkEnd.STUCK).assertReaches(tag("title"))
    }

    @Test
    fun assertSkipsFailsWhenTalkBackStoppedThere() {
        assertFailure("TalkBack stopped at title (stop 2), expected it to skip it.") {
            walkOf(back, title).assertSkips(tag("title"))
        }
    }

    @Test
    fun assertSkipsFailsWhenNoNodeMatches() {
        assertFailure("No node matched icon during the walk") { walkOf(back).assertSkips(tag("icon")) }
    }

    @Test
    fun wholeWindowAssertionsFailOnEveryIncompleteEnd() {
        (WalkEnd.entries - WalkEnd.EDGE_THEN_WRAP - WalkEnd.WRAP - WalkEnd.MAX_STEPS).forEach { end ->
            val walk = walkOf(back, title, end = end, onScreen = setOf("icon"))

            assertFailure("assertSkips needs a walk of the whole window, but this one ended $end.") {
                walk.assertSkips(tag("icon"))
            }
            assertFailure("assertOrder needs a walk of the whole window") {
                walk.assertOrder(tag("back"), tag("title"))
            }
            assertFailure("assertStopsSpeak needs a walk of the whole window") {
                walk.assertStopsSpeak("Back", "Cart")
            }
            assertFailure("assertStaysInWindow needs a walk of the whole window") { walk.assertStaysInWindow() }
        }
    }

    @Test
    fun wholeWindowAssertionsOnAWalkOutOfStepsAreAnEnvironmentError() {
        val walk = walkOf(back, title, end = WalkEnd.MAX_STEPS, onScreen = setOf("icon"))

        listOf(
            { walk.assertSkips(tag("icon")) },
            { walk.assertOrder(tag("back"), tag("title")) },
            { walk.assertStopsSpeak("Back", "Cart") },
            { walk.assertStaysInWindow() },
        ).forEach { assertion ->
            val message = assertThrows(AkoeEnvironmentError::class.java) { assertion() }.message!!
            assertTrue(message, message.contains("raise maxSteps."))
        }
    }

    @Test
    fun assertStaysInWindowNamesTheStopInTheOtherWindow() {
        val behind = Stop(
            FocusedNode(7, null, "app", "android.view.View", "Delete", null, Bounds(0, 0, 1, 1), 1),
            listOf("Delete"),
        )

        assertFailure(
            "Expected TalkBack to stay in the window, it moved to another window: text \"Delete\", " +
                "saying [\"Delete\"].",
        ) { walkOf(back, title, end = WalkEnd.OTHER_WINDOW, exit = behind).assertStaysInWindow() }
    }

    @Test
    fun assertSkipsPassesOnAWrapWithoutAnEdgePause() {
        walkOf(back, end = WalkEnd.WRAP, onScreen = setOf("icon")).assertSkips(tag("icon"))
    }

    @Test
    fun assertOrderFailsWhenTheNodesComeInAnotherOrder() {
        assertFailure("Expected TalkBack to reach search, back in this order, it reached them at stops [3, 1].") {
            walkOf(back, title, search).assertOrder(tag("search"), tag("back"))
        }
    }

    @Test
    fun assertOrderFailsWhenANodeWasNotReached() {
        assertFailure("TalkBack never stopped at search.") {
            walkOf(back, title).assertOrder(tag("back"), tag("search"))
        }
    }

    @Test
    fun assertStopsSpeakFailsOnAnExtraStopOrADifferentText() {
        val walk = walkOf(back, title)

        assertFailure(
            "Expected the walk's stops to say [\"Back\"], but assertStopsSpeak needs one text for every stop of " +
                "the walk (texts: 1, stops: 2). To check a single stop, use stopFor(matcher).assertSpeech(text).",
        ) { walk.assertStopsSpeak("Back") }
        assertFailure(
            "Expected the walk's stops to say [\"Back\", \"Basket\"]",
        ) { walk.assertStopsSpeak("Back", "Basket") }
    }

    @Test
    fun aWalkPrintsWhatTalkBackSaidAtEveryStop() {
        assertEquals(
            "The walk ended EDGE_THEN_WRAP after 2 stops:\n  1. [\"Back\", \"Button\"]\n  2. [\"Cart\"]",
            walkOf(back, title).toString(),
        )
    }

    @Test
    fun aWalkThatLeftTheWindowPrintsWhereItWent() {
        val key = FocusedNode(7, null, "ime", "Key", "q", null, Bounds(0, 0, 1, 1), 1, isKeyboard = true)
        val walk = walkOf(title, end = WalkEnd.OTHER_WINDOW, exit = Stop(key, listOf("Q", "Double-tap to type")))
        val left = "The walk ended OTHER_WINDOW after 1 stops:\n  1. [\"Cart\"]\nIt moved to another window: " +
            "text \"q\", in the on-screen keyboard, saying [\"Q\", \"Double-tap to type\"]"

        assertEquals(left, walk.toString())
        assertTrue(failure { walk.assertReaches(tag("search")) }.endsWith(left))
    }

    @Test
    fun onlyAWholeWalkCanHaveJumpedOverRows() {
        assertTrue("jumped" in failure { walkOf(back).assertReaches(tag("row")) })
        assertTrue("jumped" !in failure { walkOf(back, end = WalkEnd.LOOP).assertReaches(tag("row")) })
    }

    @Test
    fun stopForReturnsTheStopForSpeechAssertions() {
        val walk = walkOf(back, title, search)

        assertSame(search, walk.stopFor(tag("search")).assertSpeech("Search", "Double-tap to activate"))
    }

    @Test
    fun speechAssertionsPassWhenAnOlderTalkBackSaysTheSameWordsInFewerTexts() {
        val olderBack = stop("back", "Back, Button", "Double-tap to activate.")

        walkOf(olderBack, title).assertStopsSpeak("Back", "Cart")
        olderBack.assertSpeech("Back", "Button")
    }

    @Test
    fun assertSpeechNeedsTheUtterancesInOrder() {
        assertEquals(
            "Expected TalkBack to say [\"Button\", \"Search\"] in this order, " +
                "it said [\"Search\", \"Button\", \"Double-tap to activate\"].",
            failure { search.assertSpeech("Button", "Search") },
        )
    }
}
