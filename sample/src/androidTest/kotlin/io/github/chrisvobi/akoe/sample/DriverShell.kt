package io.github.chrisvobi.akoe.sample

import android.net.Uri
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chrisvobi.akoe.core.AkoeDevice
import org.json.JSONObject

const val DRIVER = "io.github.chrisvobi.akoe.driver"

private val instrumentation = InstrumentationRegistry.getInstrumentation()

fun driverBroadcast(action: String): String = AkoeDevice.shell(
    "am broadcast -a $DRIVER.$action -p $DRIVER --include-stopped-packages " +
        "--es package ${instrumentation.targetContext.packageName}",
)

fun control(method: String, arg: String? = null): JSONObject {
    val result = instrumentation.targetContext.contentResolver
        .call(Uri.parse("content://$DRIVER.control"), method, arg, null)
    return JSONObject(result!!.getString("json")!!)
}

fun awaitQuiet(quietMs: Long = 1_000) {
    var last = control("status").getLong("lastSeq")
    var since = SystemClock.elapsedRealtime()
    poll("the driver journal never went quiet for $quietMs ms", timeoutMs = 10_000) {
        val seq = control("status").getLong("lastSeq")
        if (seq != last) {
            last = seq
            since = SystemClock.elapsedRealtime()
        }
        Unit.takeIf { SystemClock.elapsedRealtime() - since >= quietMs }
    }
}

fun <T : Any> poll(failure: String, timeoutMs: Long = 5_000, attempt: () -> T?): T {
    val deadline = SystemClock.elapsedRealtime() + timeoutMs
    while (SystemClock.elapsedRealtime() < deadline) {
        attempt()?.let { return it }
        SystemClock.sleep(100)
    }
    throw AssertionError(failure)
}
