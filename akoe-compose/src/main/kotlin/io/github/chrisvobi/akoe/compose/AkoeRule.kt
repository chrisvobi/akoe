package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chrisvobi.akoe.core.AkoeAssertionError
import io.github.chrisvobi.akoe.core.AkoeConfig
import io.github.chrisvobi.akoe.core.AkoeDevice
import io.github.chrisvobi.akoe.core.AkoeEnvironmentError
import io.github.chrisvobi.akoe.core.AkoeSession
import io.github.chrisvobi.akoe.core.Stop
import io.github.chrisvobi.akoe.core.reportFailure
import io.github.chrisvobi.akoe.core.waitForQuiet
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.io.File

/**
 * Runs a Compose test with real TalkBack. It wraps [compose] so TalkBack is on before the activity launches:
 * declare only this rule as `@get:Rule`. TalkBack is enabled once per run; `AkoeRunListener` (the Gradle plugin
 * registers it) restores the device afterwards. While Akoe waits for TalkBack it advances the Compose main clock,
 * even with `autoAdvance` off. When a test fails with an Akoe error, every TalkBack step of the test is saved as JSON
 * and the message says where: Gradle's `connectedAndroidTest` copies it to the module's
 * `build/outputs/connected_android_test_additional_output/`; otherwise, or if that folder cannot be written, it stays
 * in the app's files dir.
 */
class AkoeRule(private val compose: ComposeTestRule, private val config: AkoeConfig = AkoeConfig()) : TestRule {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val appPackage = context.packageName
    private val outputDir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
    private val stopNodes = StopNodes(compose, appPackage)
    private val sessions = mutableListOf<AkoeSession>()

    override fun apply(base: Statement, description: Description): Statement {
        val inner = compose.apply(base, description)
        return object : Statement() {
            override fun evaluate() {
                AkoeDevice.enable()
                try {
                    inner.evaluate()
                } catch (e: AkoeAssertionError) {
                    throw report(e, description)
                } catch (e: AkoeEnvironmentError) {
                    throw report(e, description)
                }
            }
        }
    }

    private fun report(failure: Throwable, test: Description): Throwable {
        val name = "${test.className}.${test.methodName}".replace(Regex("[^A-Za-z0-9._-]"), "_")
        val gradle = outputDir?.let {
            File(it, "akoe/$name.json") to
                "connectedAndroidTest copies it to build/outputs/connected_android_test_additional_output/."
        }
        val files = File(context.filesDir, "akoe/$name.json")
        val local = files to "Pull it with: adb exec-out run-as $appPackage cat ${files.path} > ${files.name}"
        return reportFailure(
            failure,
            sessions.map { it.timeline },
            listOfNotNull(gradle, local),
            AkoeDevice.description,
        )
    }

    /**
     * Runs [block] against TalkBack, after the screen has gone quiet, and returns its result. As a test's expression
     * body (`fun test() = akoe.session { }`), the block must end in `Unit`: JUnit rejects a test that returns a value.
     */
    fun <T> session(block: ScreenSession.() -> T): T = newSession().block()

    /**
     * Swipes TalkBack's "previous" back to the top of the focused window, then "next" through it until TalkBack
     * wraps, at most [maxSteps] (100 by default) swipes each way plus a few to find and hear the first stop; check
     * [ScreenWalk.end] for why it stopped. Focus that moves into system UI or another app, or that starts in the
     * on-screen keyboard, is an `AkoeEnvironmentError`.
     */
    fun walkScreen(maxSteps: Int = 100): ScreenWalk = newSession().walkWindow(maxSteps)

    /**
     * True if [matcher] matches the Compose node TalkBack focused at [stop], or a child that node merges, as it is now.
     * A node disposed since, like a row scrolled away, is checked as it was when TalkBack got there, each merged child
     * on its own: a matcher that combines a child's text with the row's click action no longer matches it.
     * Throws `AkoeEnvironmentError` if the driver could not read the Compose id of the node TalkBack focused.
     */
    fun matches(stop: Stop, matcher: SemanticsMatcher): Boolean = stopNodes.matches(stop, matcher)

    private fun newSession(): ScreenSession {
        val driver = AkoeDevice.driver
        val pump = ComposeFramePump(compose.mainClock)
        driver.waitForQuiet(config, pump)
        val session = AkoeSession(driver, config, pump, appPackage, stopNodes::capture).also(sessions::add)
        return ScreenSession(session, stopNodes::matches, stopNodes::exists, stopNodes::describe, stopNodes::skipCause)
    }
}
