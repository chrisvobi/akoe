package io.github.chrisvobi.audroid.driver

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AllowlistTest {

    private val allowlist = Allowlist()

    @Test
    fun unknownUidIsRefused() {
        assertFalse(allowlist.allows(10_001, listOf("app")))
    }

    @Test
    fun authorizedUidIsAllowedUntilItsPackageIsRevoked() {
        allowlist.authorize("app", 10_001)
        assertTrue(allowlist.allows(10_001, listOf("app")))

        allowlist.revoke("app")
        assertFalse(allowlist.allows(10_001, listOf("app")))
    }

    @Test
    fun revokeOnlyRemovesThatPackage() {
        allowlist.authorize("a", 10_001)
        allowlist.authorize("b", 10_002)

        allowlist.revoke("a")

        assertFalse(allowlist.allows(10_001, listOf("a")))
        assertTrue(allowlist.allows(10_002, listOf("b")))
    }

    @Test
    fun clearRemovesEveryPackage() {
        allowlist.authorize("a", 10_001)
        allowlist.authorize("b", 10_002)

        allowlist.clear()

        assertFalse(allowlist.allows(10_001, listOf("a")))
        assertFalse(allowlist.allows(10_002, listOf("b")))
    }

    @Test
    fun reauthorizingAPackageReplacesItsUid() {
        allowlist.authorize("app", 10_001)
        allowlist.authorize("app", 10_005)

        assertFalse(allowlist.allows(10_001, listOf("app")))
        assertTrue(allowlist.allows(10_005, listOf("app")))
    }

    @Test
    fun reusedUidOfAnotherPackageIsRefused() {
        allowlist.authorize("app", 10_001)

        assertFalse(allowlist.allows(10_001, listOf("other")))
        assertFalse(allowlist.allows(10_001, emptyList()))
    }

    @Test
    fun sharedUidIsAllowedWhenItContainsTheAuthorizedPackage() {
        allowlist.authorize("app", 10_001)

        assertTrue(allowlist.allows(10_001, listOf("other", "app")))
    }
}
