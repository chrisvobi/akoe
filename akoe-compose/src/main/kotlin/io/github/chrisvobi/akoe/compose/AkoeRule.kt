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
import io.github.chrisvobi.akoe.core.timelineFileName
import io.github.chrisvobi.akoe.core.waitForQuiet
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.io.File
import java.lang.ref.WeakReference

/**
 * Runs a Compose test with real TalkBack. It wraps [compose] so TalkBack is on before the activity launches: do not
 * declare [compose] as a `@get:Rule` too, and give rules that use `UiAutomation` (`GrantPermissionRule`) a lower
 * `order` than this one. `AkoeRunListener` (the Gradle plugin registers it) restores the device after the run. While
 * Akoe waits for TalkBack it advances the Compose main clock, even with `autoAdvance` off. When a test fails with an
 * Akoe error, every TalkBack step of the test is saved as JSON and the message says where: Gradle's
 * `connectedAndroidTest` copies it to the module's `build/outputs/connected_android_test_additional_output/`;
 * otherwise, or if that folder cannot be written, it stays in the app's files dir. At the end of each test it closes
 * the on-screen keyboard if the test left it open.
 */
class AkoeRule(private val compose: ComposeTestRule, private val config: AkoeConfig = AkoeConfig()) : TestRule {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val appPackage = context.packageName
    private val outputDir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
    private val fetch = { unmerged: Boolean ->
        val nodes = compose.onAllNodes(SemanticsMatcher("any node") { true }, unmerged)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
        // Why: LayoutNodes are UI-thread only and fetch can't run there; a frame in between is unlikely once idle.
        compose.runOnUiThread { Tree(nodes) }
    }
    private var stopNodes = StopNodes(fetch, appPackage)
    private val sessions = mutableListOf<AkoeSession>()

    override fun apply(base: Statement, description: Description): Statement {
        val inner = compose.apply(closingKeyboard(base), description)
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

    // Why: runs inside the Compose rule, while the activity that opened the keyboard is still there.
    private fun closingKeyboard(base: Statement) = object : Statement() {
        override fun evaluate() {
            val close = { AkoeDevice.closeKeyboard(config, ComposeFramePump(compose.mainClock)) }
            var passed = false
            try {
                base.evaluate()
                passed = true
            } finally {
                // Why: after a failure, an error closing the keyboard must not replace the test's own.
                if (passed) close() else runCatching(close)
            }
        }
    }

    private fun report(failure: Throwable, test: Description): Throwable {
        val name = timelineFileName(test.className, test.methodName)
        val gradle = outputDir?.let {
            File(it, "akoe/$name") to
                "connectedAndroidTest copies it to build/outputs/connected_android_test_additional_output/."
        }
        val local = File(context.filesDir, "akoe/$name").let {
            it to "Pull it with: adb exec-out run-as $appPackage cat ${it.path} > ${it.name}"
        }
        return reportFailure(
            failure,
            sessions.map { it.timeline },
            listOfNotNull(gradle, local),
            AkoeDevice.description,
        )
    }

    /**
     * Runs [block] against TalkBack, after the screen has gone quiet, and returns its result. A test's first session
     * throws `AkoeEnvironmentError` if another app or a system dialog stays in front of the app. As a test's expression
     * body (`fun test() = akoe.session { }`), the block must end in `Unit`: JUnit rejects a test that returns a value.
     */
    fun <T> session(block: ScreenSession.() -> T): T = newSession().block()

    /**
     * Swipes TalkBack's "previous" back to the top of the focused window, then "next" through it until TalkBack
     * wraps, at most [maxSteps] (100 by default) swipes each way plus a few to find and hear the first stop; check
     * [ScreenWalk.end] for why it stopped. Focus that moves into system UI or another app, or that starts in the
     * on-screen keyboard, is an `AkoeEnvironmentError`, and so is another app or a system dialog in front of the app
     * when this is the test's first session, or Compose not going idle when the walk ends and it reads the screen.
     */
    fun walkScreen(maxSteps: Int = 100): ScreenWalk = newSession().walkWindow(maxSteps)

    /**
     * True if [matcher] matches the Compose node TalkBack focused at [stop], or a child that node merges, as it is now.
     * A node disposed since, like a row scrolled away, is checked as it was when TalkBack got there, each merged child
     * on its own: a matcher that combines a child's text with the row's click action no longer matches it, and one that
     * looks at parents, children or siblings (`hasParent`, `hasAnyChild`) is unreliable on it. That record
     * is kept for stops of the latest session or walk only; a disposed node at an older one matches nothing.
     * Throws `AkoeEnvironmentError` if the driver could not read the Compose id of the node TalkBack focused.
     */
    fun matches(stop: Stop, matcher: SemanticsMatcher): Boolean = stopNodes.matches(stop, matcher)

    private fun newSession(): ScreenSession {
        val driver = AkoeDevice.driver
        val pump = ComposeFramePump(compose.mainClock)
        if (sessions.isEmpty()) AkoeDevice.awaitAppInFront(appPackage, config.stepTimeoutMs)
        driver.waitForQuiet(config, pump)
        val nodes = StopNodes(fetch, appPackage).also { stopNodes = it }
        // Why: sessions outlive their test code for the failure report, which must not keep their captures alive.
        val ref = WeakReference(nodes)
        val session = AkoeSession(driver, config, pump, appPackage) { ref.get()?.capture(it) }.also(sessions::add)
        return ScreenSession(session, nodes)
    }
}
