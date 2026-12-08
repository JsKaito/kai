package com.kai.ui

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Drawing helpers on top of Minecraft's GUI renderer: rounded rectangles, outlines, shadows and gradients.
 */
object Render2D {
    val font: Font get() = Minecraft.getInstance().font

    /** How far row [row] of a corner with [radius] is pushed inwards. */
    private fun cornerInset(radius: Int, row: Int): Int {
        val dy = radius - row - 0.5
        return (radius - sqrt(max(0.0, radius * radius - dy * dy))).let { ceil(it - 0.25).toInt() }
    }

    fun GuiGraphicsExtractor.roundedRect(x: Int, y: Int, width: Int, height: Int, radius: Int, color: Int) {
        if (width <= 0 || height <= 0) return
        val r = min(radius, min(width, height) / 2)
        if (r <= 0) {
            fill(x, y, x + width, y + height, color)
            return
        }
        for (row in 0 until r) {
            val inset = cornerInset(r, row)
            fill(x + inset, y + row, x + width - inset, y + row + 1, color)
            fill(x + inset, y + height - row - 1, x + width - inset, y + height - row, color)
        }
        fill(x, y + r, x + width, y + height - r, color)
    }

    /** A 1 pixel border following the rounded corners. */
    fun GuiGraphicsExtractor.roundedOutline(x: Int, y: Int, width: Int, height: Int, radius: Int, color: Int) {
        if (width <= 1 || height <= 1) return
        val r = min(radius, min(width, height) / 2)
        if (r <= 0) {
            outline(x, y, width, height, color)
            return
        }
        // Straight edges
        fill(x + r, y, x + width - r, y + 1, color)
        fill(x + r, y + height - 1, x + width - r, y + height, color)
        fill(x, y + r, x + 1, y + height - r, color)
        fill(x + width - 1, y + r, x + width, y + height - r, color)
        // Corners: on each row draw from this row's inset to the row above's inset, so the arc has no gaps
        for (row in 0 until r) {
            val inset = cornerInset(r, row)
            val previous = if (row == 0) r else cornerInset(r, row - 1)
            val end = max(inset + 1, previous)
            for (rowY in intArrayOf(y + row, y + height - row - 1)) {
                fill(x + inset, rowY, x + end, rowY + 1, color)
                fill(x + width - end, rowY, x + width - inset, rowY + 1, color)
            }
        }
    }

    /** A soft shadow around a rounded rectangle. */
    fun GuiGraphicsExtractor.shadow(x: Int, y: Int, width: Int, height: Int, radius: Int, strength: Int = 60) {
        for (i in 1..4) {
            val alpha = strength * (5 - i) / 10
            roundedRect(x - i, y - i + 2, width + i * 2, height + i * 2, radius + i, Theme.withAlpha(0, alpha))
        }
    }

    /** A vertical gradient from [top] to [bottom]. */
    fun GuiGraphicsExtractor.verticalGradient(x1: Int, y1: Int, x2: Int, y2: Int, top: Int, bottom: Int) =
        fillGradient(x1, y1, x2, y2, top, bottom)

    fun GuiGraphicsExtractor.drawText(text: String, x: Int, y: Int, color: Int = Theme.TEXT, shadow: Boolean = false) {
        text(font, com.kai.utils.Lang.tr(text), x, y, color, shadow)
    }

    fun GuiGraphicsExtractor.drawCenteredText(text: String, centerX: Int, y: Int, color: Int = Theme.TEXT, shadow: Boolean = false) {
        val shown = com.kai.utils.Lang.tr(text)
        text(font, shown, centerX - font.width(shown) / 2, y, color, shadow)
    }

    /** Text where every character is colored along a gradient. */
    /** Text colored along a gradient, one character at a time (so it cannot hold § codes: use [bold] instead). */
    fun GuiGraphicsExtractor.gradientText(
        text: String,
        x: Int,
        y: Int,
        from: Int,
        to: Int,
        shadow: Boolean = false,
        bold: Boolean = false,
    ) {
        var cursor = x
        val last = (text.length - 1).coerceAtLeast(1)
        text.forEachIndexed { index, char ->
            val str = if (bold) "§l$char" else char.toString()
            text(font, str, cursor, y, Theme.lerpColor(from, to, index.toFloat() / last), shadow)
            cursor += font.width(str)
        }
    }

    fun textWidth(text: String): Int = font.width(com.kai.utils.Lang.tr(text))

    fun isInside(mouseX: Double, mouseY: Double, x: Int, y: Int, width: Int, height: Int): Boolean =
        mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height
}
