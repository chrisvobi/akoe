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

    fun clear() = uidsByPackage.clear()

    // Why: a UID freed by an uninstall can be reused by another app while still allowlisted.
    fun allows(uid: Int, packagesOfUid: Collection<String>): Boolean =
        uidsByPackage.any { (packageName, authorizedUid) -> authorizedUid == uid && packageName in packagesOfUid }
}
