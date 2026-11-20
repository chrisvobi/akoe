package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.compose.ScreenWalk
import io.github.chrisvobi.akoe.core.Stop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NodeMatchingTest {

    @get:Rule
    val akoe = AkoeRule(createAndroidComposeRule<MatchingActivity>())

    private fun ScreenWalk.onlyStop(matcher: SemanticsMatcher): Stop {
        val matching = stops.filter { akoe.matches(it, matcher) }
        assertEquals("${matcher.description} in ${stops.map { it.speech }}", 1, matching.size)
        return matching.single()
    }

    @Test
    fun matchesATaggedNode() {
        val stop = akoe.walkScreen().onlyStop(hasTestTag("save"))

        assertTrue(stop.speech.toString(), "Save" in stop.speech)
    }

    @Test
    fun matchesAMergedCardByItsOwnTextAndByAChildTag() {
        val walk = akoe.walkScreen()

        val card = walk.onlyStop(hasText("Mathematician"))

        assertEquals(card, walk.onlyStop(hasTestTag("card-subtitle")))
        assertTrue(card.speech.toString(), card.speech.any { "Ada Lovelace" in it })
    }

    @Test
    fun doesNotMatchAChildWhoseSemanticsTheParentClears() {
        val walk = akoe.walkScreen()

        walk.onlyStop(hasContentDescription("Cleared card"))
        assertTrue(walk.stops.none { akoe.matches(it, hasText("Hidden")) })
    }

    @Test
    fun matchesAnUntaggedNode() {
        val stop = akoe.walkScreen().onlyStop(hasText("Plain text"))

        assertNull(stop.node.viewId)
    }

    @Test
    fun matchesADialogButtonWhoseTagTalkBackCannotSee() {
        akoe.session {
            focusOnTag("open-dialog")
            activate()
        }

        val walk = akoe.walkScreen()

        val confirm = walk.onlyStop(hasTestTag("confirm"))
        assertNull(confirm.node.viewId)
        assertTrue(akoe.matches(confirm, hasText("Confirm") and hasClickAction()))
    }
}
