package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.junit4.android.ComposeNotIdleException
import io.github.chrisvobi.akoe.core.AkoeEnvironmentError
import io.github.chrisvobi.akoe.core.FocusedNode
import io.github.chrisvobi.akoe.core.Stop
import io.github.chrisvobi.akoe.core.describe

internal class StopNodes(private val compose: SemanticsNodeInteractionsProvider, private val appPackage: String) {
    private val captured = mutableMapOf<Stop, List<SemanticsNode>>()

    // Why: a row scrolled off-screen is disposed, so its nodes must be kept while TalkBack is on it.
    fun capture(stop: Stop) {
        val id = stop.composeIdInApp() ?: return
        captured[stop] = try {
            unmergedNodes(id)
        } catch (e: ComposeNotIdleException) {
            throw AkoeEnvironmentError("Compose did not go idle while Akoe recorded the TalkBack stop.", e)
        }
    }

    fun matches(stop: Stop, matcher: SemanticsMatcher): Boolean {
        if (stop.node.isCompose && stop.node.composeId == null && stop.node.packageName == appPackage) {
            throw AkoeEnvironmentError(
                "The driver could not read the Compose semantics id of the node TalkBack focused, so Akoe cannot " +
                    "match it: ${stop.node}",
            )
        }
        val id = stop.composeIdInApp() ?: return false
        val live = compose.onAllNodes(hasId(id)).fetchSemanticsNodes(atLeastOneRootRequired = false)
        val nodes = if (live.isEmpty()) captured[stop].orEmpty() else live + unmergedNodes(id)
        return nodes.any(matcher::matches)
    }

    // Why: a Material Button's own accessibility node has no text; its merged Compose node has the label.
    fun describe(node: FocusedNode): String {
        val config = node.composeId?.takeIf { node.packageName == appPackage }?.let { id ->
            compose.onAllNodes(hasId(id)).fetchSemanticsNodes(atLeastOneRootRequired = false).firstOrNull()?.config
        }
        return listOfNotNull(
            config?.getOrNull(SemanticsProperties.Text)?.joinToString(" ")?.let { "text \"$it\"" },
            config?.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
                ?.let { "contentDescription \"$it\"" },
            config?.getOrNull(SemanticsProperties.Role)?.let { "role $it" },
            config?.getOrNull(SemanticsProperties.TestTag)?.let { "testTag '$it'" },
        ).ifEmpty { listOf(node.describe()) }.joinToString(", ")
    }

    fun exists(matcher: SemanticsMatcher): Boolean = listOf(false, true).any { unmerged ->
        compose.onAllNodes(matcher, unmerged).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    }

    // Why: compose ids are unique per process only, so another app's node can share an id with one of ours.
    private fun Stop.composeIdInApp(): Int? = node.composeId?.takeIf { node.packageName == appPackage }

    private fun unmergedNodes(id: Int): List<SemanticsNode> {
        val query = compose.onAllNodes(hasId(id), useUnmergedTree = true)
        val nodes = query.fetchSemanticsNodes(atLeastOneRootRequired = false)
        return nodes + nodes.filter { it.config.isMergingSemanticsOfDescendants }.flatMap { it.mergedChildren() }
    }
}

private fun hasId(id: Int) = SemanticsMatcher("compose id $id") { it.id == id }

private fun SemanticsNode.mergedChildren(): List<SemanticsNode> = if (config.isClearingSemantics) {
    emptyList()
} else {
    children.filterNot { it.config.isMergingSemanticsOfDescendants }.flatMap { listOf(it) + it.mergedChildren() }
}
