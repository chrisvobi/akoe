package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.MotionDurationScale

/**
 * Turns Compose animations off when passed to a Compose test rule, for a test in which TalkBack skips rows of a long
 * list: `createAndroidComposeRule<MainActivity>(NoAnimations)`.
 *
 * TalkBack skips rows when a scroll takes long, and a Compose test rule slows the scroll animation down. Such a test
 * does not show what TalkBack does while something is animating, and rows that are very slow to compose can still be
 * skipped.
 */
public object NoAnimations : MotionDurationScale {
    override val scaleFactor: Float get() = 0f
}
