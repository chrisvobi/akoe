package io.github.chrisvobi.akoe.sample

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class KnownIssue(val reason: String)
