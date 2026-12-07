package com.kai.ui

import com.kai.config.core.Position
import com.kai.ui.Render2D.roundedRect
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Draws overlays like SkyHanni does: a title and lines, with an optional background panel
 * (Theme > Overlay Background). No borders or separators.
 *
 * Layout of a line: [icon] text on the left, then its value cells on the right, in columns that line up across
 * all lines (see [OverlayLine.cells]). Cells can be drawn bigger ([OverlayCell.scale]); their line grows to fit
 * and the rest of the line is centered vertically. Spacer lines are short gaps between areas.
 */
object OverlayRenderer {
    private const val LINE_HEIGHT = 12
    private const val SPACER_HEIGHT = 5
    private const val FONT_HEIGHT = 8
    private const val BAR_HEIGHT = 6
    private const val ICON_SIZE = 11
    private const val ICON_GAP = 2
    private const val LABEL_GAP = 12
    private const val CELL_GAP = 8
    private const val PADDING = 4

    data class Size(val width: Int, val height: Int)

    private class Layout(val columnWidths: IntArray, val leftWidth: Int, val width: Int, val height: Int)

    private fun leftWidth(line: OverlayLine): Int =
        OverlayText.width(line.text) + if (line.hasIconSpace) ICON_SIZE + ICON_GAP else 0

    private fun cellWidth(cell: OverlayCell): Int = if (cell.barFraction != null) OverlayCell.BAR_WIDTH else ceil(OverlayText.width(cell.text) * cell.scale).toInt()

    private fun lineHeight(line: OverlayLine): Int {
        if (line.spacer) return SPACER_HEIGHT
        val biggest = line.cells.maxOfOrNull { it.scale } ?: 1f
        return max(LINE_HEIGHT, ceil(FONT_HEIGHT * biggest).toInt() + 5)
    }

    private fun layout(title: String?, lines: List<OverlayLine>): Layout {
        val columns = lines.maxOfOrNull { it.cells.size } ?: 0
        val columnWidths = IntArray(columns)
        for (line in lines) {
            // The last cell goes in the last column, the one before it in the column to its left, ...
            line.cells.forEachIndexed { index, cell ->
                val column = columns - line.cells.size + index
                columnWidths[column] = max(columnWidths[column], cellWidth(cell))
            }
        }
        val cellsWidth = if (columns == 0) 0 else columnWidths.sum() + CELL_GAP * (columns - 1)
        val leftWidth = lines.filter { !it.spacer }.maxOfOrNull(::leftWidth) ?: 0
        val linesWidth = if (columns == 0) leftWidth else leftWidth + LABEL_GAP + cellsWidth
        val titleWidth = title?.let(OverlayText::width) ?: 0
        val width = max(linesWidth, titleWidth)
        val height = (if (title != null) LINE_HEIGHT else 0) + lines.sumOf(::lineHeight) - 2
        return Layout(columnWidths, leftWidth, width, height)
    }

    /** Unscaled size of an overlay with this content. */
    fun measure(title: String?, lines: List<OverlayLine>): Size {
        val layout = layout(title, lines)
        val padding = if (Theme.showOverlayBackground) PADDING * 2 else 0
        return Size(layout.width + padding, layout.height + padding)
    }

    fun draw(context: GuiGraphicsExtractor, position: Position, title: String?, lines: List<OverlayLine>) {
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(position.x.toFloat(), position.y.toFloat())
        pose.scale(position.scale, position.scale)

        val layout = layout(title, lines)
        var offset = 0
        if (Theme.showOverlayBackground) {
            val size = measure(title, lines)
            context.roundedRect(0, 0, size.width, size.height, Theme.cornerRadius, Theme.overlayBackground)
            offset = PADDING
        }
        val rightEdge = offset + layout.width
        // Right edge of every column, from the last column backwards
        val columnRights = IntArray(layout.columnWidths.size)
        var edge = rightEdge
        for (column in layout.columnWidths.indices.reversed()) {
            columnRights[column] = edge
            edge -= layout.columnWidths[column] + CELL_GAP
        }

        var y = offset
        if (title != null) {
            // Titles without their own color use the accent color
            OverlayText.draw(context, title, offset, y, Theme.accent, Theme.textShadow)
            y += LINE_HEIGHT
        }
        for (line in lines) {
            val height = lineHeight(line)
            if (!line.spacer) drawLine(context, line, offset, y, height, columnRights)
            y += height
        }
        pose.popMatrix()
    }

    /** A rounded progress bar: dark track, fill with a lighter top edge. */
    private fun drawBar(context: GuiGraphicsExtractor, x: Int, y: Int, fraction: Float, color: Int) {
        val width = OverlayCell.BAR_WIDTH
        context.roundedRect(x, y, width, BAR_HEIGHT, BAR_HEIGHT / 2, 0xFF1E1E26.toInt())
        val filled = (width * fraction).roundToInt()
        if (filled <= 0) return
        // The fill is at least as wide as its rounded ends
        val fillWidth = max(filled, BAR_HEIGHT)
        context.roundedRect(x, y, fillWidth, BAR_HEIGHT, BAR_HEIGHT / 2, color)
        context.fill(x + BAR_HEIGHT / 2, y + 1, x + fillWidth - BAR_HEIGHT / 2, y + 2, 0x40FFFFFF)
    }

    private fun drawLine(context: GuiGraphicsExtractor, line: OverlayLine, left: Int, top: Int, height: Int, columnRights: IntArray) {
        val textY = top + (height - FONT_HEIGHT) / 2 - 1
        var x = left
        line.icon?.let { icon ->
            val iconY = top + (height - ICON_SIZE) / 2 - 1
            context.blit(RenderPipelines.GUI_TEXTURED, icon, x, iconY, 0f, 0f, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE)
        }
        line.itemIcon?.let { stack ->
            val iconY = top + (height - ICON_SIZE) / 2 - 1
            val pose = context.pose()
            pose.pushMatrix()
            pose.translate(x.toFloat(), iconY.toFloat())
            pose.scale(ICON_SIZE / 16f, ICON_SIZE / 16f)
            context.fakeItem(stack, 0, 0)
            pose.popMatrix()
        }
        if (line.hasIconSpace) x += ICON_SIZE + ICON_GAP
        OverlayText.draw(context, line.text, x, textY, Theme.TEXT, Theme.textShadow)

        line.cells.forEachIndexed { index, cell ->
            val column = columnRights.size - line.cells.size + index
            val right = columnRights[column]
            if (cell.barFraction != null) {
                drawBar(context, right - OverlayCell.BAR_WIDTH, top + (height - BAR_HEIGHT) / 2 - 1, cell.barFraction, cell.barColor)
            } else if (cell.scale == 1f) {
                OverlayText.draw(context, cell.text, right - OverlayText.width(cell.text), textY, Theme.TEXT, Theme.textShadow)
            } else {
                val pose = context.pose()
                val cellY = top + ((height - FONT_HEIGHT * cell.scale) / 2f).roundToInt() - 1
                pose.pushMatrix()
                pose.translate((right - cellWidth(cell)).toFloat(), cellY.toFloat())
                pose.scale(cell.scale, cell.scale)
                OverlayText.draw(context, cell.text, 0, 0, Theme.TEXT, Theme.textShadow)
                pose.popMatrix()
            }
        }
    }
}
