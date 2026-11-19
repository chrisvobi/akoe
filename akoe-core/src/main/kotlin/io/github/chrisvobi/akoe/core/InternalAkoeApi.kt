package io.github.chrisvobi.akoe.core

/**
 * Marks Akoe plumbing that is shared between Akoe's own modules. It is not part of the public
 * API: it can change or disappear in any release.
 */
@RequiresOptIn(
    message = "Akoe internal API: it can change in any release without notice.",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS, AnnotationTarget.CONSTRUCTOR, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
annotation class InternalAkoeApi
