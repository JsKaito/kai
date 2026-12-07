package com.kai.events.minecraft

import com.kai.api.event.KaiEvent

/**
 * Posted at the end of every client tick (20 times per second).
 */
class TickEvent(val tick: Int) : KaiEvent() {
    /** True every [ticks] ticks. */
    fun isMod(ticks: Int, offset: Int = 0): Boolean = (tick + offset) % ticks == 0
}
