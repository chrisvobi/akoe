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
    private val seen = mutableMapOf<Int, SemanticsNode>()

    // Why: a row scrolled off-screen is disposed, so its nodes must be kept while TalkBack is on it.
    fun capture(stop: Stop) {
        val id = stop.node.composeIdInApp() ?: return
        val all = try {
            compose.onAllNodes(anyNode, useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false)
        } catch (e: ComposeNotIdleException) {
            throw AkoeEnvironmentError("Compose did not go idle while Akoe recorded the TalkBack stop.", e)
        }
        all.associateByTo(seen) { it.id }
        captured[stop] = withMergedChildren(all.filter { it.id == id })
    }

    fun matches(stop: Stop, matcher: SemanticsMatcher): Boolean {
        if (stop.node.isCompose && stop.node.composeId == null && stop.node.packageName == appPackage) {
            throw AkoeEnvironmentError(
                "The driver could not read the Compose semantics id of the node TalkBack focused, so Akoe cannot " +
                    "match it: ${stop.node}",
            )
        }
        val id = stop.node.composeIdInApp() ?: return false
        val live = compose.onAllNodes(hasId(id)).fetchSemanticsNodes(atLeastOneRootRequired = false)
        val nodes = if (live.isEmpty()) captured[stop].orEmpty() else live + unmergedNodes(id)
        return nodes.any(matcher::matches)
    }

    // Why: a Material Button's own accessibility node has no text; its merged Compose node has the label.
    fun describe(node: FocusedNode): String {
        val config = node.composeIdInApp()?.let { id ->
            // Why: this builds a failure message, so a screen that never goes idle must not replace the failure.
            try {
                compose.onAllNodes(hasId(id)).fetchSemanticsNodes(atLeastOneRootRequired = false).firstOrNull()?.config
            } catch (_: ComposeNotIdleException) {
                null
            }
        } ?: return node.describe()
        return node.copy(
            text = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") ?: node.text,
            contentDescription = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
                ?: node.contentDescription,
            viewId = config.getOrNull(SemanticsProperties.TestTag) ?: node.viewId,
        ).describe()
    }

    fun exists(matcher: SemanticsMatcher): Boolean = find(matcher) != null

    fun skipCause(matcher: SemanticsMatcher): String? {
        // Why: this builds a failure message, so a screen that never goes idle must not replace the failure.
        val node = try {
            find(matcher)
        } catch (_: ComposeNotIdleException) {
            return null
        }
        return if (node == null) "no node matched it during the walk; check the matcher." else node.skipCause()
    }

    // Why: a node in a lazy list is disposed once it scrolls away, so look in what the walk saw too.
    private fun find(matcher: SemanticsMatcher): SemanticsNode? {
        val live = listOf(false, true).firstNotNullOfOrNull { unmerged -> fetch(matcher, unmerged).firstOrNull() }
            ?: return seen.values.firstOrNull(matcher::matches)
        return fetch(hasId(live.id), useUnmergedTree = true).firstOrNull() ?: live
    }

    // Why: compose ids are unique per process only, so another app's node can share an id with one of ours.
    private fun FocusedNode.composeIdInApp(): Int? = composeId?.takeIf { packageName == appPackage }

    private fun fetch(matcher: SemanticsMatcher, useUnmergedTree: Boolean) =
        compose.onAllNodes(matcher, useUnmergedTree).fetchSemanticsNodes(atLeastOneRootRequired = false)

    private fun unmergedNodes(id: Int): List<SemanticsNode> = withMergedChildren(fetch(hasId(id), true))
}

private val anyNode = SemanticsMatcher("any node") { true }

private fun hasId(id: Int) = SemanticsMatcher("compose id $id") { it.id == id }

private fun SemanticsNode.skipCause(): String? {
    val chain = generateSequence(this) { it.parent }.toList()
    val target = chain.firstOrNull { it.config.isMergingSemanticsOfDescendants } ?: this
    return skipCause(config, chain.drop(1).map { it.config }, withMergedChildren(listOf(target)).map { it.config })
}

private fun withMergedChildren(nodes: List<SemanticsNode>): List<SemanticsNode> =
    nodes + nodes.filter { it.config.isMergingSemanticsOfDescendants }.flatMap { it.mergedChildren() }

private fun SemanticsNode.mergedChildren(): List<SemanticsNode> = if (config.isClearingSemantics) {
    emptyList()
} else {
    children.filterNot { it.config.isMergingSemanticsOfDescendants }.flatMap { listOf(it) + it.mergedChildren() }
}
