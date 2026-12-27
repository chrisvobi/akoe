package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.semantics.AccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkipCauseTest {

    private fun config(
        merging: Boolean = false,
        clearing: Boolean = false,
        block: SemanticsConfiguration.() -> Unit = {},
    ) = SemanticsConfiguration().apply {
        isMergingSemanticsOfDescendants = merging
        isClearingSemantics = clearing
        block()
    }

    private fun SemanticsConfiguration.text(text: String) {
        set(SemanticsProperties.Text, listOf(AnnotatedString(text)))
    }

    private fun SemanticsConfiguration.clickable() {
        set(SemanticsActions.OnClick, AccessibilityAction(null) { true })
    }

    private fun causeOf(node: SemanticsConfiguration, vararg parents: SemanticsConfiguration) =
        skipCause(node, parents.toList(), listOf(node)).orEmpty()

    @Test
    fun anUnlabeledClickableNodeHasNothingToSay() {
        val icon = config(merging = true) { clickable() }

        val cause = skipCause(icon, emptyList(), listOf(icon, config()))

        assertTrue(cause, cause!!.startsWith("it can be clicked but has no text or contentDescription"))
    }

    @Test
    fun aNodeThatClearsItsOwnSemanticsHasNothingToRead() {
        assertTrue(causeOf(config(clearing = true)).startsWith("it clears its semantics with clearAndSetSemantics"))
    }

    @Test
    fun aNodeUnderAClearingParentIsNeverSeenAndTheParentsLabelIsNamed() {
        val card = config(clearing = true) {
            set(SemanticsProperties.ContentDescription, listOf("Cleared card"))
        }

        assertEquals(
            "a parent replaces its children's semantics with clearAndSetSemantics, so TalkBack never sees this " +
                "node; it reads the parent as \"Cleared card\" instead.",
            causeOf(config { text("Hidden") }, config(), card),
        )
    }

    @Test
    fun aHiddenNodeIsNamedEvenWithALabel() {
        val hidden = config {
            text("Decoration")
            set(SemanticsPropertyKey<Unit>("HideFromAccessibility"), Unit)
        }

        assertEquals("it is hidden from accessibility (hideFromAccessibility or invisibleToUser).", causeOf(hidden))
    }

    @Test
    fun aNodeWithNoLabelAndNoActionHasNothingToFocus() {
        assertTrue(causeOf(config()).startsWith("it has no text, contentDescription or click action"))
    }

    @Test
    fun aLabelInAMergedChildIsEnoughSoThereIsNoGuess() {
        val button = config(merging = true) { clickable() }

        assertNull(skipCause(button, emptyList(), listOf(button, config { text("Save") })))
    }

    @Test
    fun talkBackJumpedOverRowsWhenItSkippedSeveralWholeRowsOfAList() {
        val rows = listOf(setOf(10, 11), setOf(20, 21), setOf(30, 31), setOf(40, 41))

        assertTrue(jumpedOver(node = 21, rows, visited = listOf(11, 40)))
        assertFalse("only one row", jumpedOver(node = 21, rows, visited = listOf(11, 30, 40)))
        assertFalse("part of a read row", jumpedOver(node = 10, rows, visited = listOf(11, 40)))
        assertFalse("never in the list", jumpedOver(node = 21, rows, visited = listOf(1, 2)))
        assertFalse("not in a list", jumpedOver(node = 21, emptyList(), visited = listOf(11)))
    }
}
