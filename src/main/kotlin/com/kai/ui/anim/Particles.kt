package com.kai.ui.anim

import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.math.roundToInt

/**
 * Pixel-art particles: squares and four-point sparkles on the scene's grid. Positions are in art pixels, speeds in
 * art pixels per second. Kept small on purpose (a few hundred at most): each one is a rectangle sent to the GUI.
 */
class Particles(private val max: Int = 350) {
    class Particle(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        val color: Int,
        /** Life in seconds. */
        val life: Float,
        val size: Int = 1,
        val gravity: Float = 0f,
        /** Fraction of the speed lost per second. */
        val drag: Float = 0f,
        val sparkle: Boolean = false,
    ) {
        var age = 0f
    }

    private val particles = ArrayList<Particle>()

    val count get() = particles.size

    fun add(particle: Particle) {
        if (particles.size >= max) particles.removeAt(0)
        particles += particle
    }

    fun update(seconds: Float) {
        if (seconds <= 0f) return
        val iterator = particles.iterator()
        while (iterator.hasNext()) {
            val p = iterator.next()
            p.age += seconds
            if (p.age >= p.life) {
                iterator.remove()
                continue
            }
            val keep = (1 - p.drag * seconds).coerceIn(0f, 1f)
            p.vx *= keep
            p.vy = p.vy * keep + p.gravity * seconds
            p.x += p.vx * seconds
            p.y += p.vy * seconds
        }
    }

    fun clear() = particles.clear()

    /** Draws every particle; [alpha] fades them all (0..1). Call inside the scene's art-pixel pose. */
    fun draw(context: GuiGraphicsExtractor, alpha: Float) {
        for (p in particles) {
            val left = p.life - p.age
            // Fade out over the last 40% of the life
            val lifeAlpha = (left / (p.life * 0.4f)).coerceIn(0f, 1f)
            val color = Pixel.fade(p.color, lifeAlpha * alpha)
            if ((color ushr 24) < 4) continue
            val x = p.x.roundToInt()
            val y = p.y.roundToInt()
            if (p.sparkle) {
                // A plus sign that shrinks to a dot as it dies
                val arm = if (lifeAlpha > 0.5f) p.size else 0
                context.fill(x, y, x + 1, y + 1, color)
                if (arm > 0) {
                    context.fill(x - arm, y, x, y + 1, color)
                    context.fill(x + 1, y, x + 1 + arm, y + 1, color)
                    context.fill(x, y - arm, x + 1, y, color)
                    context.fill(x, y + 1, x + 1, y + 1 + arm, color)
                }
            } else {
                context.fill(x, y, x + p.size, y + p.size, color)
            }
        }
    }
}
