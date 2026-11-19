package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import io.github.chrisvobi.akoe.core.Stop

internal class StopNodes(private val compose: SemanticsNodeInteractionsProvider) {
    private val captured = mutableMapOf<Int, List<SemanticsNode>>()

    // Why: a row scrolled off-screen is disposed, so its nodes must be kept while TalkBack is on it.
    fun capture(stop: Stop) {
        val id = stop.node.composeId ?: return
        captured[id] = nodesOf(id)
    }

    fun matches(stop: Stop, matcher: SemanticsMatcher): Boolean {
        val id = stop.node.composeId ?: return false
        return (captured[id] ?: nodesOf(id)).any(matcher::matches)
    }

    private fun nodesOf(id: Int): List<SemanticsNode> {
        val merged = compose.onAllNodes(SemanticsMatcher("compose id $id") { it.id == id })
        val children = compose.onAllNodes(
            SemanticsMatcher("merged into compose id $id") { it.id != id && it.mergingAncestor()?.id == id },
            useUnmergedTree = true,
        )
        return merged.fetchSemanticsNodes(atLeastOneRootRequired = false) +
            children.fetchSemanticsNodes(atLeastOneRootRequired = false)
    }
}

private fun SemanticsNode.mergingAncestor(): SemanticsNode? = if (config.isMergingSemanticsOfDescendants) {
    this
} else {
    parent?.takeUnless { it.config.isClearingSemantics }?.mergingAncestor()
}
