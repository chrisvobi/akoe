package io.github.chrisvobi.audroid.sample

import android.app.Activity
import android.app.UiAutomation
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class DriverHandshakeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Before
    @After
    fun revoke() {
        shellBroadcast("REVOKE")
    }

    @Test
    fun statusNeedsShellAuthorization() {
        assertThrows(SecurityException::class.java) { status() }

        assertTrue(shellBroadcast("AUTHORIZE").contains("result=${Activity.RESULT_OK}"))
        assertEquals(1, status().getInt("protocolVersion"))

        shellBroadcast("REVOKE")
        assertThrows(SecurityException::class.java) { status() }
    }

    @Test
    fun appCannotAuthorizeItself() {
        val intent = Intent("$DRIVER.AUTHORIZE")
            .setPackage(DRIVER)
            .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            .putExtra("package", context.packageName)
        val done = CountDownLatch(1)
        var resultCode = Int.MIN_VALUE
        val resultReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                resultCode = getResultCode()
                done.countDown()
            }
        }

        context.sendOrderedBroadcast(intent, null, resultReceiver, null, Activity.RESULT_CANCELED, null, null)

        assertTrue(done.await(10, TimeUnit.SECONDS))
        assertEquals(Activity.RESULT_CANCELED, resultCode)
        assertThrows(SecurityException::class.java) { status() }
    }

    private fun status(): JSONObject {
        val result = context.contentResolver.call(Uri.parse("content://$DRIVER.control"), "status", null, null)
        return JSONObject(result!!.getString("json")!!)
    }

    private fun shellBroadcast(action: String): String {
        val command = "am broadcast -a $DRIVER.$action -p $DRIVER --include-stopped-packages " +
            "--es package ${context.packageName}"
        val uiAutomation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        return ParcelFileDescriptor.AutoCloseInputStream(uiAutomation.executeShellCommand(command))
            .bufferedReader()
            .use { it.readText() }
    }

    private companion object {
        const val DRIVER = "io.github.chrisvobi.audroid.driver"
    }
}
