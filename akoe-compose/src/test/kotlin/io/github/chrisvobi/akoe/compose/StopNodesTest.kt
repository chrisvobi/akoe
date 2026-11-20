package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.junit4.android.ComposeNotIdleException
import io.github.chrisvobi.akoe.core.AkoeEnvironmentError
import io.github.chrisvobi.akoe.core.Bounds
import io.github.chrisvobi.akoe.core.FocusedNode
import io.github.chrisvobi.akoe.core.Stop
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class StopNodesTest {

    private val notIdle = ComposeNotIdleException("not idle", null)

    private val compose = object : SemanticsNodeInteractionsProvider {
        override fun onNode(matcher: SemanticsMatcher, useUnmergedTree: Boolean): SemanticsNodeInteraction =
            throw notIdle

        override fun onAllNodes(
            matcher: SemanticsMatcher,
            useUnmergedTree: Boolean,
        ): SemanticsNodeInteractionCollection = throw notIdle
    }

    @Test
    fun reportsComposeNotGoingIdleAsAnEnvironmentError() {
        val node = FocusedNode(1, null, "app", null, null, null, Bounds(0, 0, 1, 1), 0, composeId = 7)
        val stopNodes = StopNodes(compose, "app")

        val error = assertThrows(AkoeEnvironmentError::class.java) {
            stopNodes.capture(Stop(node, emptyList()))
        }

        assertSame(notIdle, error.cause)
    }

    @Test
    fun aComposeNodeWhoseIdTheDriverCouldNotReadIsAnEnvironmentError() {
        val node = FocusedNode(1, null, "app", null, null, null, Bounds(0, 0, 1, 1), 0, isCompose = true)

        assertThrows(AkoeEnvironmentError::class.java) {
            StopNodes(compose, "app").matches(Stop(node, emptyList()), SemanticsMatcher("any") { true })
        }
    }
}
