package com.kai.ui

import kotlin.math.exp

/**
 * A value that moves smoothly towards a target, independent of the frame rate.
 * Call [update] once per frame with the target and read [value].
 */
class AnimatedFloat(initial: Float = 0f, private val speed: Float = 14f) {
    var value: Float = initial
        private set

    private var lastUpdate = System.nanoTime()

    fun update(target: Float): Float {
        val now = System.nanoTime()
        val deltaSeconds = ((now - lastUpdate) / 1_000_000_000.0).coerceAtMost(0.1)
        lastUpdate = now
        value += ((target - value) * (1 - exp(-deltaSeconds * speed))).toFloat()
        if (kotlin.math.abs(target - value) < 0.001f) value = target
        return value
    }

    fun snap(target: Float) {
        value = target
        lastUpdate = System.nanoTime()
    }
}

/** Smooth ease-out curve for 0..1 progress values. */
fun easeOutCubic(t: Float): Float {
    val p = 1 - t.coerceIn(0f, 1f)
    return 1 - p * p * p
}
