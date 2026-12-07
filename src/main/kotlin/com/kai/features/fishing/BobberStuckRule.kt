package com.kai.features.fishing

/** When a bobber counts as stuck, apart from reading the world (see [FishingHookAlert]). */
object BobberStuckRule {
    /** How long (in ticks) the bobber must sit still under the water before it counts as stuck. */
    const val STUCK_TICKS = 30

    /** Moved less than this (squared distance) in a tick: still. */
    const val STILL_DISTANCE_SQ = 0.0004

    fun isStill(distanceSq: Double) = distanceSq <= STILL_DISTANCE_SQ

    /** [timer] is Hypixel's text over the bobber ("!!!" when a fish bit: it is pulled under then, but not stuck). */
    fun isStuck(stillTicks: Int, timer: String?, submerged: Boolean, inPlant: Boolean): Boolean =
        stillTicks >= STUCK_TICKS && timer != "!!!" && (submerged || inPlant)
}
