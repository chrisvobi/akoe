package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.android.ComposeNotIdleException
import androidx.compose.ui.text.AnnotatedString
import io.github.chrisvobi.akoe.core.AkoeEnvironmentError
import io.github.chrisvobi.akoe.core.Bounds
import io.github.chrisvobi.akoe.core.FocusedNode
import io.github.chrisvobi.akoe.core.Stop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class StopNodesTest {

    private val notIdle = ComposeNotIdleException("not idle", null)

    private val row = FocusedNode(1, "row", "app", null, null, null, Bounds(0, 0, 1, 1), 0, composeId = 7)

    private var screen = emptyList<SemanticsNode>()
    private var fetches = 0
    private val stopNodes = StopNodes({ Tree(screen).also { fetches++ } }, "app")

    // Why: SemanticsNode and LayoutNode have internal constructors; a JVM test has no composition to fetch them from.
    private fun semanticsNode(id: Int, text: String): SemanticsNode {
        val layoutNode = Class.forName("androidx.compose.ui.node.LayoutNode")
            .getConstructor(Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            .newInstance(false, id)
        val config = SemanticsConfiguration().apply { set(SemanticsProperties.Text, listOf(AnnotatedString(text))) }
        return SemanticsNode::class.java.constructors.single { it.parameterCount == 4 }
            .newInstance(object : Modifier.Node() {}, false, layoutNode, config) as SemanticsNode
    }

    private fun stopAt(text: String) = Stop(row, listOf("Row")).also {
        screen = listOf(semanticsNode(7, text))
        stopNodes.capture(it)
    }

    @Test
    fun twoWalksOfTheSameScreenEachReadTheirOwnCapture() {
        val first = stopAt("Old")
        screen = emptyList()
        val firstWalk = stopNodes.forWalk()
        val second = stopAt("New")
        screen = emptyList()
        val secondWalk = stopNodes.forWalk()

        assertEquals(first, second)
        assertTrue(firstWalk.matches(first, hasText("Old")))
        assertFalse(firstWalk.matches(first, hasText("New")))
        assertTrue(secondWalk.matches(second, hasText("New")))
    }

    @Test
    fun aWalkReadsTheScreenOnceForAllItsStopsAndMatchers() {
        val stops = List(3) { stopAt("Item") }
        fetches = 0
        val walk = stopNodes.forWalk()

        stops.forEach { stop -> listOf("Item", "Other").forEach { walk.matches(stop, hasText(it)) } }
        walk.exists(hasText("Other"), stops)

        assertEquals(2, fetches)
    }

    @Test
    fun aSessionReadsTheScreenAgainForEachMatch() {
        val stop = stopAt("Old")
        screen = listOf(semanticsNode(7, "New"))

        assertTrue(stopNodes.matches(stop, hasText("New")))
        screen = listOf(semanticsNode(7, "Newer"))
        assertTrue(stopNodes.matches(stop, hasText("Newer")))
    }

    @Test
    fun reportsComposeNotGoingIdleAsAnEnvironmentError() {
        val error = assertThrows(AkoeEnvironmentError::class.java) {
            StopNodes({ throw notIdle }, "app").capture(Stop(row, emptyList()))
        }

        assertSame(notIdle, error.cause)
    }

    @Test
    fun aComposeNodeWhoseIdTheDriverCouldNotReadIsAnEnvironmentError() {
        val node = FocusedNode(1, null, "app", null, null, null, Bounds(0, 0, 1, 1), 0, isCompose = true)

        assertThrows(AkoeEnvironmentError::class.java) {
            stopNodes.matches(Stop(node, emptyList()), SemanticsMatcher("any") { true })
        }
    }
}
