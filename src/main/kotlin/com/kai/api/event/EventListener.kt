package com.kai.api.event

import com.kai.utils.SkyBlockUtils
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

/**
 * One registered listener: a function of a module object plus its @[HandleEvent] options.
 */
class EventListener(
    val method: Method,
    private val instance: Any,
    options: HandleEvent,
) {
    val name: String = "${method.declaringClass.simpleName}.${method.name}"
    val priority: Int = options.priority
    val receiveCancelled: Boolean = options.receiveCancelled
    private val onlyOnSkyblock: Boolean = options.onlyOnSkyblock
    private val hasParameter: Boolean = method.parameterCount == 1

    init {
        method.isAccessible = true
    }

    fun shouldInvoke(event: KaiEvent): Boolean {
        if (event.isCancelled && !receiveCancelled) return false
        if (onlyOnSkyblock && !SkyBlockUtils.inSkyBlock) return false
        return true
    }

    fun invoke(event: KaiEvent) {
        try {
            if (hasParameter) method.invoke(instance, event) else method.invoke(instance)
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
    }
}
