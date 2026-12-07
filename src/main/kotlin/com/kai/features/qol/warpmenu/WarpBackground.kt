package com.kai.features.qol.warpmenu

import com.kai.ui.anim.Pixel
import com.kai.ui.anim.PixelSprite
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/**
 * The quiet backdrop of the warp map, painted once into a small texture stretched over the screen:
 * - nebulas of pink, purple, lilac and a little teal, wispy, with brighter threads where they are thickest; a light
 *   lilac one up and to the left so the dark End stands out against it;
 * - a faint band of dust and stars across the sky, from the top left to the bottom right;
 * - far away stars, some with a soft glow.
 * It stays dim and see-through so the islands remain what you look at.
 */
object WarpBackground {
    const val WIDTH = 480
    const val HEIGHT = 270

    /** A nebula: its middle and size as shares of the screen, its color and how strong it gets. */
    private class Cloud(val x: Float, val y: Float, val radius: Float, val color: Int, val strength: Float, val seed: Int)

    private val clouds = listOf(
        // Behind The End: light lilac, so the dark island has something bright behind it
        Cloud(0.10f, 0.16f, 0.34f, 0xC9A6F0, 0.55f, 11),
        Cloud(0.20f, 0.06f, 0.22f, 0xF0A8D8, 0.32f, 13),
        // Rose and purple across the top
        Cloud(0.62f, 0.06f, 0.26f, 0xD9609E, 0.30f, 37),
        Cloud(0.90f, 0.30f, 0.24f, 0x9B5BD6, 0.28f, 43),
        // Purple and pink down the left
        Cloud(0.12f, 0.60f, 0.26f, 0x8A4FC8, 0.28f, 59),
        Cloud(0.30f, 0.92f, 0.30f, 0xE07AB8, 0.26f, 41),
        // Teal and violet at the bottom right
        Cloud(0.88f, 0.86f, 0.34f, 0x2A9AAE, 0.22f, 23),
        Cloud(0.66f, 0.98f, 0.24f, 0xB070E0, 0.24f, 67),
        // A faint veil in the middle, behind the Hub
        Cloud(0.50f, 0.50f, 0.50f, 0x5A4AA8, 0.10f, 53),
    )

    private val GLOW = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)

    val sprite: PixelSprite by lazy { PixelSprite("warp_background", WIDTH, HEIGHT) { x, y -> paint(x, y) } }

    private fun smooth(t: Float) = t * t * (3 - 2 * t)

    /** Value noise 0..1, smooth between points [scale] pixels apart. */
    private fun valueNoise(x: Float, y: Float, scale: Float, seed: Int): Float {
        val fx = x / scale
        val fy = y / scale
        val ix = floor(fx).toInt()
        val iy = floor(fy).toInt()
        val tx = smooth(fx - ix)
        val ty = smooth(fy - iy)
        val a = Pixel.noise(ix, iy, seed)
        val b = Pixel.noise(ix + 1, iy, seed)
        val c = Pixel.noise(ix, iy + 1, seed)
        val d = Pixel.noise(ix + 1, iy + 1, seed)
        val top = a + (b - a) * tx
        return top + ((c + (d - c) * tx) - top) * ty
    }

    /** Wispy noise: a few layers of value noise, big to small. */
    private fun wisps(x: Float, y: Float, seed: Int): Float {
        var sum = 0f
        var amp = 0.55f
        var scale = 90f
        for (octave in 0 until 4) {
            sum += valueNoise(x, y, scale, seed + octave * 101) * amp
            amp *= 0.5f
            scale *= 0.5f
        }
        return sum / 1.03f
    }

    /** The ARGB color of one pixel of the backdrop (mostly see-through: it goes over the dark gradient). */
    fun paint(x: Int, y: Int): Int {
        var r = 0f
        var g = 0f
        var b = 0f
        var a = 0f
        fun add(color: Int, amount: Float, light: Float = 0f) {
            // light: 0..1, how far the color goes toward white
            r += (((color shr 16) and 0xFF) + (255 - ((color shr 16) and 0xFF)) * light) * amount
            g += (((color shr 8) and 0xFF) + (255 - ((color shr 8) and 0xFF)) * light) * amount
            b += ((color and 0xFF) + (255 - (color and 0xFF)) * light) * amount
            a += amount
        }
        val u = x / WIDTH.toFloat()
        val v = y / HEIGHT.toFloat()
        for (cloud in clouds) {
            val dx = (u - cloud.x) * 16f / 9f
            val dy = v - cloud.y
            val falloff = max(0f, 1 - sqrt(dx * dx + dy * dy) / cloud.radius)
            if (falloff <= 0f) continue
            val n = wisps(x.toFloat(), y.toFloat(), cloud.seed)
            val thick = smooth(((n - 0.25f) / 0.55f).coerceIn(0f, 1f))
            val density = smooth(falloff) * thick * cloud.strength
            if (density <= 0f) continue
            // Brighter threads where the nebula is thickest
            add(cloud.color, density, (thick - 0.55f).coerceAtLeast(0f) * 0.9f)
        }
        // The band of dust across the sky: top left to bottom right
        val wide = u * 16f / 9f
        val along = (0.912f * wide + 0.41f * (v - 0.1f)) / 1.95f
        val across = -0.41f * wide + 0.912f * (v - 0.1f)
        val band = exp(-(across * across) / (0.11f * 0.11f))
        if (band > 0.01f) {
            val dust = wisps(x * 1.6f, y * 1.6f, 211)
            add(0xB9A8E8, band * smooth(((dust - 0.35f) / 0.5f).coerceIn(0f, 1f)) * 0.16f * (0.6f + 0.4f * along.coerceIn(0f, 1f)))
        }
        // Far away stars: more of them in the band, a few with a soft glow around
        val star = Pixel.noise(x, y, 913)
        val threshold = 0.9965f - 0.004f * band
        var starLight = 0f
        if (star > threshold) {
            starLight = 0.3f + (star - threshold) / (1 - threshold) * 0.5f
        } else {
            for ((ox, oy) in GLOW) {
                if (Pixel.noise(x + ox, y + oy, 913) > 0.9993f) starLight = max(starLight, 0.18f)
            }
        }
        if (starLight > 0f) add(0xE4E8FF, starLight)
        // A little grain so the nebulas do not band
        val grain = (Pixel.noise(x, y, 77) - 0.5f) * 0.02f
        val alpha = (a + grain).coerceIn(0f, 0.85f)
        if (alpha <= 0.004f || a <= 0f) return 0
        val cr = (r / a).coerceIn(0f, 255f)
        val cg = (g / a).coerceIn(0f, 255f)
        val cb = (b / a).coerceIn(0f, 255f)
        return ((alpha * 255).toInt() shl 24) or (cr.toInt() shl 16) or (cg.toInt() shl 8) or cb.toInt()
    }
}
