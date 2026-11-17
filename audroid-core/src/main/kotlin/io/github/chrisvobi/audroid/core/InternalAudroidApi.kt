package io.github.chrisvobi.audroid.core

/**
 * Marks Audroid plumbing that is shared between Audroid's own modules. It is not part of the public
 * API: it can change or disappear in any release.
 */
@RequiresOptIn(
    message = "Audroid internal API: it can change in any release without notice.",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
annotation class InternalAudroidApi
