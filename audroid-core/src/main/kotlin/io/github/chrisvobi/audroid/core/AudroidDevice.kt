package io.github.chrisvobi.audroid.core

import android.app.UiAutomation
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityManager
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONException
import org.json.JSONObject

private const val STARTUP_TIMEOUT_MS = 30_000L

/**
 * Puts the device into Audroid's TalkBack state once per test run and restores it afterwards.
 * Audroid's test rule calls [enable]; [AudroidRunListener] calls [restore].
 */
@InternalAudroidApi
object AudroidDevice {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    // Why: the first UiAutomation in a process fixes its flags, and the default ones turn TalkBack off.
    private val uiAutomation: UiAutomation by lazy {
        instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    }

    private val setup by lazy {
        val context = instrumentation.targetContext
        val accessibility = context.getSystemService(AccessibilityManager::class.java)
        DeviceSetup(
            shell = ::shell,
            appPackage = context.packageName,
            touchExploration = accessibility::isTouchExplorationEnabled,
            driverConnected = ::driverConnected,
            timeoutMs = STARTUP_TIMEOUT_MS,
        )
    }

    @Volatile
    private var saved: Snapshot? = null

    // Why: a failed setup is not retried, so every later test fails at once instead of waiting again.
    private val failure: AudroidEnvironmentError? by lazy {
        try {
            // Why: an unexpected error re-runs this block, and a second snapshot would save the half-enabled device.
            saved = saved ?: setup.snapshot()
            setup.enable()
            null
        } catch (e: AudroidEnvironmentError) {
            e
        }
    }

    /** Enables TalkBack and the driver, authorizes the app under test, and waits until both are ready. */
    fun enable() {
        failure?.let { throw it }
    }

    /** Restores the settings [enable] changed. Does nothing if [enable] never ran. */
    @Synchronized
    fun restore() {
        saved?.let(setup::restore)
        saved = null
    }

    /** Runs [command] through `UiAutomation` with shell rights. There is no shell: no quoting or pipes. */
    fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(uiAutomation.executeShellCommand(command))
            .bufferedReader()
            .use { it.readText() }

    private fun driverConnected(): Boolean {
        val result = try {
            instrumentation.targetContext.contentResolver
                .call(Uri.parse("content://$DRIVER.control"), "focused", null, null)
        } catch (e: SecurityException) {
            throw AudroidEnvironmentError("The Audroid driver refused the app under test: ${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw AudroidEnvironmentError(
                "The app under test cannot see the Audroid driver. Its manifest needs " +
                    "<queries><package android:name=\"$DRIVER\"/></queries>.",
                e,
            )
        }
        val json = result?.getString("json") ?: return false
        return !isError(json)
    }

    private fun isError(json: String): Boolean = try {
        JSONObject(json).has("error")
    } catch (e: JSONException) {
        throw AudroidEnvironmentError("The Audroid driver sent a malformed reply: $json", e)
    }
}
