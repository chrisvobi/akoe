package io.github.chrisvobi.akoe.core

/**
 * TalkBack, the Akoe driver or the device is not in a state Akoe can test with. This is a
 * setup problem, not an accessibility failure of the app under test.
 */
class AkoeEnvironmentError(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)
