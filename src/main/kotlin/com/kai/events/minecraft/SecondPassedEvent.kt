package com.kai.events.minecraft

import com.kai.api.event.KaiEvent

/**
 * Posted once per second.
 */
class SecondPassedEvent(val totalSeconds: Int) : KaiEvent() {
    /** True every [seconds] seconds. */
    fun repeatSeconds(seconds: Int): Boolean = totalSeconds % seconds == 0
}
