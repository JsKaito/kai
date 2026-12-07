package com.kai.api.event

import com.kai.Kai
import com.kai.module.KaiModule
import java.lang.reflect.Method

/**
 * Central event bus. Module objects are registered here by [com.kai.module.ModuleLoader], and every
 * function annotated with @[HandleEvent] becomes a listener.
 */
object KaiEvents {
    private val listeners: MutableMap<Class<out KaiEvent>, MutableList<EventListener>> = mutableMapOf()
    private val handlers: MutableMap<Class<out KaiEvent>, EventHandler<out KaiEvent>> = mutableMapOf()

    fun register(instance: Any) {
        for (method in instance.javaClass.declaredMethods) {
            val (options, eventType) = getEventData(method) ?: continue
            listeners.getOrPut(eventType) { mutableListOf() }.add(EventListener(method, instance, options))
        }
        handlers.clear()
    }

    fun clear() {
        listeners.clear()
        handlers.clear()
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : KaiEvent> getEventHandler(event: Class<T>): EventHandler<T> = handlers.getOrPut(event) {
        EventHandler(event, getEventClasses(event).flatMap { listeners[it].orEmpty() })
    } as EventHandler<T>

    private val Method.fullName: String get() = "${declaringClass.name}.$name"

    @Suppress("UNCHECKED_CAST")
    private fun getEventData(method: Method): Pair<HandleEvent, Class<out KaiEvent>>? {
        val options = method.getAnnotation(HandleEvent::class.java) ?: return null
        if (!method.declaringClass.isAnnotationPresent(KaiModule::class.java)) {
            invalidListener("${method.fullName} must be inside an object annotated with @KaiModule")
            return null
        }

        return when (method.parameterCount) {
            0 -> {
                val type = options.eventType.java
                if (type == KaiEvent::class.java) {
                    invalidListener("${method.fullName} has no event parameter, so it must set @HandleEvent(eventType = ...)")
                    return null
                }
                options to type
            }

            1 -> {
                val type = method.parameterTypes.first()
                if (!KaiEvent::class.java.isAssignableFrom(type)) {
                    invalidListener("${method.fullName} must take a KaiEvent as its parameter")
                    return null
                }
                options to type as Class<out KaiEvent>
            }

            else -> {
                invalidListener("${method.fullName} must have zero or one parameter")
                null
            }
        }
    }

    private fun invalidListener(message: String) {
        if (Kai.isDevEnvironment) error(message)
        Kai.logger.error(message)
    }

    /**
     * Returns the class itself and all its super classes up to [KaiEvent], so that listening to a parent event
     * also receives its child events.
     */
    private fun getEventClasses(clazz: Class<*>): List<Class<*>> {
        val classes = mutableListOf<Class<*>>(clazz)
        var current = clazz.superclass
        while (current != null && current != KaiEvent::class.java && current != CancellableKaiEvent::class.java) {
            classes.add(current)
            current = current.superclass
        }
        return classes
    }
}
