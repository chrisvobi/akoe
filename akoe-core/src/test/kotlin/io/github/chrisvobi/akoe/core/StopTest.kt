package io.github.chrisvobi.akoe.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class StopTest {

    private fun saying(vararg speech: String) = Stop(node(1), speech.toList())

    private val talkBack16 = saying("Save", "Button", "Double-tap to activate")
    private val talkBack7 = saying("Save, Button", "Double-tap to activate.")

    @Test
    fun saysMatchesTheSameWordsWhateverTalkBackVersionGroupedThem() {
        for (stop in listOf(talkBack16, talkBack7)) {
            assertTrue(stop.says("Save"))
            assertTrue(stop.says("Save", "Button", "Double-tap to activate"))
            assertTrue(stop.says("Save, Button"))
        }
    }

    @Test
    fun saysNeedsTheTextsInOrder() {
        assertFalse(talkBack16.says("Button", "Save"))
        assertFalse(talkBack7.says("Button", "Save"))
    }

    @Test
    fun saysOnlyMatchesWholePieces() {
        assertFalse(talkBack16.says("Sav"))
        assertFalse(talkBack7.says("Button, Double"))
        assertFalse(saying("Save draft").says("Save"))
        assertTrue(saying("Checkout", "Button. disabled").says("Button", "disabled"))
    }

    @Test
    fun saysFindsALaterPieceWhenAnEarlierOneIsOnlyAPrefix() {
        assertTrue(saying("Saved", "Save").says("Save"))
    }

    @Test
    fun saysRejectsAnEmptyText() {
        assertThrows(IllegalArgumentException::class.java) { talkBack16.says("") }
        assertThrows(IllegalArgumentException::class.java) { talkBack16.says() }
    }
}
