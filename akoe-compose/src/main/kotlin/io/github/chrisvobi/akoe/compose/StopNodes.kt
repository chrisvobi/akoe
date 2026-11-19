package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import io.github.chrisvobi.akoe.core.Stop

internal class StopNodes(private val compose: SemanticsNodeInteractionsProvider, private val appPackage: String) {
    private val captured = mutableMapOf<Stop, List<SemanticsNode>>()

    // Why: a row scrolled off-screen is disposed, so its nodes must be kept while TalkBack is on it.
    fun capture(stop: Stop) {
        val id = stop.composeIdInApp() ?: return
        captured[stop] = nodesOf(id)
    }

    fun matches(stop: Stop, matcher: SemanticsMatcher): Boolean {
        val id = stop.composeIdInApp() ?: return false
        val nodes = nodesOf(id).ifEmpty { captured[stop].orEmpty() }
        return nodes.any(matcher::matches)
    }

    // Why: compose ids are unique per process only, so another app's node can share an id with one of ours.
    private fun Stop.composeIdInApp(): Int? = node.composeId?.takeIf { node.packageName == appPackage }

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
