package com.kai.events.skyblock

import com.kai.api.event.KaiEvent

/** The bits in the purse changed. [difference] is positive for a gain and negative for what was spent. */
class BitsUpdateEvent(val bits: Int, val bitsAvailable: Int, val difference: Int) : KaiEvent() {
    val isGain: Boolean get() = difference > 0
}
