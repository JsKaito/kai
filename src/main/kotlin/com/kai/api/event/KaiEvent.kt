package com.kai.api.event

/**
 * Base class of every event of the mod. Listen to an event with a function annotated with @[HandleEvent]
 * inside an object annotated with @[com.kai.module.KaiModule].
 */
abstract class KaiEvent protected constructor() {
    var isCancelled: Boolean = false
        private set

    /**
     * Sends the event to every listener.
     * @return true if the event was cancelled by a listener.
     */
    fun post(): Boolean {
        KaiEvents.getEventHandler(javaClass).post(this)
        return isCancelled
    }

    interface Cancellable {
        fun cancel() {
            (this as KaiEvent).isCancelled = true
        }
    }
}
