package io.github.chrisvobi.audroid.core

import org.junit.runner.Result
import org.junit.runner.notification.RunListener

/**
 * Restores the device's accessibility and speech settings when the instrumentation run ends.
 * Register it with the instrumentation argument `listener=io.github.chrisvobi.audroid.core.AudroidRunListener`.
 */
class AudroidRunListener : RunListener() {
    @OptIn(InternalAudroidApi::class)
    override fun testRunFinished(result: Result) {
        AudroidDevice.restore()
    }
}
