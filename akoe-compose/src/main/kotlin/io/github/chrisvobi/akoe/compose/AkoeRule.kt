package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chrisvobi.akoe.core.AkoeConfig
import io.github.chrisvobi.akoe.core.AkoeDevice
import io.github.chrisvobi.akoe.core.AkoeSession
import io.github.chrisvobi.akoe.core.Stop
import io.github.chrisvobi.akoe.core.Walk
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
    private val stopNodes = StopNodes(compose)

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
     * Swipes TalkBack's "next" through the current window, from where focus is now, until it wraps or 100 swipes
     * have been made; check [Walk.end] for why it stopped. A walk that starts mid-list misses the rows above its start.
     */
    fun walkScreen(): Walk = newSession().walkWindow()

    /**
     * True if [matcher] matches the Compose node TalkBack focused at [stop], or a child that node merges, as they were
     * when TalkBack got there; a row scrolled away since still matches. Once a row is disposed its merged children
     * are checked one by one, so a matcher that combines a child's text with the row's click action no longer matches.
     */
    fun matches(stop: Stop, matcher: SemanticsMatcher): Boolean = stopNodes.matches(stop, matcher)

    private fun newSession(): AkoeSession {
        val pump = ComposeFramePump(compose.mainClock)
        AkoeDevice.driver.waitForQuiet(config, pump)
        val appPackage = InstrumentationRegistry.getInstrumentation().targetContext.packageName
        return AkoeSession(AkoeDevice.driver, config, pump, appPackage, stopNodes::capture)
    }
}
