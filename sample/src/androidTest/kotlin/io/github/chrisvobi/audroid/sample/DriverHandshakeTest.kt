package io.github.chrisvobi.audroid.sample

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chrisvobi.audroid.core.AudroidDevice
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class DriverHandshakeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Before
    fun revoke() {
        driverBroadcast("REVOKE")
    }

    // Why: setup runs once per run, so later classes expect the app authorized, and restore must REVOKE it.
    @After
    fun authorize() {
        driverBroadcast("AUTHORIZE")
    }

    @Test
    fun statusNeedsShellAuthorization() {
        assertThrows(SecurityException::class.java) { status() }

        assertTrue(driverBroadcast("AUTHORIZE").contains("result=${Activity.RESULT_OK}"))
        assertEquals(1, status().getInt("protocolVersion"))

        driverBroadcast("REVOKE")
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

    private fun status() = control("status")

    companion object {
        @JvmStatic
        @BeforeClass
        fun enableTalkBackAndDriver() {
            AudroidDevice.enable()
        }
    }
}
