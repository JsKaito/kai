package com.kai.ui.anim

import com.kai.Kai
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

//? if >=26.3 {
import com.mojang.renderpearl.api.textures.FilterMode
//?} else {
/*import com.mojang.blaze3d.textures.FilterMode
*///?}

/**
 * A detailed picture (like an island render) that looks smooth at any size: it is shrunk, averaging its pixels, to
 * about the real screen pixels it covers, and drawn with linear filtering. Unlike [PixelSprite], whose pixels stay
 * sharp squares, scaling it never leaves jagged edges or lost detail. The texture is made again when the window or the
 * GUI scale changes how big it is drawn.
 */
class SmoothImage(private val name: String, val pixels: IntArray, val width: Int, val height: Int) {
    private var identifier: Identifier? = null
    private var textureWidth = 0
    private var textureHeight = 0
    /** The texture made before the current one, still alive: draws earlier in the same frame may use it. */
    private var previous: Identifier? = null
    private var builds = 0

    /**
     * Draws the picture over [w] x [h] at ([x], [y]), tinted by [color]. [largest] is the biggest width it is drawn at
     * (when it grows under the mouse), so the texture has enough pixels for it.
     */
    fun draw(context: GuiGraphicsExtractor, x: Float, y: Float, w: Float, h: Float, color: Int = -1, largest: Float = w) {
        if (w <= 0f || h <= 0f) return
        val id = texture(largest)
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(x, y)
        pose.scale(w / textureWidth, h / textureHeight)
        context.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0f, 0f, textureWidth, textureHeight, textureWidth, textureHeight, color)
        pose.popMatrix()
    }

    /** The texture for drawing [largest] GUI pixels wide. Render thread only. */
    private fun texture(largest: Float): Identifier {
        val scale = Minecraft.getInstance().window.guiScale.coerceAtLeast(1)
        val wanted = ceil(largest * scale).toInt().coerceIn(1, width)
        identifier?.let { if (abs(textureWidth - wanted) <= maxOf(2, textureWidth / 25)) return it }
        val tw = wanted
        val th = (height * tw / width.toFloat()).roundToInt().coerceAtLeast(1)
        val small = if (tw == width) pixels.copyOf() else shrink(pixels, width, height, tw, th)
        bleed(small, tw, th)
        val texture = SmoothTexture(java.util.function.Supplier { "${Kai.MOD_ID}_$name" }, tw, th)
        val target = checkNotNull(texture.pixels) { "No pixels for image $name" }
        for (py in 0 until th) for (px in 0 until tw) target.setPixel(px, py, small[py * tw + px])
        texture.upload()
        // A new name every time: the texture of the last size stays alive for draws already sent this frame, and the
        // one before it (no longer used by anything) is let go
        val id = Identifier.fromNamespaceAndPath(Kai.MOD_ID, "dynamic/smooth_${name}_${builds++}")
        val manager = Minecraft.getInstance().textureManager
        manager.register(id, texture)
        previous?.let { manager.release(it) }
        previous = identifier
        identifier = id
        textureWidth = tw
        textureHeight = th
        return id
    }

    /** A texture read with linear filtering, so it blends between its pixels when scaled. */
    private class SmoothTexture(label: java.util.function.Supplier<String>, w: Int, h: Int) : DynamicTexture(label, w, h, true) {
        init {
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)
        }
    }

    companion object {
        /** Shrinks ARGB [src] to [tw] x [th], every pixel the average of the ones it covers (weighted by their alpha). */
        fun shrink(src: IntArray, sw: Int, sh: Int, tw: Int, th: Int): IntArray {
            val out = IntArray(tw * th)
            for (y in 0 until th) {
                val y0 = y * sh / th
                val y1 = ((y + 1) * sh / th).coerceAtLeast(y0 + 1)
                for (x in 0 until tw) {
                    val x0 = x * sw / tw
                    val x1 = ((x + 1) * sw / tw).coerceAtLeast(x0 + 1)
                    var a = 0L; var r = 0L; var g = 0L; var b = 0L; var n = 0
                    for (yy in y0 until y1) {
                        val row = yy * sw
                        for (xx in x0 until x1) {
                            val c = src[row + xx]
                            val ca = (c ushr 24) and 0xFF
                            a += ca; r += ((c shr 16) and 0xFF) * ca; g += ((c shr 8) and 0xFF) * ca; b += (c and 0xFF) * ca; n++
                        }
                    }
                    out[y * tw + x] = if (a == 0L) 0 else ((a / n).toInt() shl 24) or ((r / a).toInt() shl 16) or ((g / a).toInt() shl 8) or (b / a).toInt()
                }
            }
            return out
        }

        /**
         * Gives the empty pixels next to the picture the color of their neighbours (still fully clear), so linear
         * filtering does not blend a dark rim into its edges.
         */
        fun bleed(px: IntArray, w: Int, h: Int) {
            val copy = px.copyOf()
            for (y in 0 until h) for (x in 0 until w) {
                if (copy[y * w + x] ushr 24 != 0) continue
                var r = 0; var g = 0; var b = 0; var n = 0
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx
                    val ny = y + dy
                    if (nx !in 0 until w || ny !in 0 until h) continue
                    val c = copy[ny * w + nx]
                    if (c ushr 24 == 0) continue
                    r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF; n++
                }
                if (n > 0) px[y * w + x] = ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
    }
}
