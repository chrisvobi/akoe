package io.github.chrisvobi.akoe.driver

internal interface Device {
    val screenWidth: Int
    val screenHeight: Int

    fun dispatch(strokes: List<Stroke>): String

    fun focused(): Map<String, Any?>?

    fun canScroll(up: Boolean): Boolean

    fun focusByTestTag(tag: String): TagFocus
}

internal sealed interface TagFocus {
    data class Focused(val node: Map<String, Any?>) : TagFocus

    data object Missing : TagFocus

    data object Refused : TagFocus
}
