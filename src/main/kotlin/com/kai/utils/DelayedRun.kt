package com.kai.utils

import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.TickEvent
import com.kai.module.KaiModule
import com.kai.test.command.ErrorManager
import com.kai.utils.SimpleTimeMark.Companion.fromNow
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration

/**
 * Runs code later on the client thread.
 */
@KaiModule
object DelayedRun {
    private class Task(val runAt: SimpleTimeMark, val block: () -> Unit)

    private val tasks = ConcurrentLinkedQueue<Task>()

    fun runDelayed(delay: Duration, block: () -> Unit) {
        tasks.add(Task(delay.fromNow(), block))
    }

    fun runNextTick(block: () -> Unit) {
        tasks.add(Task(SimpleTimeMark.farPast(), block))
    }

    @HandleEvent(priority = HandleEvent.HIGHEST)
    fun onTick(event: TickEvent) {
        val iterator = tasks.iterator()
        while (iterator.hasNext()) {
            val task = iterator.next()
            if (!task.runAt.isInPast() && !task.runAt.isFarPast()) continue
            iterator.remove()
            try {
                task.block()
            } catch (e: Throwable) {
                ErrorManager.logError(e, "Error in a delayed task")
            }
        }
    }
}
