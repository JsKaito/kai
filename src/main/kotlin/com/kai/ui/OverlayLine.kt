package com.kai.ui

import net.minecraft.world.item.ItemStack
import net.minecraft.resources.Identifier

/**
 * A value cell of an overlay line, aligned to the right in its column. [scale] draws it bigger, for the most
 * important numbers.
 */
data class OverlayCell(
    val text: String,
    val scale: Float = 1f,
    /** When set, the cell is a progress bar filled this much (0..1) with [barColor] (ARGB) instead of text. */
    val barFraction: Float? = null,
    val barColor: Int = 0,
) {
    companion object {
        const val BAR_WIDTH = 64

        fun bar(fraction: Double, color: Int) = OverlayCell("", barFraction = fraction.toFloat().coerceIn(0f, 1f), barColor = color)
    }
}

/**
 * One line of an overlay: text with § color codes (and optional `{#RRGGBB}` tokens, see [OverlayText]) and an
 * optional icon drawn before it.
 *
 * [cells] are values shown on the right, in columns: the last cell of every line is in the rightmost column, the
 * one before it in the column to its left, and so on, so values line up across lines even when lines have a
 * different number of cells.
 *
 * [reserveIconSpace] leaves the icon's space empty when there is no icon, so the text lines up with lines that
 * have one. A [spacer] line is a short empty gap between two areas of an overlay.
 */
data class OverlayLine(
    val text: String,
    val icon: Identifier? = null,
    val reserveIconSpace: Boolean = false,
    val cells: List<OverlayCell> = emptyList(),
    val spacer: Boolean = false,
    /** An item drawn as the icon instead of [icon], like a SkyBlock head. */
    val itemIcon: ItemStack? = null,
) {
    val hasIconSpace: Boolean get() = icon != null || itemIcon != null || reserveIconSpace

    companion object {
        fun spacer() = OverlayLine("", spacer = true)
    }
}

fun String.toOverlayLine() = OverlayLine(this)
