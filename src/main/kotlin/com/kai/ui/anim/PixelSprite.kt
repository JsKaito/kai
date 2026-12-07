package com.kai.ui.anim

import com.kai.Kai
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier

/**
 * A piece of pixel art made in code: [paint] gives the ARGB color of every pixel, and the result is uploaded once
 * as a texture. Drawing it is then a single blit, however detailed the art is, so a cutscene can have big sprites
 * without sending thousands of rectangles to the GUI every frame.
 *
 * Draw it inside a scaled pose: one texture pixel is one "art pixel" of the scene.
 */
class PixelSprite(
    private val name: String,
    val width: Int,
    val height: Int,
    private val paint: (x: Int, y: Int) -> Int,
) {
    private var identifier: Identifier? = null

    /** The texture, made on first use. Render thread only. */
    fun texture(): Identifier {
        identifier?.let { return it }
        val texture = DynamicTexture({ "${Kai.MOD_ID}_$name" }, width, height, true)
        val pixels = checkNotNull(texture.pixels) { "No pixels for sprite $name" }
        // NativeImage.setPixel takes ARGB
        for (y in 0 until height) {
            for (x in 0 until width) pixels.setPixel(x, y, paint(x, y))
        }
        texture.upload()
        val id = Identifier.fromNamespaceAndPath(Kai.MOD_ID, "dynamic/$name")
        Minecraft.getInstance().textureManager.register(id, texture)
        identifier = id
        return id
    }

    /** Draws the sprite with its top left corner at ([x], [y]); [color] tints it (white = as painted). */
    fun draw(context: GuiGraphicsExtractor, x: Float, y: Float, color: Int = -1) {
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(x, y)
        context.blit(RenderPipelines.GUI_TEXTURED, texture(), 0, 0, 0f, 0f, width, height, width, height, color)
        pose.popMatrix()
    }
}

/** Small helpers for painting pixel art and animating it. */
object Pixel {
    /** A repeatable pseudo random number 0..1 for a pixel, so painted art looks the same every time. */
    fun noise(x: Int, y: Int, seed: Int = 0): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 65535f
    }

    fun lerpColor(from: Int, to: Int, t: Float): Int {
        val p = t.coerceIn(0f, 1f)
        fun channel(shift: Int): Int {
            val a = (from ushr shift) and 0xFF
            val b = (to ushr shift) and 0xFF
            return (a + (b - a) * p).toInt().coerceIn(0, 255) shl shift
        }
        return channel(24) or channel(16) or channel(8) or channel(0)
    }

    /** [color] with its alpha multiplied by [alpha] (0..1). */
    fun fade(color: Int, alpha: Float): Int {
        val a = (((color ushr 24) and 0xFF) * alpha.coerceIn(0f, 1f)).toInt()
        return (a shl 24) or (color and 0xFFFFFF)
    }

    /** An opaque color from 0xRRGGBB. */
    fun rgb(rgb: Long): Int = (0xFF000000L or rgb).toInt()
}

/** Easing curves for 0..1 progress values. */
object Ease {
    fun progress(time: Float, start: Float, duration: Float): Float =
        if (duration <= 0f) (if (time >= start) 1f else 0f) else ((time - start) / duration).coerceIn(0f, 1f)

    fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * t

    fun outCubic(t: Float): Float {
        val p = 1 - t
        return 1 - p * p * p
    }

    fun inCubic(t: Float): Float = t * t * t

    fun inOutCubic(t: Float): Float =
        if (t < 0.5f) 4 * t * t * t else 1 - (-2 * t + 2).let { it * it * it } / 2

    fun outBack(t: Float, overshoot: Float = 1.70158f): Float {
        val c3 = overshoot + 1
        val p = t - 1
        return 1 + c3 * p * p * p + overshoot * p * p
    }
}
