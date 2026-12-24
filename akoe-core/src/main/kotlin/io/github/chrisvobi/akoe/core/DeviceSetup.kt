package io.github.chrisvobi.akoe.core

import java.util.Base64

internal const val TALKBACK = "com.google.android.marvin.talkback"
internal const val DRIVER = "io.github.chrisvobi.akoe.driver"

private const val TALKBACK_SERVICE = "$TALKBACK/$TALKBACK.TalkBackService"
private const val DRIVER_SERVICE = "$DRIVER/$DRIVER.DriverService"

// Why: TalkBack asks for these in a prompt that covers the app; 12.2 asks for the phone one on every start.
private val PERMISSIONS = listOf("android.permission.POST_NOTIFICATIONS", "android.permission.READ_PHONE_STATE")
private const val SERVICES = "enabled_accessibility_services"
private const val TTS = "tts_default_synth"
private const val SAVED = "/data/local/tmp/akoe-snapshot"
private const val GRANTED = "granted"

// Why: restore order: TalkBack reads its engine at start; Android rewrites accessibility_enabled on service changes.
private val SETTINGS = listOf(TTS, SERVICES, "accessibility_enabled")

internal data class Snapshot(val settings: Map<String, String>, val granted: Set<String>) {
    fun encode(): String = Base64.getEncoder().encodeToString(
        (settings + (GRANTED to granted.joinToString(","))).entries.joinToString("\n").toByteArray(),
    )

    companion object {
        fun decode(text: String): Snapshot? = runCatching {
            val values = String(Base64.getDecoder().decode(text.trim())).lines()
                .associate { it.substringBefore('=') to it.substringAfter('=') }
            val granted = values.getValue(GRANTED).split(',').filterTo(mutableSetOf()) { it in PERMISSIONS }
            Snapshot(SETTINGS.associateWith(values::getValue), granted)
        }.getOrNull()
    }
}

private fun unset(value: String) = value == "null" || value.isEmpty()

// Why: dumpsys has several "User <id>:" blocks per user; TalkBack's grants are in its shared user's, not the first.
private fun granted(dump: String, user: Int): Set<String> {
    var owner: String? = null
    val grants = dump.lines().filter { line ->
        val trimmed = line.trim()
        if (trimmed.startsWith("User ")) owner = trimmed.substringBefore(':')
        if (!line.startsWith(" ")) owner = null
        owner == "User $user"
    }.map { it.trim() }
    return PERMISSIONS.filterTo(mutableSetOf()) { p -> grants.any { it.startsWith("$p: granted=true") } }
}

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
    private val user: Int,
    private val clock: Clock = MonotonicClock,
) {
    // Why: /data/local/tmp is shared by all users, but the settings and grants in the file are one user's.
    private val file = "$SAVED-$user"

    fun snapshot(): Snapshot {
        requireInstalled(TALKBACK, "TalkBack", "Use an emulator image with Google Play, or install TalkBack.")
        requireInstalled(DRIVER, "The Akoe driver", "Install the driver APK before running the tests.")
        val current = SETTINGS.associateWith { shell("settings get secure $it").trim() }
        val cleaned = current.mapValues { (key, value) -> withoutLeftovers(key, value) }
        val leftovers = cleaned != current
        // Why: no leftovers means a stale file, unless the service list is unset: a restore killed mid-way leaves that.
        val unfinished = leftovers || unset(current.getValue(SERVICES))
        val saved = if (unfinished) Snapshot.decode(shell("cat $file")) else null
        return saved ?: Snapshot(
            settings = cleaned,
            // Why: with leftovers the grants are the ones Akoe gave, so they must be revoked.
            granted = if (leftovers) emptySet() else granted(shell("dumpsys package $TALKBACK"), user),
        ).also {
            // Why: there is no shell to parse quotes or spaces; sh -c gets one word and ${IFS} becomes the space.
            shell("sh -c echo\${IFS}${it.encode()}>$file")
        }
    }

    // Why: a killed run leaves the driver enabled; restoring that would keep TalkBack on a silent engine.
    private fun withoutLeftovers(key: String, value: String): String = when (key) {
        SERVICES -> {
            val kept = value.split(':').filterNot { it.startsWith("$DRIVER/") }.joinToString(":")
            if (kept == value) value else kept.ifEmpty { "null" }
        }

        TTS -> if (value == DRIVER) "null" else value

        else -> value
    }

    fun enable() {
        // Why: a TalkBack stopped while it still starts, e.g. after a UiAutomation reconnect, ignores the first swipes.
        if (".TalkBackService" in shell("settings get secure $SERVICES")) waitUntil(timeoutMs, clock, touchExploration)
        shell("settings put secure $TTS $DRIVER")
        PERMISSIONS.forEach { shell("pm grant --user $user $TALKBACK $it") }
        if (!stopTalkBack()) {
            throw AkoeEnvironmentError(
                "TalkBack did not stop while restarting it to use the Akoe speech engine. (waited $timeoutMs ms; " +
                    "$device)",
            )
        }
        shell("settings put secure $SERVICES $TALKBACK_SERVICE:$DRIVER_SERVICE")
        shell("settings put secure accessibility_enabled 1")
        await(::touchExplorationFailure, touchExploration)
        // Why: the driver clears its allowlist when its service unbinds, so authorize after enabling it.
        val authorize = driverBroadcast("AUTHORIZE")
        if (!authorize.contains("result=-1")) {
            throw AkoeEnvironmentError(
                "The Akoe driver did not authorize $appPackage. `am broadcast` said: $authorize",
            )
        }
        // Why: a driver from another version may never look connected, so check it before waiting.
        checkDriver()
        await({ "The Akoe driver's accessibility service did not connect." }, driverConnected)
    }

    fun restore(saved: Snapshot) {
        stopTalkBack()
        // Why: revoked first, so a kill before the speech engine is back still leaves leftovers that keep the file.
        (PERMISSIONS - saved.granted).forEach { shell("pm revoke --user $user $TALKBACK $it") }
        saved.settings.forEach { (key, value) ->
            shell(if (unset(value)) "settings delete secure $key" else "settings put secure $key $value")
        }
        driverBroadcast("REVOKE")
        shell("rm -f $file")
    }

    val device: String by lazy {
        // Why: this goes into error messages, so a failing shell read must not replace the error.
        val dump = runCatching { shell("dumpsys package $TALKBACK") }.getOrDefault("")
        val version = dump.lineSequence().map { it.trim() }
            .firstOrNull { it.startsWith("versionName=") }?.removePrefix("versionName=")
        "TalkBack ${version ?: "of unknown version"} on API $apiLevel"
    }

    fun talkBackUid(): Int = shell("pm list packages -U $TALKBACK").lines()
        // Why: with several users the line lists one UID per user, e.g. "uid:10183,1010183".
        .firstNotNullOfOrNull { it.trim().removePrefix("package:$TALKBACK uid:").substringBefore(',').toIntOrNull() }
        ?: throw AkoeEnvironmentError("Could not find TalkBack's ($TALKBACK) user id with `pm list packages -U`.")

    // Why: TalkBack picks its speech engine when it starts, so a running TalkBack must stop first.
    private fun stopTalkBack(): Boolean {
        shell("settings delete secure $SERVICES")
        return waitUntil(timeoutMs, clock) { !touchExploration() }
    }

    private fun touchExplorationFailure(): String {
        val fix = if (talkBackNotBound()) {
            "Android did not start TalkBack although it is enabled. TalkBack can crash when it is turned off, " +
                "and Android then does not start it again until the device restarts: restart the device."
        } else {
            "Check that TalkBack starts on this device."
        }
        return "TalkBack did not turn on touch exploration. $fix"
    }

    // Why: TalkBack's label is localized, but it gives spoken feedback and the Akoe driver, listed there too, does not.
    private fun talkBackNotBound(): Boolean = shell("dumpsys accessibility").let {
        "services:{" in it && "FEEDBACK_SPOKEN" !in it
    }

    private fun requireInstalled(packageName: String, name: String, fix: String) {
        if (shell("pm list packages $packageName").lines().none { it.trim() == "package:$packageName" }) {
            throw AkoeEnvironmentError("$name ($packageName) is not installed on this device. $fix")
        }
    }

    private fun await(failure: () -> String, condition: () -> Boolean) {
        if (!waitUntil(timeoutMs, clock, condition)) {
            throw AkoeEnvironmentError("${failure()} (waited $timeoutMs ms; $device)")
        }
    }

    private fun driverBroadcast(action: String) = shell(
        "am broadcast -a $DRIVER.$action -p $DRIVER --include-stopped-packages --es package $appPackage",
    )
}
