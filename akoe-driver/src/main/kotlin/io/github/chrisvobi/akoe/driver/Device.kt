package io.github.chrisvobi.akoe.driver

internal interface Device {
    val screenWidth: Int
    val screenHeight: Int

    fun dispatch(strokes: List<Stroke>): String

    fun focused(): Map<String, Any?>?

    fun focusByTestTag(tag: String): Map<String, Any?>?
}
