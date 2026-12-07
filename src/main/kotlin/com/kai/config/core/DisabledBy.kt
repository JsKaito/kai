package com.kai.config.core

/**
 * Greys out an option in the config screen, and stops it from being changed, while the boolean option [field] of
 * the same class is on (or off, with [whenOn] false). Example: the Price Source is locked while Ironman Mode is on.
 */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FIELD)
annotation class DisabledBy(val field: String, val whenOn: Boolean = true)
