package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chrisvobi.akoe.core.AkoeConfig
import io.github.chrisvobi.akoe.core.AkoeDevice
import io.github.chrisvobi.akoe.core.AkoeSession
import io.github.chrisvobi.akoe.core.DEFAULT_MAX_WALK_STEPS
import io.github.chrisvobi.akoe.core.Stop
import io.github.chrisvobi.akoe.core.waitForQuiet
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Runs a Compose test with real TalkBack. It wraps [compose] so TalkBack is on before the activity launches:
 * declare only this rule as `@get:Rule`. TalkBack is enabled once per run; register `AkoeRunListener` to
 * restore the device afterwards. While Akoe waits for TalkBack it advances the Compose main clock, even with
 * `autoAdvance` off.
 */
class AkoeRule(private val compose: ComposeTestRule, private val config: AkoeConfig = AkoeConfig()) : TestRule {
    private val appPackage = InstrumentationRegistry.getInstrumentation().targetContext.packageName
    private val stopNodes = StopNodes(compose, appPackage)

    override fun apply(base: Statement, description: Description): Statement {
        val inner = compose.apply(base, description)
        return object : Statement() {
            override fun evaluate() {
                AkoeDevice.enable()
                inner.evaluate()
            }
        }
    }

    /** Runs [block] against TalkBack, after the screen has gone quiet, and returns its result. */
    fun <T> session(block: AkoeSession.() -> T): T = newSession().block()

    /**
     * Swipes TalkBack's "previous" back to the top of the focused window, then "next" through it until TalkBack
     * wraps, at most [maxSteps] swipes each way plus a few to find and hear the first stop; check [ScreenWalk.end]
     * for why it stopped. Focus that moves into system UI or another app is an `AkoeEnvironmentError`.
     */
    fun walkScreen(maxSteps: Int = DEFAULT_MAX_WALK_STEPS): ScreenWalk =
        ScreenWalk(newSession().walkWindow(maxSteps), stopNodes::matches, stopNodes::exists)

    /**
     * True if [matcher] matches the Compose node TalkBack focused at [stop], or a child that node merges, as it is now.
     * A node disposed since, like a row scrolled away, is checked as it was when TalkBack got there, each merged child
     * on its own: a matcher that combines a child's text with the row's click action no longer matches it.
     * Throws `AkoeEnvironmentError` if the driver could not read the Compose id of the node TalkBack focused.
     */
    fun matches(stop: Stop, matcher: SemanticsMatcher): Boolean = stopNodes.matches(stop, matcher)

    private fun newSession(): AkoeSession {
        val pump = ComposeFramePump(compose.mainClock)
        AkoeDevice.driver.waitForQuiet(config, pump)
        return AkoeSession(AkoeDevice.driver, config, pump, appPackage, stopNodes::capture)
    }
}
