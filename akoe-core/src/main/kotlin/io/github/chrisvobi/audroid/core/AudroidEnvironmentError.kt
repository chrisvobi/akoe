package io.github.chrisvobi.audroid.core

/**
 * TalkBack, the Audroid driver or the device is not in a state Audroid can test with. This is a
 * setup problem, not an accessibility failure of the app under test.
 */
class AudroidEnvironmentError(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)
