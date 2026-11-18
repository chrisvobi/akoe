package io.github.chrisvobi.audroid.driver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StrokeTest {

    @Test
    fun swipeRightCrossesTheMiddleOfTheScreenLeftToRight() {
        assertEquals(listOf(Stroke(200f, 1000f, 800f, 1000f, 0, 200)), swipeStrokes("right", 1000, 2000, 200))
    }

    @Test
    fun swipeDirectionsMoveTheExpectedWay() {
        assertEquals(Stroke(800f, 1000f, 200f, 1000f, 0, 200), swipeStrokes("left", 1000, 2000, 200)!!.single())
        assertEquals(Stroke(500f, 600f, 500f, 1400f, 0, 200), swipeStrokes("down", 1000, 2000, 200)!!.single())
        assertEquals(Stroke(500f, 1400f, 500f, 600f, 0, 200), swipeStrokes("up", 1000, 2000, 200)!!.single())
    }

    @Test
    fun unknownSwipeDirectionHasNoStrokes() {
        assertNull(swipeStrokes("sideways", 1000, 2000, 200))
    }

    @Test
    fun doubleTapIsTwoTapsAtTheCentreSeparatedByTheGap() {
        assertEquals(
            listOf(
                Stroke(500f, 1000f, 500f, 1000f, 0, TAP_MS),
                Stroke(500f, 1000f, 500f, 1000f, TAP_MS + DOUBLE_TAP_GAP_MS, TAP_MS),
            ),
            doubleTapStrokes(1000, 2000),
        )
    }
}
