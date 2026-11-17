package io.github.chrisvobi.audroid.driver

internal data class Stroke(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val startMs: Long,
    val durationMs: Long,
)

internal const val TAP_MS = 50L
internal const val DOUBLE_TAP_GAP_MS = 100L

private const val SWIPE_HALF_WIDTH = 0.3f
private const val SWIPE_HALF_HEIGHT = 0.2f

internal fun swipeStrokes(direction: String, width: Int, height: Int, durationMs: Long): List<Stroke>? {
    val cx = width / 2f
    val cy = height / 2f
    val dx = width * SWIPE_HALF_WIDTH
    val dy = height * SWIPE_HALF_HEIGHT
    val stroke = when (direction) {
        "right" -> Stroke(cx - dx, cy, cx + dx, cy, 0, durationMs)
        "left" -> Stroke(cx + dx, cy, cx - dx, cy, 0, durationMs)
        "down" -> Stroke(cx, cy - dy, cx, cy + dy, 0, durationMs)
        "up" -> Stroke(cx, cy + dy, cx, cy - dy, 0, durationMs)
        else -> return null
    }
    return listOf(stroke)
}

internal fun doubleTapStrokes(width: Int, height: Int): List<Stroke> {
    val cx = width / 2f
    val cy = height / 2f
    return listOf(
        Stroke(cx, cy, cx, cy, 0, TAP_MS),
        Stroke(cx, cy, cx, cy, TAP_MS + DOUBLE_TAP_GAP_MS, TAP_MS),
    )
}
