package io.github.chrisvobi.akoe.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInFrontTest {

    private val clock = FakeClock()

    @Test
    fun anotherAppInFrontIsAnEnvironmentErrorNamingIt() {
        val error = assertThrows(AkoeEnvironmentError::class.java) {
            awaitAppInFront("app", 3_000, clock) { "com.other" }
        }

        assertEquals(
            "app is not in front: a window of com.other has input focus, so TalkBack would not read the app. " +
                "Close what covers it, such as a system dialog or TalkBack's tutorial. (waited 3000 ms)",
            error.message,
        )
    }

    @Test
    fun noReadableFocusedWindowIsAnEnvironmentError() {
        val error = assertThrows(AkoeEnvironmentError::class.java) {
            awaitAppInFront("app", 3_000, clock) { null }
        }

        assertTrue(error.message, error.message!!.startsWith("app is not in front: no readable window has input focus"))
    }

    @Test
    fun theAppMayTakeFocusLate() {
        awaitAppInFront("app", 3_000, clock) { if (clock.now < 300) null else "app" }

        assertEquals(300L, clock.now)
    }
}
