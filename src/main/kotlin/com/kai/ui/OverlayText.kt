package com.kai.ui

import com.kai.ui.Render2D.font
import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * Overlay text with exact RGB colors. Minecraft's § codes only have 16 colors, so overlay text can also contain
 * the token `{#RRGGBB}`: the text after it uses that color, until the next token or § code.
 * Example: "§6-2{#E0332E}M" draws "-2" in gold and "M" in a deeper red.
 */
object OverlayText {
    private val tokenPattern = Regex("\\{#([0-9A-Fa-f]{6})}")

    /** The token that switches to [rgb]. */
    fun color(rgb: Int): String = "{#%06X}".format(rgb and 0xFFFFFF)

    private data class Segment(val text: String, val color: Int?)

    private fun segments(original: String): List<Segment> {
        val text = com.kai.utils.Lang.tr(original)
        val result = mutableListOf<Segment>()
        var color: Int? = null
        var last = 0
        for (match in tokenPattern.findAll(text)) {
            if (match.range.first > last) result += Segment(text.substring(last, match.range.first), color)
            color = 0xFF000000.toInt() or match.groupValues[1].toInt(16)
            last = match.range.last + 1
        }
        if (last < text.length) result += Segment(text.substring(last), color)
        return result
    }

    /** Color codes only: bold and the other styles stay, so the outline keeps the width of the text. */
    private val colorCodePattern = Regex("§[0-9a-fA-F]")

    /**
     * The "Full Shadow" style: the text drawn in near black one pixel away in all 8 directions, like the outline
     * of glowing sign text, before the text itself is drawn on top.
     */
    private fun drawOutline(context: GuiGraphicsExtractor, text: String, x: Int, y: Int) {
        val plain = segments(text).joinToString("") { it.text }.replace(colorCodePattern, "")
        for (dx in -1..1) for (dy in -1..1) {
            if (dx != 0 || dy != 0) context.text(font, plain, x + dx, y + dy, OUTLINE_COLOR, false)
        }
    }

    private const val OUTLINE_COLOR = 0xFF101010.toInt()

    /** Width of the text without the color tokens. */
    fun width(text: String): Int = segments(text).sumOf { font.width(it.text) }

    fun draw(context: GuiGraphicsExtractor, text: String, x: Int, y: Int, baseColor: Int, shadow: Boolean) {
        if (Theme.fullShadow) drawOutline(context, text, x, y)
        var cursor = x
        for (segment in segments(text)) {
            context.text(font, segment.text, cursor, y, segment.color ?: baseColor, shadow)
            cursor += font.width(segment.text)
        }
    }
}
