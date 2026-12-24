package io.github.chrisvobi.akoe.core

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.Process
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry

// Why: TalkBack's first start for a new Android user took ~4x a normal start (15 s, and 30 s on a busy emulator).
private const val STARTUP_TIMEOUT_MS = 60_000L

// Why: Android ignores this flag and a reconnect drops it; UiDevice sets FLAG_RETRIEVE_INTERACTIVE_WINDOWS itself.
@Suppress("DEPRECATION")
private const val AKOE_CONNECTION = AccessibilityServiceInfo.FLAG_REQUEST_ENHANCED_WEB_ACCESSIBILITY

/**
 * Puts the device into Akoe's TalkBack state once per test run and restores it afterwards.
 * Akoe's test rule calls [enable]; [AkoeRunListener] calls [restore].
 */
@InternalAkoeApi
object AkoeDevice {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private var connections = 0
    private var enabledOn = 0

    // Why: any getUiAutomation() with other flags, e.g. GrantPermissionRule's, reconnects it and turns TalkBack off.
    private val uiAutomation: UiAutomation
        get() = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).apply {
            val info = serviceInfo
            if (info.flags and AKOE_CONNECTION == 0) {
                info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or AKOE_CONNECTION
                serviceInfo = info
                connections++
            }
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
            user = Process.myUid() / PER_USER_RANGE,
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

    /**
     * The driver client. Call [enable] first: it authorizes the app and checks the driver's protocol. Throws
     * [AkoeEnvironmentError] if another user of `UiAutomation` turned TalkBack off since.
     */
    val driver: DriverClient
        get() {
            if (!connected()) {
                throw AkoeEnvironmentError(
                    "TalkBack was turned off after AkoeRule started it: another rule or the test itself called " +
                        "getUiAutomation(). Run a rule that does, such as GrantPermissionRule, before AkoeRule: give " +
                        "it @get:Rule(order = 0) and AkoeRule @get:Rule(order = 1). For UiAutomator, first set " +
                        "Configurator.getInstance().uiAutomationFlags to FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES.",
                )
            }
            return client
        }

    @Volatile
    private var saved: Snapshot? = null

    // Why: a failed setup is not retried, so every later test fails at once instead of waiting again.
    private var failure: AkoeEnvironmentError? = null

    /**
     * Enables TalkBack and the driver, authorizes the app under test, and waits until both are ready. Does nothing if
     * they still are, and starts them again if another user of `UiAutomation` turned them off. Throws
     * [AkoeEnvironmentError] if the screen is off.
     */
    fun enable() {
        if (!instrumentation.targetContext.getSystemService(PowerManager::class.java).isInteractive) {
            throw AkoeEnvironmentError(
                "The device screen is off, so TalkBack does not turn on touch exploration. Keep the screen on while " +
                    "tests run: `adb shell svc power stayon true`; on an emulator also `adb emu power ac on`.",
            )
        }
        if (failure == null && !connected()) failure = setUp()
        failure?.let { throw it }
    }

    private fun setUp(): AkoeEnvironmentError? = try {
        // Why: a second snapshot would save the device as Akoe set it up.
        saved = saved ?: setup.snapshot()
        setup.enable()
        enabledOn = connections
        null
    } catch (e: AkoeEnvironmentError) {
        e
    }

    private fun connected(): Boolean {
        uiAutomation
        return enabledOn == connections
    }

    /**
     * Closes the on-screen keyboard if it is open, then waits until it is gone and TalkBack is quiet. Akoe's test rule
     * calls it at the end of each test: TalkBack would announce the hidden keyboard during the next test. Throws
     * [AkoeEnvironmentError] if it stays open.
     */
    fun closeKeyboard(config: AkoeConfig, pump: FramePump) {
        if (!keyboardOpen()) return
        // Why: the window stays listed while it animates out; a Back sent then would reach the app.
        if ("mInputShown=true" in shell("dumpsys input_method")) shell("input keyevent KEYCODE_BACK")
        if (!waitUntil(config.stepTimeoutMs, MonotonicClock) { !keyboardOpen() }) {
            throw AkoeEnvironmentError(
                "The on-screen keyboard did not close after the test, so TalkBack would announce it during the next " +
                    "test. Close it at the end of the test. (waited ${config.stepTimeoutMs} ms)",
            )
        }
        driver.waitForQuiet(config, pump)
    }

    /** Waits until a window of [appPackage] has input focus; throws [AkoeEnvironmentError] after [timeoutMs]. */
    fun awaitAppInFront(appPackage: String, timeoutMs: Long) = awaitAppInFront(appPackage, timeoutMs, MonotonicClock) {
        uiAutomation.windows.firstOrNull { it.isFocused }?.root?.packageName?.toString()
    }

    private fun keyboardOpen() = uiAutomation.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }

    /** Restores the settings [enable] changed. Does nothing if [enable] never ran. */
    @Synchronized
    fun restore() {
        saved?.let(setup::restore)
        saved = null
    }

    /** The TalkBack version and API level, e.g. `TalkBack 16.0.0 on API 36`, for failure reports. */
    val description: String get() = setup.device

    /** Runs [command] through `UiAutomation` with shell rights. There is no shell: no quoting or pipes. */
    fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(uiAutomation.executeShellCommand(command))
            .bufferedReader()
            .use { it.readText() }

    private fun driverConnected(): Boolean = !client.request("focused").has("error")
}
