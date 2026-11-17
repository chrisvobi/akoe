package io.github.chrisvobi.audroid.driver

import java.util.concurrent.ConcurrentHashMap

internal class Allowlist {

    private val uidsByPackage = ConcurrentHashMap<String, Int>()

    fun authorize(packageName: String, uid: Int) {
        uidsByPackage[packageName] = uid
    }

    fun revoke(packageName: String) {
        uidsByPackage.remove(packageName)
    }

    operator fun contains(uid: Int): Boolean = uid in uidsByPackage.values
}
