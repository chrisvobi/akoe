package io.github.chrisvobi.audroid.driver

import android.os.SystemClock

internal object Driver {
    val allowlist = Allowlist()
    val journal = Journal(capacity = 10_000, clock = SystemClock::elapsedRealtime)

    @Volatile
    var device: Device? = null

    val control = Control(allowlist, journal) { device }
}
