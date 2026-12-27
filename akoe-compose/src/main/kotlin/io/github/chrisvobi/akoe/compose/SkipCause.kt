package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull

internal fun skipCause(
    node: SemanticsConfiguration,
    parents: List<SemanticsConfiguration>,
    read: List<SemanticsConfiguration>,
): String? {
    val clearing = parents.firstOrNull { it.isClearingSemantics }
    return when {
        node.isHidden() || read.first().isHidden() ->
            "it is hidden from accessibility (hideFromAccessibility or invisibleToUser)."

        clearing != null ->
            "a parent replaces its children's semantics with clearAndSetSemantics, so TalkBack never sees this node" +
                (clearing.label()?.let { "; it reads the parent as \"$it\" instead." } ?: ".")

        read.any { it.label() != null } -> null

        read.first().isClearingSemantics ->
            "it clears its semantics with clearAndSetSemantics and sets no text or contentDescription, so TalkBack " +
                "has nothing to read."

        read.any { SemanticsActions.OnClick in it } ->
            "it can be clicked but has no text or contentDescription, so TalkBack has nothing to say for it. Give " +
                "it a contentDescription."

        else -> "it has no text, contentDescription or click action, so TalkBack has nothing to focus."
    }
}

// Why: a row the app hides is skipped on its own; TalkBack losing its place after a scroll skips several whole rows.
internal fun jumpedOver(node: Int, rows: Collection<Set<Int>>, visited: List<Int>): Boolean {
    val skipped = rows.filter { row -> row.none(visited::contains) }
    return skipped.size in 2..<rows.size && skipped.any { node in it }
}

// Why: HideFromAccessibility only exists from Compose 1.8; akoe-compose builds against 1.7.
private fun SemanticsConfiguration.isHidden() =
    any { it.key.name == "HideFromAccessibility" || it.key.name == "InvisibleToUser" }

internal fun SemanticsConfiguration.label(): String? = listOfNotNull(
    getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "),
    getOrNull(SemanticsProperties.Text)?.joinToString(" "),
    getOrNull(SemanticsProperties.EditableText)?.text,
    getOrNull(SemanticsProperties.StateDescription),
    getOrNull(SemanticsProperties.ToggleableState)?.name,
).firstOrNull { it.isNotBlank() }
