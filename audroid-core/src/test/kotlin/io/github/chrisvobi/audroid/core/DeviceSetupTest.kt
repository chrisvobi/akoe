package io.github.chrisvobi.audroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSetupTest {

    private val talkBackService = "$TALKBACK/$TALKBACK.TalkBackService"
    private val bothServices = "$talkBackService:$DRIVER/$DRIVER.DriverService"
    private val commands = mutableListOf<String>()
    private val responses = mutableMapOf(
        "pm list packages $TALKBACK" to "package:$TALKBACK\n",
        "pm list packages $DRIVER" to "package:$DRIVER\n",
        "settings get secure enabled_accessibility_services" to "null\n",
        "settings get secure accessibility_enabled" to "0\n",
        "settings get secure tts_default_synth" to "com.google.android.tts\n",
        "dumpsys package $TALKBACK" to "android.permission.POST_NOTIFICATIONS: granted=false",
        "am broadcast -a $DRIVER.AUTHORIZE" to "Broadcast completed: result=-1, data=\"ok\"",
    )
    private val reads = listOf("pm list", "settings get", "dumpsys")
    private var touchExploration = false
    private var driverConnected = true

    private val setup = DeviceSetup(
        shell = { command ->
            commands += command
            if (command.startsWith("settings put secure accessibility_enabled 1")) touchExploration = true
            if (command == "settings delete secure enabled_accessibility_services") touchExploration = false
            responses.entries.firstOrNull { command.startsWith(it.key) }?.value.orEmpty()
        },
        appPackage = "com.example.app",
        touchExploration = { touchExploration },
        driverConnected = { driverConnected },
        timeoutMs = 0,
    )

    private fun changes() = commands.filterNot { command -> reads.any(command::startsWith) }

    @Test
    fun snapshotReadsTheThreeSettingsAndTheNotificationGrant() {
        val snapshot = setup.snapshot()

        assertEquals(
            mapOf(
                "enabled_accessibility_services" to "null",
                "accessibility_enabled" to "0",
                "tts_default_synth" to "com.google.android.tts",
            ),
            snapshot.settings,
        )
        assertFalse(snapshot.notificationsGranted)
    }

    @Test
    fun enableSetsTheSpeechEngineBeforeTalkBackAndAuthorizesAfterIt() {
        setup.enable(setup.snapshot())

        assertEquals(
            listOf(
                "pm grant $TALKBACK android.permission.POST_NOTIFICATIONS",
                "settings put secure tts_default_synth $DRIVER",
                "settings put secure enabled_accessibility_services $bothServices",
                "settings put secure accessibility_enabled 1",
                "am broadcast -a $DRIVER.AUTHORIZE -p $DRIVER --include-stopped-packages --es package com.example.app",
            ),
            changes(),
        )
        assertTrue(touchExploration)
    }

    @Test
    fun enableRestartsTalkBackWhenItIsAlreadyRunning() {
        responses["settings get secure enabled_accessibility_services"] = talkBackService
        touchExploration = true

        setup.enable(setup.snapshot())

        val engine = commands.indexOf("settings put secure tts_default_synth $DRIVER")
        val stop = commands.indexOf("settings delete secure enabled_accessibility_services")
        val start = commands.indexOf("settings put secure enabled_accessibility_services $bothServices")
        assertTrue(commands.toString(), engine in 0 until stop && stop < start)
    }

    @Test
    fun missingTalkBackIsAnEnvironmentErrorBeforeAnySettingChanges() {
        responses["pm list packages $TALKBACK"] = "package:$TALKBACK.beta\n"

        val error = assertThrows(AudroidEnvironmentError::class.java) { setup.snapshot() }

        assertTrue(error.message, error.message!!.contains("TalkBack ($TALKBACK) is not installed"))
        assertTrue(commands.none { it.startsWith("settings put") })
    }

    @Test
    fun aDroppedAuthorizeBroadcastIsAnEnvironmentErrorQuotingTheOutput() {
        responses["am broadcast -a $DRIVER.AUTHORIZE"] = "Broadcast completed: result=0"

        val error = assertThrows(AudroidEnvironmentError::class.java) { setup.enable(setup.snapshot()) }

        assertTrue(error.message, error.message!!.endsWith("`am broadcast` said: Broadcast completed: result=0"))
    }

    @Test
    fun aDriverThatNeverConnectsIsAnEnvironmentError() {
        driverConnected = false

        val error = assertThrows(AudroidEnvironmentError::class.java) { setup.enable(setup.snapshot()) }

        assertEquals("The Audroid driver's accessibility service did not connect. (waited 0 ms)", error.message)
    }

    @Test
    fun restorePutsBackSavedValuesDeletesUnsetOnesAndRevokesTheGrant() {
        setup.restore(setup.snapshot())

        assertEquals(
            listOf(
                "settings delete secure enabled_accessibility_services",
                "settings put secure accessibility_enabled 0",
                "settings put secure tts_default_synth com.google.android.tts",
                "am broadcast -a $DRIVER.REVOKE -p $DRIVER --include-stopped-packages --es package com.example.app",
                "pm revoke $TALKBACK android.permission.POST_NOTIFICATIONS",
            ),
            changes(),
        )
    }

    @Test
    fun restoreKeepsANotificationGrantThatExistedBefore() {
        responses["dumpsys package $TALKBACK"] = "android.permission.POST_NOTIFICATIONS: granted=true"

        setup.restore(setup.snapshot())

        assertTrue(commands.none { it.startsWith("pm revoke") })
    }
}
