package com.kai.config.core

/**
 * An option that stays usable while the "Enabled" toggle of its class is off. Without it, every option of a class
 * with an "enabled" toggle is greyed out and locked while that toggle is off.
 */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FIELD)
annotation class Independent
