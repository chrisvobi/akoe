package io.github.chrisvobi.audroid.driver

import android.os.SystemClock

internal object Driver {
    val allowlist = Allowlist()
    val journal = Journal(capacity = 10_000, clock = SystemClock::elapsedRealtime)
    val control = Control(allowlist, journal)
}
