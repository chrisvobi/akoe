package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.android.ComposeNotIdleException
import io.github.chrisvobi.akoe.core.AkoeEnvironmentError
import io.github.chrisvobi.akoe.core.FocusedNode
import io.github.chrisvobi.akoe.core.Stop
import io.github.chrisvobi.akoe.core.describe
import java.util.IdentityHashMap

internal interface StopLookup {
    fun matches(stop: Stop, matcher: SemanticsMatcher): Boolean

    fun exists(matcher: SemanticsMatcher, stops: List<Stop>): Boolean

    fun describe(node: FocusedNode): String

    fun skipCause(matcher: SemanticsMatcher, stops: List<Stop>, wholeWindow: Boolean): String?

    fun forWalk(): StopLookup
}

internal class StopNodes(
    private val fetch: (useUnmergedTree: Boolean) -> Tree,
    private val appPackage: String,
    // Why: keyed by instance, so two walks of an unchanged screen, whose stops are equal, keep their own trees.
    private val captured: IdentityHashMap<Stop, Tree> = IdentityHashMap(),
    private val walkScreen: Screen? = null,
) : StopLookup {

    // Why: a row scrolled off-screen is disposed, so its nodes must be kept while TalkBack is on it.
    fun capture(stop: Stop) {
        stop.node.composeIdInApp() ?: return
        captured[stop] = notIdleIsEnvironment("recorded the TalkBack stop") { fetch(true) }
    }

    // Why: a walk's assertions never move TalkBack, so it reads the screen once instead of per stop and matcher.
    override fun forWalk(): StopLookup =
        StopNodes(fetch, appPackage, captured, notIdleIsEnvironment("read the walked screen", ::read))

    override fun matches(stop: Stop, matcher: SemanticsMatcher): Boolean {
        if (stop.node.isCompose && stop.node.composeId == null && stop.node.packageName == appPackage) {
            throw AkoeEnvironmentError(
                "The driver could not read the Compose semantics id of the node TalkBack focused, so Akoe cannot " +
                    "match it: ${stop.node}",
            )
        }
        val id = stop.node.composeIdInApp() ?: return false
        val screen = walkScreen ?: read()
        val nodes = screen.merged[id]?.let { listOf(it) + screen.unmerged.withMergedChildren(id) }
            ?: captured[stop]?.withMergedChildren(id).orEmpty()
        return nodes.any(matcher::matches)
    }

    // Why: a Material Button's own accessibility node has no text; its merged Compose node has the label.
    override fun describe(node: FocusedNode): String {
        val config = node.composeIdInApp()?.let { id ->
            // Why: this builds a failure message, so a screen that never goes idle must not replace the failure.
            try {
                (walkScreen?.merged ?: fetch(false))[id]?.config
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

    override fun exists(matcher: SemanticsMatcher, stops: List<Stop>): Boolean = find(matcher, stops) != null

    override fun skipCause(matcher: SemanticsMatcher, stops: List<Stop>, wholeWindow: Boolean): String? {
        // Why: this builds a failure message, so a screen that never goes idle must not replace the failure.
        val found = try {
            find(matcher, stops)
        } catch (_: ComposeNotIdleException) {
            return null
        }
        return if (found == null) NOTHING_MATCHED else found.first.cause(found.second, stops, wholeWindow)
    }

    private fun Tree.cause(node: SemanticsNode, stops: List<Stop>, wholeWindow: Boolean): String? {
        val visited = stops.mapNotNull { it.node.composeIdInApp() }
        // Why: only a few of the rows TalkBack jumped over are on screen at the same stop.
        val rows = listAround(node)?.let { list ->
            (stops.mapNotNull(captured::get) + this).map { it.rowsOf(list) }.reduce { all, more -> all + more }
        }
        return guessCause(node)
            ?: JUMPED_OVER.takeIf { wholeWindow && jumpedOver(node.id, rows.orEmpty().values, visited) }
    }

    // Why: a node in a lazy list is disposed once it scrolls away, so look in the trees seen at the walk's stops too.
    private fun find(matcher: SemanticsMatcher, stops: List<Stop>): Pair<Tree, SemanticsNode>? {
        val (merged, unmerged) = walkScreen ?: read()
        val node = merged.nodes.firstOrNull(matcher::matches) ?: unmerged.nodes.firstOrNull(matcher::matches)
        if (node != null) return unmerged to (unmerged[node.id] ?: node)
        return stops.firstNotNullOfOrNull { stop ->
            captured[stop]?.let { tree -> tree.nodes.firstOrNull(matcher::matches)?.let { tree to it } }
        }
    }

    private fun read() = Screen(fetch(false), fetch(true))

    // Why: compose ids are unique per process only, so another app's node can share an id with one of ours.
    private fun FocusedNode.composeIdInApp(): Int? = composeId?.takeIf { packageName == appPackage }
}

internal data class Screen(val merged: Tree, val unmerged: Tree)

private fun <T> notIdleIsEnvironment(doing: String, block: () -> T): T = try {
    block()
} catch (e: ComposeNotIdleException) {
    throw AkoeEnvironmentError("Compose did not go idle while Akoe $doing.", e)
}

// Why: a lazy list reuses a gone row's LayoutNode, which SemanticsNode reads relations from, so record them now.
internal class Tree(val nodes: List<SemanticsNode>) {
    private val byId = nodes.associateBy { it.id }
    private val childIds = nodes.associate { node -> node.id to node.children.map { it.id } }
    private val parentIds = childIds.flatMap { (parent, children) -> children.map { it to parent } }.toMap()

    operator fun get(id: Int): SemanticsNode? = byId[id]

    fun withMergedChildren(id: Int): List<SemanticsNode> = byId[id]?.let(::withMergedChildren).orEmpty()

    private fun withMergedChildren(node: SemanticsNode): List<SemanticsNode> =
        listOf(node) + if (node.config.isMergingSemanticsOfDescendants) mergedChildren(node) else emptyList()

    fun listAround(node: SemanticsNode): Int? =
        chain(node).drop(1).firstOrNull { SemanticsActions.ScrollBy in it.config }?.id

    fun rowsOf(list: Int): Map<Int, Set<Int>> = byId[list]?.let(::children).orEmpty().associate { it.id to idsIn(it) }
        .filterValues { ids -> ids.any { byId[it]?.config?.label() != null } }

    private fun idsIn(node: SemanticsNode): Set<Int> = setOf(node.id) + children(node).flatMap(::idsIn)

    private fun chain(node: SemanticsNode) = generateSequence(node) { parentIds[it.id]?.let(byId::get) }.toList()

    fun guessCause(node: SemanticsNode): String? {
        val chain = chain(node)
        val target = chain.firstOrNull { it.config.isMergingSemanticsOfDescendants } ?: node
        return skipCause(node.config, chain.drop(1).map { it.config }, withMergedChildren(target).map { it.config })
    }

    private fun children(node: SemanticsNode) = childIds[node.id].orEmpty().mapNotNull(byId::get)

    private fun mergedChildren(node: SemanticsNode): List<SemanticsNode> = if (node.config.isClearingSemantics) {
        emptyList()
    } else {
        children(node)
            .filterNot { it.config.isMergingSemanticsOfDescendants }
            .flatMap { listOf(it) + mergedChildren(it) }
    }
}

private const val NOTHING_MATCHED =
    "no node matched it during the walk: the matcher is wrong, or the walk never got there."

private const val JUMPED_OVER =
    "TalkBack jumped over several rows of the list it is in, which happens when a list takes long to scroll. The " +
        "Compose test rule slows scrolling down: pass NoAnimations to it and run the test again."
