package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.SemanticsMatcher
import io.github.chrisvobi.akoe.core.FocusedNode
import io.github.chrisvobi.akoe.core.Stop
import io.github.chrisvobi.akoe.core.describe

internal class FakeStopLookup(
    private val onScreen: Set<String> = emptySet(),
    private val describeNode: (FocusedNode) -> String = FocusedNode::describe,
) : StopLookup {
    override fun matches(stop: Stop, matcher: SemanticsMatcher) = stop.node.viewId == matcher.description

    override fun exists(matcher: SemanticsMatcher, stops: List<Stop>) =
        matcher.description in onScreen + stops.map { it.node.viewId }

    override fun describe(node: FocusedNode) = describeNode(node)

    override fun skipCause(matcher: SemanticsMatcher, stops: List<Stop>, wholeWindow: Boolean) =
        when (matcher.description) {
            "icon" -> "it has no label."
            "row" -> "TalkBack jumped over it.".takeIf { wholeWindow }
            else -> null
        }

    override fun forWalk() = this
}
