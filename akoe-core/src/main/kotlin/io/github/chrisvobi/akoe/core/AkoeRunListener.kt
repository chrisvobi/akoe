package io.github.chrisvobi.akoe.core

import org.junit.runner.Result
import org.junit.runner.notification.RunListener

/**
 * Restores the device's accessibility and speech settings when the instrumentation run ends.
 * Register it with the instrumentation argument `listener=io.github.chrisvobi.akoe.core.AkoeRunListener`.
 */
class AkoeRunListener : RunListener() {
    override fun testRunFinished(result: Result) {
        AkoeDevice.restore()
    }
}
