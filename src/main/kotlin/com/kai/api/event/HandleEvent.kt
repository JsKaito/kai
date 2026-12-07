package com.kai.api.event

import kotlin.reflect.KClass

/**
 * Marks a function as an event listener. The function must be declared directly inside an object annotated
 * with @[com.kai.module.KaiModule], and either take the event as its only parameter, or take no
 * parameters and name the event with [eventType].
 */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class HandleEvent(
    /**
     * The event to listen to, for functions without parameters.
     */
    val eventType: KClass<out KaiEvent> = KaiEvent::class,

    /**
     * If the event should only be received while on SkyBlock.
     */
    val onlyOnSkyblock: Boolean = false,

    /**
     * The order the listener is called in relative to other listeners of the same event.
     * Lower number means it is called earlier. See the companion object for predefined priorities.
     */
    val priority: Int = 0,

    /**
     * If true, the listener is still called after another listener cancelled the event.
     */
    val receiveCancelled: Boolean = false,
) {
    companion object {
        const val HIGHEST = -2 // First to execute
        const val HIGH = -1
        const val LOW = 1
        const val LOWEST = 2 // Last to execute
    }
}
