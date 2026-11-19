package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chrisvobi.akoe.core.AkoeConfig
import io.github.chrisvobi.akoe.core.AkoeDevice
import io.github.chrisvobi.akoe.core.AkoeSession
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

    private fun newSession(): AkoeSession {
        val pump = ComposeFramePump(compose.mainClock)
        AkoeDevice.driver.waitForQuiet(config, pump)
        val appPackage = InstrumentationRegistry.getInstrumentation().targetContext.packageName
        return AkoeSession(AkoeDevice.driver, config, pump, appPackage)
    }
}
