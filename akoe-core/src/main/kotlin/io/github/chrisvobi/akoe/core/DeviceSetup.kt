package io.github.chrisvobi.akoe.core

internal const val TALKBACK = "com.google.android.marvin.talkback"
internal const val DRIVER = "io.github.chrisvobi.akoe.driver"

private const val TALKBACK_SERVICE = "$TALKBACK/$TALKBACK.TalkBackService"
private const val DRIVER_SERVICE = "$DRIVER/$DRIVER.DriverService"
private const val POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"
private const val SERVICES = "enabled_accessibility_services"
private const val TTS = "tts_default_synth"

// Why: restore order: TalkBack reads its engine at start; Android rewrites accessibility_enabled on service changes.
private val SETTINGS = listOf(TTS, SERVICES, "accessibility_enabled")

internal data class Snapshot(val settings: Map<String, String>, val notificationsGranted: Boolean)

// Why: each parameter is a device seam the JVM tests replace.
@Suppress("LongParameterList")
internal class DeviceSetup(
    private val shell: (String) -> String,
    private val appPackage: String,
    private val touchExploration: () -> Boolean,
    private val checkDriver: () -> Unit,
    private val driverConnected: () -> Boolean,
    private val timeoutMs: Long,
    private val apiLevel: Int,
    private val clock: Clock = MonotonicClock,
) {
    fun snapshot(): Snapshot {
        requireInstalled(TALKBACK, "TalkBack", "Use an emulator image with Google Play, or install TalkBack.")
        requireInstalled(DRIVER, "The Akoe driver", "Install the driver APK before running the tests.")
        return Snapshot(
            settings = SETTINGS.associateWith { withoutLeftovers(it, shell("settings get secure $it").trim()) },
            notificationsGranted = shell("dumpsys package $TALKBACK").contains("$POST_NOTIFICATIONS: granted=true"),
        )
    }

    // Why: a killed run leaves the driver enabled; restoring that would keep TalkBack on a silent engine.
    private fun withoutLeftovers(key: String, value: String): String = when (key) {
        SERVICES -> value.split(':').filterNot { it.startsWith("$DRIVER/") }.joinToString(":").ifEmpty { "null" }
        TTS -> if (value == DRIVER) "null" else value
        else -> value
    }

    fun enable() {
        // Why: otherwise TalkBack's notification prompt can cover the app under test.
        shell("pm grant $TALKBACK $POST_NOTIFICATIONS")
        shell("settings put secure $TTS $DRIVER")
        if (!stopTalkBack()) {
            throw AkoeEnvironmentError(
                "TalkBack did not stop while restarting it to use the Akoe speech engine. (waited $timeoutMs ms; " +
                    "$device)",
            )
        }
        shell("settings put secure $SERVICES $TALKBACK_SERVICE:$DRIVER_SERVICE")
        shell("settings put secure accessibility_enabled 1")
        awaitTouchExploration()
        // Why: the driver clears its allowlist when its service unbinds, so authorize after enabling it.
        val authorize = driverBroadcast("AUTHORIZE")
        if (!authorize.contains("result=-1")) {
            throw AkoeEnvironmentError(
                "The Akoe driver did not authorize $appPackage. `am broadcast` said: $authorize",
            )
        }
        // Why: a driver from another version may never look connected, so check it before waiting.
        checkDriver()
        await("The Akoe driver's accessibility service did not connect.") { driverConnected() }
    }

    fun restore(saved: Snapshot) {
        stopTalkBack()
        saved.settings.forEach { (key, value) ->
            val unset = value == "null" || value.isEmpty()
            shell(if (unset) "settings delete secure $key" else "settings put secure $key $value")
        }
        driverBroadcast("REVOKE")
        if (!saved.notificationsGranted) shell("pm revoke $TALKBACK $POST_NOTIFICATIONS")
    }

    val device: String by lazy {
        // Why: this goes into error messages, so a failing shell read must not replace the error.
        val dump = runCatching { shell("dumpsys package $TALKBACK") }.getOrDefault("")
        val version = dump.lineSequence().map { it.trim() }
            .firstOrNull { it.startsWith("versionName=") }?.removePrefix("versionName=")
        "TalkBack ${version ?: "of unknown version"} on API $apiLevel"
    }

    fun talkBackUid(): Int = shell("pm list packages -U $TALKBACK").lines()
        .firstNotNullOfOrNull { it.trim().removePrefix("package:$TALKBACK uid:").toIntOrNull() }
        ?: throw AkoeEnvironmentError("Could not find TalkBack's ($TALKBACK) user id with `pm list packages -U`.")

    // Why: TalkBack picks its speech engine when it starts, so a running TalkBack must stop first.
    private fun stopTalkBack(): Boolean {
        shell("settings delete secure $SERVICES")
        return waitUntil(timeoutMs, clock) { !touchExploration() }
    }

    private fun awaitTouchExploration() {
        if (waitUntil(timeoutMs, clock, touchExploration)) return
        val fix = if (talkBackBound()) {
            "Check that TalkBack starts on this device."
        } else {
            "Android did not start TalkBack although it is enabled. TalkBack can crash when it is turned off, " +
                "and Android then does not start it again until the device restarts: restart the device."
        }
        throw AkoeEnvironmentError("TalkBack did not turn on touch exploration. $fix (waited $timeoutMs ms; $device)")
    }

    // Why: the line is "Bound services:{...}" on new API levels and "services:{...}" on API 26.
    private fun talkBackBound(): Boolean = shell("dumpsys accessibility").lines()
        .firstOrNull { it.trim().removePrefix("Bound ").startsWith("services:{") }
        ?.contains("label=TalkBack") ?: true

    private fun requireInstalled(packageName: String, name: String, fix: String) {
        if (shell("pm list packages $packageName").lines().none { it.trim() == "package:$packageName" }) {
            throw AkoeEnvironmentError("$name ($packageName) is not installed on this device. $fix")
        }
    }

    private fun await(failure: String, condition: () -> Boolean) {
        if (!waitUntil(timeoutMs, clock, condition)) {
            throw AkoeEnvironmentError("$failure (waited $timeoutMs ms; $device)")
        }
    }

    private fun driverBroadcast(action: String) = shell(
        "am broadcast -a $DRIVER.$action -p $DRIVER --include-stopped-packages --es package $appPackage",
    )
}
