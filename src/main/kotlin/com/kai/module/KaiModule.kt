package com.kai.module

/**
 * Marks a Kotlin object as a module. [ModuleLoader] finds every module on startup and registers its
 * @[com.kai.api.event.HandleEvent] functions with [com.kai.api.event.KaiEvents].
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class KaiModule
