package io.github.chrisvobi.akoe.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSetupTest {

    private val bothServices = "$TALKBACK/$TALKBACK.TalkBackService:$DRIVER/$DRIVER.DriverService"
    private val commands = mutableListOf<String>()
    private val responses = mutableMapOf(
        "pm list packages $TALKBACK" to "package:$TALKBACK\n",
        "pm list packages $DRIVER" to "package:$DRIVER\n",
        "settings get secure enabled_accessibility_services" to "null\n",
        "settings get secure accessibility_enabled" to "0\n",
        "settings get secure tts_default_synth" to "com.google.android.tts\n",
        "dumpsys package $TALKBACK" to
            "    versionName=16.0.0\n" + grants(notifications = false, phone = true),
        "am broadcast -a $DRIVER.AUTHORIZE" to "Broadcast completed: result=-1, data=\"ok\"",
    )
    private val file = "/data/local/tmp/akoe-snapshot-10"
    private val reads = listOf("pm list", "settings get", "dumpsys", "cat ")
    private var savedFile: String? = null
    private var touchExploration = false
    private var commandsAtFirstPoll: List<String>? = null
    private var talkBackStarts = true
    private var driverConnected = true
    private var checkDriver: () -> Unit = {}

    private val setup = DeviceSetup(
        shell = { command ->
            commands += command
            if (command.startsWith("settings put secure accessibility_enabled 1")) touchExploration = talkBackStarts
            if (command == "settings delete secure enabled_accessibility_services") touchExploration = false
            if (command.startsWith("sh -c echo")) savedFile = command.substringAfter('}').substringBefore(">$file")
            if (command == "rm -f $file") savedFile = null
            if (command == "cat $file") return@DeviceSetup savedFile ?: "cat: $file: No such file"
            responses.entries.firstOrNull { command.startsWith(it.key) }?.value.orEmpty()
        },
        appPackage = "com.example.app",
        touchExploration = {
            commandsAtFirstPoll = commandsAtFirstPoll ?: commands.toList()
            touchExploration
        },
        checkDriver = { checkDriver() },
        driverConnected = { driverConnected },
        timeoutMs = 0,
        apiLevel = 36,
        user = 10,
        clock = FakeClock(),
    )

    // Why: the layout of an API 34 dump; user 0's grants are the opposite of the test user's, whose block is not last.
    private fun grants(notifications: Boolean, phone: Boolean) =
        "Packages:\n  Package [$TALKBACK] (df787cb):\n    requested permissions:\n" +
            "      android.permission.POST_NOTIFICATIONS\n" +
            "    User 0: ceDataInode=329729 installed=true\n      installReason=4\n" +
            "    User 10: ceDataInode=0 installed=true\n      installReason=0\n\n" +
            "Queries:\n  queryable via interaction:\n    User 0:\n    User 10:\n\n" +
            "Shared users:\n  SharedUser [com.google.android.marvin.feedback] (5749195):\n" +
            "    install permissions:\n      android.permission.INTERNET: granted=true\n" +
            listOf(10 to true, 0 to false).joinToString("") { (user, same) ->
                "    User $user: \n      gids=[3003]\n      runtime permissions:\n" +
                    "        android.permission.POST_NOTIFICATIONS: granted=${notifications == same}, " +
                    "flags=[ USER_SENSITIVE_WHEN_GRANTED|USER_SENSITIVE_WHEN_DENIED]\n" +
                    "        android.permission.READ_PHONE_STATE: granted=${phone == same}, " +
                    "flags=[ USER_SENSITIVE_WHEN_GRANTED|USER_SENSITIVE_WHEN_DENIED]\n"
            } +
            "\nDexopt state:\n"

    private fun changes() = commands.filterNot { command -> reads.any(command::startsWith) }

    @Test
    fun snapshotReadsTheThreeSettingsAndTheNotificationGrant() {
        val snapshot = setup.snapshot()

        assertEquals(
            mapOf(
                "tts_default_synth" to "com.google.android.tts",
                "enabled_accessibility_services" to "null",
                "accessibility_enabled" to "0",
            ),
            snapshot.settings,
        )
        assertEquals(setOf("android.permission.READ_PHONE_STATE"), snapshot.granted)
    }

    @Test
    fun snapshotDropsDriverLeftoversOfAKilledRunButKeepsTalkBack() {
        responses["settings get secure enabled_accessibility_services"] = "$bothServices\n"
        responses["settings get secure tts_default_synth"] = "$DRIVER\n"

        val settings = setup.snapshot().settings

        assertEquals("$TALKBACK/$TALKBACK.TalkBackService", settings["enabled_accessibility_services"])
        assertEquals("null", settings["tts_default_synth"])
    }

    @Test
    fun snapshotTreatsADriverOnlyServiceListAsUnset() {
        responses["settings get secure enabled_accessibility_services"] = "$DRIVER/.DriverService\n"

        assertEquals("null", setup.snapshot().settings["enabled_accessibility_services"])
    }

    @Test
    fun enableSetsTheSpeechEngineAndRestartsTalkBackThenAuthorizes() {
        setup.enable()

        assertEquals(
            listOf(
                "settings put secure tts_default_synth $DRIVER",
                "pm grant --user 10 $TALKBACK android.permission.POST_NOTIFICATIONS",
                "pm grant --user 10 $TALKBACK android.permission.READ_PHONE_STATE",
                "settings delete secure enabled_accessibility_services",
                "settings put secure enabled_accessibility_services $bothServices",
                "settings put secure accessibility_enabled 1",
                "am broadcast -a $DRIVER.AUTHORIZE -p $DRIVER --include-stopped-packages --es package com.example.app",
            ),
            changes(),
        )
        assertTrue(touchExploration)
    }

    @Test
    fun enableLetsATalkBackThatIsStartingFinishBeforeItStopsIt() {
        responses["settings get secure enabled_accessibility_services"] = "$bothServices\n"

        setup.enable()

        assertEquals(listOf("settings get secure enabled_accessibility_services"), commandsAtFirstPoll)
    }

    @Test
    fun enableDoesNotWaitForAnotherServiceOfTalkBacksPackage() {
        responses["settings get secure enabled_accessibility_services"] =
            "$TALKBACK/com.google.android.accessibility.selecttospeak.SelectToSpeakService\n"

        setup.enable()

        assertTrue("settings delete secure enabled_accessibility_services" in commandsAtFirstPoll!!)
    }

    @Test
    fun missingTalkBackIsAnEnvironmentErrorBeforeAnySettingChanges() {
        responses["pm list packages $TALKBACK"] = "package:$TALKBACK.beta\n"

        val error = assertThrows(AkoeEnvironmentError::class.java) { setup.snapshot() }

        assertTrue(error.message, error.message!!.contains("TalkBack ($TALKBACK) is not installed"))
        assertTrue(commands.none { it.startsWith("settings put") })
    }

    @Test
    fun aDroppedAuthorizeBroadcastIsAnEnvironmentErrorQuotingTheOutput() {
        responses["am broadcast -a $DRIVER.AUTHORIZE"] = "Broadcast completed: result=0"

        val error = assertThrows(AkoeEnvironmentError::class.java) { setup.enable() }

        assertTrue(error.message, error.message!!.endsWith("`am broadcast` said: Broadcast completed: result=0"))
    }

    @Test
    fun touchExplorationThatNeverTurnsOnWithTalkBackBoundSaysToCheckTalkBack() {
        responses["dumpsys accessibility"] =
            "     Bound services:{Service[label=TalkBack, feedbackType[FEEDBACK_SPOKEN]]}\n"
        talkBackStarts = false

        val error = assertThrows(AkoeEnvironmentError::class.java) { setup.enable() }

        assertEquals(
            "TalkBack did not turn on touch exploration. Check that TalkBack starts on this device. " +
                "(waited 0 ms; TalkBack 16.0.0 on API 36)",
            error.message,
        )
    }

    @Test
    fun talkBackEnabledButNotBoundSaysToRestartTheDevice() {
        responses["dumpsys accessibility"] = "     services:{}\n     Enabled services:{{$TALKBACK/x}}\n"
        talkBackStarts = false

        val error = assertThrows(AkoeEnvironmentError::class.java) { setup.enable() }

        assertTrue(error.message, "restart the device. (waited 0 ms;" in error.message!!)
    }

    @Test
    fun onlyTheDriverBoundSaysToRestartTheDevice() {
        responses["dumpsys accessibility"] =
            "     services:{Service[label=Akoe driver, feedbackType[FEEDBACK_GENERIC], capabilities=33]}\n"
        talkBackStarts = false

        val error = assertThrows(AkoeEnvironmentError::class.java) { setup.enable() }

        assertTrue(error.message, "restart the device. (waited 0 ms;" in error.message!!)
    }

    @Test
    fun aLocalizedTalkBackLabelIsNotTakenForAnUnboundTalkBack() {
        responses["dumpsys accessibility"] =
            "     Bound services:{Service[label=Talkback-Assistent, feedbackType[FEEDBACK_SPOKEN]]}\n"
        talkBackStarts = false

        val error = assertThrows(AkoeEnvironmentError::class.java) { setup.enable() }

        assertTrue(error.message, "Check that TalkBack starts on this device." in error.message!!)
    }

    @Test
    fun aDumpWithoutAServicesLineSaysToCheckTalkBack() {
        talkBackStarts = false

        val error = assertThrows(AkoeEnvironmentError::class.java) { setup.enable() }

        assertTrue(error.message, "Check that TalkBack starts on this device." in error.message!!)
    }

    @Test
    fun aDriverThatNeverConnectsIsAnEnvironmentError() {
        driverConnected = false

        val error = assertThrows(AkoeEnvironmentError::class.java) { setup.enable() }

        assertEquals(
            "The Akoe driver's accessibility service did not connect. (waited 0 ms; TalkBack 16.0.0 on API 36)",
            error.message,
        )
    }

    @Test
    fun theDriverCheckRunsAfterAuthorizingAndBeforeWaitingForTheConnection() {
        driverConnected = false
        checkDriver = {
            assertTrue(commands.last().startsWith("am broadcast -a $DRIVER.AUTHORIZE"))
            throw AkoeEnvironmentError("protocol mismatch")
        }

        val error = assertThrows(AkoeEnvironmentError::class.java) { setup.enable() }

        assertEquals("protocol mismatch", error.message)
    }

    @Test
    fun snapshotSavesItselfOnTheDevice() {
        val snapshot = setup.snapshot()

        assertEquals(snapshot, Snapshot.decode(savedFile!!))
    }

    @Test
    fun aKilledRunRestoresTheSavedSnapshotNotTheLeftovers() {
        responses["dumpsys package $TALKBACK"] = grants(notifications = false, phone = false)
        val original = setup.snapshot()
        responses["settings get secure enabled_accessibility_services"] = "$bothServices\n"
        responses["settings get secure tts_default_synth"] = "$DRIVER\n"
        responses["settings get secure accessibility_enabled"] = "1\n"
        responses["dumpsys package $TALKBACK"] = grants(notifications = true, phone = true)

        assertEquals(original, setup.snapshot())
    }

    @Test
    fun aRunKilledBetweenRestoringTheSpeechEngineAndTheServicesKeepsTalkBackOn() {
        responses["settings get secure enabled_accessibility_services"] = "$TALKBACK/$TALKBACK.TalkBackService\n"
        val original = setup.snapshot()
        responses["settings get secure enabled_accessibility_services"] = "null\n"

        assertEquals(original, setup.snapshot())
    }

    @Test
    fun aSavedSnapshotIsStaleWhenTheDeviceHasNoLeftovers() {
        responses["settings get secure enabled_accessibility_services"] = "other/.Service\n"
        val old = setup.snapshot().copy(granted = emptySet())
        savedFile = old.copy(settings = old.settings + ("tts_default_synth" to "old.engine")).encode()

        val snapshot = setup.snapshot()

        assertEquals("com.google.android.tts", snapshot.settings["tts_default_synth"])
        assertEquals("other/.Service", snapshot.settings["enabled_accessibility_services"])
        assertEquals(snapshot, Snapshot.decode(savedFile!!))
        assertTrue(commands.none { it.startsWith("cat ") })
    }

    @Test
    fun anUnreadableSavedSnapshotFallsBackToDroppingTheLeftovers() {
        responses["settings get secure tts_default_synth"] = "$DRIVER\n"
        responses["dumpsys package $TALKBACK"] = grants(notifications = true, phone = true)
        savedFile = "not a snapshot"

        val snapshot = setup.snapshot()

        assertEquals("null", snapshot.settings["tts_default_synth"])
        assertEquals(emptySet<String>(), snapshot.granted)
    }

    @Test
    fun restorePutsBackSavedValuesDeletesUnsetOnesAndRevokesTheGrant() {
        val snapshot = setup.snapshot()
        commands.clear()

        setup.restore(snapshot)

        assertEquals(
            listOf(
                "settings delete secure enabled_accessibility_services",
                "pm revoke --user 10 $TALKBACK android.permission.POST_NOTIFICATIONS",
                "settings put secure tts_default_synth com.google.android.tts",
                "settings delete secure enabled_accessibility_services",
                "settings put secure accessibility_enabled 0",
                "am broadcast -a $DRIVER.REVOKE -p $DRIVER --include-stopped-packages --es package com.example.app",
                "rm -f $file",
            ),
            changes(),
        )
        assertEquals(null, savedFile)
    }

    @Test
    fun restoreKeepsGrantsThatExistedBefore() {
        responses["dumpsys package $TALKBACK"] = grants(notifications = true, phone = true)

        setup.restore(setup.snapshot())

        assertTrue(commands.none { it.startsWith("pm revoke") })
    }

    @Test
    fun talkBackUidSkipsPackagesThatOnlyStartWithTalkBacksName() {
        responses["pm list packages -U $TALKBACK"] =
            "package:${TALKBACK}overlay uid:10098\npackage:$TALKBACK uid:10183\n"

        assertEquals(10183, setup.talkBackUid())
    }

    @Test
    fun talkBackUidTakesTheFirstUidWhenTheDeviceHasSeveralUsers() {
        responses["pm list packages -U $TALKBACK"] = "package:$TALKBACK uid:10183,1010183\r\n"

        assertEquals(10183, setup.talkBackUid())
    }

    @Test
    fun talkBackUidFailsAsEnvironmentErrorWhenTalkBackIsMissing() {
        assertThrows(AkoeEnvironmentError::class.java) { setup.talkBackUid() }
    }

    @Test
    fun deviceNamesTheTalkBackVersionAndApiLevel() {
        assertEquals("TalkBack 16.0.0 on API 36", setup.device)
    }

    @Test
    fun deviceSaysWhenTheTalkBackVersionIsUnknown() {
        responses.remove("dumpsys package $TALKBACK")

        assertEquals("TalkBack of unknown version on API 36", setup.device)
    }
}
