package io.github.chrisvobi.audroid.sample

import android.net.Uri
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chrisvobi.audroid.core.AudroidDevice
import org.json.JSONObject

const val DRIVER = "io.github.chrisvobi.audroid.driver"

private val instrumentation = InstrumentationRegistry.getInstrumentation()

fun driverBroadcast(action: String): String = AudroidDevice.shell(
    "am broadcast -a $DRIVER.$action -p $DRIVER --include-stopped-packages " +
        "--es package ${instrumentation.targetContext.packageName}",
)

fun control(method: String, arg: String? = null): JSONObject {
    val result = instrumentation.targetContext.contentResolver
        .call(Uri.parse("content://$DRIVER.control"), method, arg, null)
    return JSONObject(result!!.getString("json")!!)
}

fun <T : Any> poll(failure: String, timeoutMs: Long = 5_000, attempt: () -> T?): T {
    val deadline = SystemClock.elapsedRealtime() + timeoutMs
    while (SystemClock.elapsedRealtime() < deadline) {
        attempt()?.let { return it }
        SystemClock.sleep(100)
    }
    throw AssertionError(failure)
}
