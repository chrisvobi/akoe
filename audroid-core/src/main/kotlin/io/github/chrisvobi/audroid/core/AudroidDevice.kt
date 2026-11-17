package io.github.chrisvobi.audroid.core

import android.app.UiAutomation
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityManager
import androidx.test.platform.app.InstrumentationRegistry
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

    private var saved: Snapshot? = null
    private var enabled = false
    private var failure: AudroidEnvironmentError? = null

    /** Enables TalkBack and the driver, authorizes the app under test, and waits until both are ready. */
    @Synchronized
    fun enable() {
        failure?.let { throw it }
        if (enabled) return
        try {
            val snapshot = saved ?: setup.snapshot().also { saved = it }
            setup.enable(snapshot)
            enabled = true
        } catch (e: AudroidEnvironmentError) {
            failure = e
            throw e
        }
    }

    /** Restores the settings [enable] changed. Does nothing if [enable] never ran. */
    @Synchronized
    fun restore() {
        saved?.let(setup::restore)
        saved = null
        enabled = false
        failure = null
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
        return !JSONObject(json).has("error")
    }
}
