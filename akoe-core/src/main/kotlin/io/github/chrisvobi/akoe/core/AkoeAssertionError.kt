package io.github.chrisvobi.akoe.core

/** TalkBack did not do what the test expected of the app: an accessibility failure, not a setup problem. */
class AkoeAssertionError(message: String) : AssertionError(message)
