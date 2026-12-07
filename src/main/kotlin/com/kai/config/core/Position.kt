package com.kai.config.core

import com.google.gson.annotations.Expose
import com.kai.config.core.gui.GuiEditManager
import com.kai.ui.OverlayLine
import com.kai.ui.OverlayRenderer
import com.kai.ui.toOverlayLine
import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * Screen location and scale of an overlay. Store one in the feature's config and draw with [renderStrings]
 * (text only) or [renderLines] (lines with optional item icons) inside a GuiRenderEvent listener.
 * Every rendered position can be moved with /kai gui.
 */
class Position(
    @Expose var x: Int = 10,
    @Expose var y: Int = 10,
    @Expose var scale: Float = 1f,
) {
    /**
     * Draws an overlay at this position in the current theme style, and registers it in the position editor
     * under [label]. [title] is shown as a header above the [lines].
     */
    fun renderLines(context: GuiGraphicsExtractor, lines: List<OverlayLine>, label: String, title: String? = null) {
        if (lines.isEmpty() && title == null) return
        val size = OverlayRenderer.measure(title, lines)
        GuiEditManager.add(this, label, title, lines, size.width, size.height)

        // While the editor is open it draws every overlay itself
        if (GuiEditManager.isEditorOpen()) return
        OverlayRenderer.draw(context, this, title, lines)
    }

    fun renderStrings(context: GuiGraphicsExtractor, lines: List<String>, label: String, title: String? = null) =
        renderLines(context, lines.map { it.toOverlayLine() }, label, title)

    fun set(other: Position) {
        x = other.x
        y = other.y
        scale = other.scale
    }

    companion object {
        const val MIN_SCALE = 0.3f
        const val MAX_SCALE = 5f
    }
}
