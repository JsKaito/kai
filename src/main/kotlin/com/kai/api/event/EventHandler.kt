package com.kai.api.event

import com.kai.test.command.ErrorManager
import com.kai.utils.ChatUtils

/**
 * Posts one event type to all of its listeners, sorted by priority. Errors in a listener are logged and do not
 * stop the other listeners.
 */
class EventHandler<T : KaiEvent>(
    eventClass: Class<T>,
    listeners: List<EventListener>,
) {
    val name: String = eventClass.name.substringAfterLast('.').replace('$', '.')
    private val listeners: List<EventListener> = listeners.sortedBy { it.priority }

    var invokeCount: Long = 0L
        private set

    fun post(event: T) {
        invokeCount++
        var errors = 0

        for (listener in listeners) {
            if (!listener.shouldInvoke(event)) continue
            try {
                listener.invoke(event)
            } catch (e: Throwable) {
                errors++
                if (errors <= MAX_LOGGED_ERRORS) {
                    ErrorManager.logError(e, "Caught ${e::class.simpleName} in ${listener.name} at $name")
                }
            }
        }

        if (errors > MAX_LOGGED_ERRORS) {
            ChatUtils.error("${errors - MAX_LOGGED_ERRORS} more errors in $name are hidden!")
        }
    }

    private companion object {
        const val MAX_LOGGED_ERRORS = 3
    }
}
