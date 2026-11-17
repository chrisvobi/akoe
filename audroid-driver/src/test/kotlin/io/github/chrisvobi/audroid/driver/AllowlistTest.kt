package io.github.chrisvobi.audroid.driver

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AllowlistTest {

    private val allowlist = Allowlist()

    @Test
    fun unknownUidIsRefused() {
        assertFalse(10_001 in allowlist)
    }

    @Test
    fun authorizedUidIsAllowedUntilItsPackageIsRevoked() {
        allowlist.authorize("app", 10_001)
        assertTrue(10_001 in allowlist)

        allowlist.revoke("app")
        assertFalse(10_001 in allowlist)
    }

    @Test
    fun revokeOnlyRemovesThatPackage() {
        allowlist.authorize("a", 10_001)
        allowlist.authorize("b", 10_002)

        allowlist.revoke("a")

        assertFalse(10_001 in allowlist)
        assertTrue(10_002 in allowlist)
    }

    @Test
    fun reauthorizingAPackageReplacesItsUid() {
        allowlist.authorize("app", 10_001)
        allowlist.authorize("app", 10_005)

        assertFalse(10_001 in allowlist)
        assertTrue(10_005 in allowlist)
    }
}
