package io.github.chrisvobi.akoe.core

import android.app.UiAutomation
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityManager
import androidx.test.platform.app.InstrumentationRegistry

private const val STARTUP_TIMEOUT_MS = 30_000L

/**
 * Puts the device into Akoe's TalkBack state once per test run and restores it afterwards.
 * Akoe's test rule calls [enable]; [AkoeRunListener] calls [restore].
 */
@InternalAkoeApi
object AkoeDevice {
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
            checkDriver = { client.requireProtocol() },
            driverConnected = ::driverConnected,
            timeoutMs = STARTUP_TIMEOUT_MS,
            apiLevel = Build.VERSION.SDK_INT,
        )
    }

    private val client: RemoteDriverClient by lazy {
        RemoteDriverClient(
            transport = { method, arg ->
                instrumentation.targetContext.contentResolver
                    .call(Uri.parse("content://$DRIVER.control"), method, arg, null)
                    ?.getString("json")
            },
            talkBackUid = setup::talkBackUid,
        )
    }

    /** The driver client. Call [enable] first: it authorizes the app and checks the driver's protocol. */
    val driver: DriverClient get() = client

    @Volatile
    private var saved: Snapshot? = null

    // Why: a failed setup is not retried, so every later test fails at once instead of waiting again.
    private val failure: AkoeEnvironmentError? by lazy {
        try {
            // Why: an unexpected error re-runs this block, and a second snapshot would save the half-enabled device.
            saved = saved ?: setup.snapshot()
            setup.enable()
            null
        } catch (e: AkoeEnvironmentError) {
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

    /** The TalkBack version and API level, e.g. `TalkBack 16.0.0 on API 36`, for failure reports. */
    val description: String by lazy { setup.device() }

    /** Runs [command] through `UiAutomation` with shell rights. There is no shell: no quoting or pipes. */
    fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(uiAutomation.executeShellCommand(command))
            .bufferedReader()
            .use { it.readText() }

    internal fun keyboardPackages(): Set<String> =
        parseKeyboardPackages(shell("settings get secure enabled_input_methods"))

    private fun driverConnected(): Boolean = !client.request("focused").has("error")
}

internal fun parseKeyboardPackages(enabledInputMethods: String): Set<String> =
    enabledInputMethods.trim().split(':').map { it.substringBefore('/') }.filter { '.' in it }.toSet()
