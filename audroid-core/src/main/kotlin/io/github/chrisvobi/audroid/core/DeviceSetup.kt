package io.github.chrisvobi.audroid.core

internal const val TALKBACK = "com.google.android.marvin.talkback"
internal const val DRIVER = "io.github.chrisvobi.audroid.driver"

private const val TALKBACK_SERVICE = "$TALKBACK/$TALKBACK.TalkBackService"
private const val DRIVER_SERVICE = "$DRIVER/$DRIVER.DriverService"
private const val POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"
private const val SERVICES = "enabled_accessibility_services"
private val SETTINGS = listOf(SERVICES, "accessibility_enabled", "tts_default_synth")

internal data class Snapshot(val settings: Map<String, String>, val notificationsGranted: Boolean)

internal class DeviceSetup(
    private val shell: (String) -> String,
    private val appPackage: String,
    private val touchExploration: () -> Boolean,
    private val driverConnected: () -> Boolean,
    private val timeoutMs: Long,
) {
    fun snapshot(): Snapshot {
        requireInstalled(TALKBACK, "TalkBack", "Use an emulator image with Google Play, or install TalkBack.")
        requireInstalled(DRIVER, "The Audroid driver", "Install the driver APK before running the tests.")
        return Snapshot(
            settings = SETTINGS.associateWith { shell("settings get secure $it").trim() },
            notificationsGranted = shell("dumpsys package $TALKBACK").contains("$POST_NOTIFICATIONS: granted=true"),
        )
    }

    fun enable(saved: Snapshot) {
        // Why: otherwise TalkBack's notification prompt can cover the app under test.
        shell("pm grant $TALKBACK $POST_NOTIFICATIONS")
        shell("settings put secure tts_default_synth $DRIVER")
        if (saved.settings.getValue(SERVICES).contains(TALKBACK_SERVICE)) {
            // Why: TalkBack picks its speech engine when it starts, so a running TalkBack must restart.
            shell("settings delete secure $SERVICES")
            await("TalkBack did not stop while restarting it to use the Audroid speech engine.") { !touchExploration() }
        }
        shell("settings put secure $SERVICES $TALKBACK_SERVICE:$DRIVER_SERVICE")
        shell("settings put secure accessibility_enabled 1")
        await("TalkBack did not turn on touch exploration. Check that TalkBack starts on this device.") {
            touchExploration()
        }
        // Why: the driver clears its allowlist when its service unbinds, so authorize after enabling it.
        val authorize = driverBroadcast("AUTHORIZE")
        if (!authorize.contains("result=-1")) {
            throw AudroidEnvironmentError(
                "The Audroid driver did not authorize $appPackage. `am broadcast` said: $authorize",
            )
        }
        await("The Audroid driver's accessibility service did not connect.") { driverConnected() }
    }

    fun restore(saved: Snapshot) {
        saved.settings.forEach { (key, value) ->
            val unset = value == "null" || value.isEmpty()
            shell(if (unset) "settings delete secure $key" else "settings put secure $key $value")
        }
        driverBroadcast("REVOKE")
        if (!saved.notificationsGranted) shell("pm revoke $TALKBACK $POST_NOTIFICATIONS")
    }

    private fun requireInstalled(packageName: String, name: String, fix: String) {
        if (shell("pm list packages $packageName").lines().none { it.trim() == "package:$packageName" }) {
            throw AudroidEnvironmentError("$name ($packageName) is not installed on this device. $fix")
        }
    }

    private fun await(failure: String, condition: () -> Boolean) {
        if (!waitUntil(timeoutMs, condition)) throw AudroidEnvironmentError("$failure (waited $timeoutMs ms)")
    }

    private fun driverBroadcast(action: String) = shell(
        "am broadcast -a $DRIVER.$action -p $DRIVER --include-stopped-packages --es package $appPackage",
    )
}
