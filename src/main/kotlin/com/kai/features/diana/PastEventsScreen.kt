package com.kai.features.diana

import com.kai.features.diana.DianaPastEvents.Summary
import com.kai.ui.Render2D.drawCenteredText
import com.kai.ui.Render2D.drawText
import com.kai.ui.Render2D.isInside
import com.kai.ui.Render2D.roundedOutline
import com.kai.ui.Render2D.roundedRect
import com.kai.ui.Render2D.shadow
import com.kai.ui.Render2D.textWidth
import com.kai.ui.Theme
import com.kai.utils.DelayedRun
import com.kai.utils.SimpleTimeMark
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.TimeUtils
import com.kai.utils.compat.McCompat
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Duration.Companion.seconds

/**
 * "Check Past Events": every Diana event (mayor term) played with the mod, with the one in progress on top.
 * The list shows a card per event (playtime, profit, chimeras...) plus the total of all of them; Details opens the
 * items and mobs of one event. Events are saved by [DianaPastEvents] when the next one starts.
 */
class PastEventsScreen(private val parent: Screen?) : Screen(Component.literal("Diana Events")) {
    private enum class Sort(val label: String) {
        YEAR("Year"), PROFIT("Profit"), PROFIT_PER_HOUR("Profit/h"), CHIMERAS("Chimeras")
    }

    private class Hit(val x: Int, val y: Int, val w: Int, val h: Int, val action: () -> Unit)

    private var sort = Sort.YEAR
    private var detailYear: Int? = null
    private var scroll = 0
    private var maxScroll = 0

    private val hits = mutableListOf<Hit>()
    private var clipTop = 0
    private var clipBottom = Int.MAX_VALUE
    private var mouseX = 0
    private var mouseY = 0

    private var deleteAsked: DianaPastEvents.PastEvent? = null
    private var deleteAskedAt = SimpleTimeMark.farPast()

    // Window
    private val winW get() = min(width - 30, 580)
    private val winH get() = min(height - 30, 380)
    private val winX get() = (width - winW) / 2
    private val winY get() = (height - winH) / 2

    override fun extractBackground(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        context.fill(0, 0, width, height, Theme.withAlpha(0xFF05060A.toInt(), 150))
    }

    override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(context, mouseX, mouseY, partialTick)
        this.mouseX = mouseX
        this.mouseY = mouseY
        hits.clear()
        clipTop = 0
        clipBottom = Int.MAX_VALUE

        context.shadow(winX, winY, winW, winH, 6, 80)
        context.roundedRect(winX, winY, winW, winH, 6, Theme.WINDOW)
        context.roundedOutline(winX, winY, winW, winH, 6, Theme.BORDER_STRONG)

        val events = DianaPastEvents.summaries()
        if (events == null) {
            context.drawCenteredText("§7Waiting for the profile to load...", width / 2, winY + winH / 2)
            drawCloseButton(context)
            return
        }
        val detail = detailYear?.let { year -> events.firstOrNull { it.year == year } }
        if (detail != null) drawDetail(context, events, detail) else drawList(context, events)
        drawCloseButton(context)
    }

    // ---------------------------------------------------------------- list

    private fun drawList(context: GuiGraphicsExtractor, events: List<Summary>) {
        val past = events.count { !it.current }
        context.drawText("§b§lDiana Events", winX + 14, winY + 12)
        context.drawText("§7$past past event${if (past == 1) "" else "s"}", winX + 14 + textWidth("§b§lDiana Events") + 8, winY + 12)

        // Sort
        var sx = winX + 14
        val sy = winY + 30
        context.drawText("§7Sort", sx, sy + 4)
        sx += textWidth("Sort") + 8
        for (option in Sort.entries) {
            val w = textWidth(option.label) + 14
            button(context, sx, sy, w, 16, option.label, selected = sort == option) {
                sort = option
                scroll = 0
            }
            sx += w + 4
        }

        val sorted = events.sortedWith(
            when (sort) {
                Sort.YEAR -> compareByDescending<Summary> { it.year }
                Sort.PROFIT -> compareByDescending<Summary> { it.profit }
                Sort.PROFIT_PER_HOUR -> compareByDescending<Summary> { it.profitPerHour }
                Sort.CHIMERAS -> compareByDescending<Summary> { it.chimeras }
            },
        )

        val areaX = winX + 12
        val areaY = winY + 54
        val areaW = winW - 24
        val areaH = winH - 54 - 10
        val gap = 6
        val all = aggregate(events)
        // Each card is as tall as its drops need
        fun cardH(event: Summary) = CARD_H + dropLines(event, areaW - 20).let { if (it.isEmpty()) 0 else it.size * 10 + 4 }
        maxScroll = max(0, (listOf(all) + sorted).sumOf { cardH(it) + gap } - gap - areaH)
        scroll = scroll.coerceIn(0, maxScroll)

        context.enableScissor(areaX, areaY, areaX + areaW, areaY + areaH)
        clipTop = areaY
        clipBottom = areaY + areaH
        var y = areaY - scroll
        drawCard(context, areaX, y, areaW, cardH(all), "All events", null, all, accent = Theme.accent)
        y += cardH(all) + gap
        for (event in sorted) {
            drawCard(
                context, areaX, y, areaW, cardH(event), "Year ${event.year}", if (event.current) "Current" else null, event,
                accent = if (event.current) Theme.SUCCESS else null,
            )
            y += cardH(event) + gap
        }
        context.disableScissor()
        clipTop = 0
        clipBottom = Int.MAX_VALUE
    }

    /** All the events together as one. */
    private fun aggregate(events: List<Summary>): Summary {
        val items = mutableMapOf<String, DianaPastEvents.SavedItem>()
        val mobs = mutableMapOf<String, Int>()
        for (event in events) {
            for ((id, item) in event.items) {
                items.getOrPut(id) { DianaPastEvents.SavedItem().also { it.name = item.name } }.amount += item.amount
            }
            for ((name, count) in event.mobs) mobs.merge(name, count, Int::plus)
        }
        return Summary(
            0, false, events.sumOf { it.playtimeSeconds }, events.sumOf { it.burrows }, events.sumOf { it.profit }, items, mobs,
        )
    }

    private fun drawCard(
        context: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        title: String,
        tag: String?,
        event: Summary,
        accent: Int?,
    ) {
        context.roundedRect(x, y, w, h, 5, Theme.SURFACE)
        context.roundedOutline(x, y, w, h, 5, Theme.BORDER)
        if (accent != null) context.roundedRect(x, y + 3, 3, h - 6, 1, accent)

        context.drawText("§l$title", x + 10, y + 7)
        var tx = x + 10 + textWidth("§l$title") + 6
        if (tag != null) {
            context.roundedRect(tx, y + 5, textWidth(tag) + 8, 12, 3, Theme.withAlpha(Theme.SUCCESS, 50))
            context.drawText(tag, tx + 4, y + 7, Theme.SUCCESS)
            tx += textWidth(tag) + 12
        }

        // Buttons on the right
        var bx = x + w - 8
        if (title != "All events") {
            val details = "Details"
            val dw = textWidth(details) + 18
            bx -= dw
            button(context, bx, y + 4, dw, 16, details) {
                detailYear = event.year
                scroll = 0
            }
            val saved = event.saved
            if (saved != null) {
                val asked = deleteAsked === saved && deleteAskedAt.passedSince() < 4.seconds
                val label = if (asked) "Sure?" else "Delete"
                val delW = textWidth("Delete") + 18
                bx -= delW + 4
                button(context, bx, y + 4, delW, 16, label, danger = asked) { askDelete(saved) }
            }
        }

        // Stat tiles
        val tiles = listOf(
            Tile("Playtime", TimeUtils.formatDaysHoursMinutes(event.playtimeSeconds), 0xFFFFFF55.toInt()),
            Tile("Total Profit", compact(event.profit.toDouble()), 0xFFFFAA00.toInt()),
            Tile("Profit/h", compact(event.profitPerHour) + "/h", 0xFFFFAA00.toInt()),
            Tile("Chimeras", event.chimeras.addSeparators(), 0xFFFF55FF.toInt()),
            Tile("Wools", event.wools.addSeparators(), 0xFFFF5555.toInt()),
            Tile("Burrows/h", "${event.burrowsPerHour.addSeparators()}/h", Theme.TEXT_MUTED),
            Tile("Mobs/h", "${event.mobsPerHour.addSeparators()}/h", Theme.TEXT_MUTED),
        )
        val tileGap = 4
        val tileW = (w - 20 - tileGap * (tiles.size - 1)) / tiles.size
        val tileY = y + 24
        for ((index, tile) in tiles.withIndex()) {
            val tx2 = x + 10 + index * (tileW + tileGap)
            context.roundedRect(tx2, tileY, tileW, 34, 3, Theme.SURFACE_HOVER)
            context.drawText(tile.label, tx2 + 5, tileY + 5, tile.color)
            context.drawText(tile.value, tx2 + 5, tileY + 19, Theme.TEXT)
        }
        // Every drop of the event, the rare ones first
        var dy = tileY + 40
        for (line in dropLines(event, w - 20)) {
            context.drawText(line, x + 10, dy, Theme.TEXT)
            dy += 10
        }
    }

    /** The drops of [event] as "Name x3" written one after another, in lines that fit [width]. */
    private fun dropLines(event: Summary, width: Int): List<String> {
        val lines = mutableListOf<String>()
        var line = ""
        for ((name, amount) in detailItems(event)) {
            val part = "§f$name §7x${amount.addSeparators()}"
            val next = if (line.isEmpty()) part else "$line§8  ·  $part"
            if (line.isNotEmpty() && textWidth(next) > width) {
                lines += line
                line = part
            } else {
                line = next
            }
        }
        if (line.isNotEmpty()) lines += line
        return lines
    }

    private class Tile(val label: String, val value: String, val color: Int)

    private fun askDelete(event: DianaPastEvents.PastEvent) {
        if (deleteAsked === event && deleteAskedAt.passedSince() < 4.seconds) {
            deleteAsked = null
            DianaPastEvents.delete(event)
        } else {
            deleteAsked = event
            deleteAskedAt = SimpleTimeMark.now()
        }
    }

    // ---------------------------------------------------------------- detail

    private fun drawDetail(context: GuiGraphicsExtractor, events: List<Summary>, event: Summary) {
        val ordered = events.sortedByDescending { it.year }
        val index = ordered.indexOf(event)

        var x = winX + 14
        val top = winY + 10
        val back = "Back"
        val backW = textWidth(back) + 18
        button(context, x, top, backW, 16, "‹ $back") { detailYear = null; scroll = 0 }
        x += backW + 10
        val title = "§b§lYear ${event.year}" + if (event.current) " §a(current)" else ""
        context.drawText(title, x, top + 4)
        x += textWidth(title) + 12
        // Newer is the one on the left in the list, so "<" goes to the older event like in the list below
        button(context, x, top, 18, 16, "<", enabled = index < ordered.size - 1) {
            detailYear = ordered[index + 1].year
            scroll = 0
        }
        button(context, x + 22, top, 18, 16, ">", enabled = index > 0) {
            detailYear = ordered[index - 1].year
            scroll = 0
        }

        val areaY = winY + 36
        val areaH = winH - 36 - 10
        val gap = 8
        val panelW = (winW - 24 - gap) / 2
        val leftX = winX + 12
        val rightX = leftX + panelW + gap

        // Items
        val rows = detailItems(event)
        val rowH = 11
        val itemsHeight = 24 + rows.size * rowH + 8 + 4 * rowH + 8
        maxScroll = max(0, itemsHeight - areaH)
        scroll = scroll.coerceIn(0, maxScroll)

        panel(context, leftX, areaY, panelW, areaH, "Items")
        context.enableScissor(leftX, areaY + 22, leftX + panelW, areaY + areaH - 2)
        clipTop = areaY + 22
        clipBottom = areaY + areaH
        var y = areaY + 26 - scroll
        for ((name, amount) in rows) {
            context.drawText(name, leftX + 10, y, Theme.TEXT)
            val value = amount.addSeparators()
            context.drawText(value, leftX + panelW - 10 - textWidth(value), y, Theme.TEXT)
            y += rowH
        }
        y += 8
        val summary = listOf(
            "§eBurrows" to event.burrows.addSeparators(),
            "§ePlaytime" to TimeUtils.formatDaysHoursMinutes(event.playtimeSeconds),
            "§6Total Profit" to compact(event.profit.toDouble()),
            "§6Profit/h" to compact(event.profitPerHour) + "/h",
        )
        for ((label, value) in summary) {
            context.drawText(label, leftX + 10, y, Theme.TEXT)
            context.drawText(value, leftX + panelW - 10 - textWidth(value), y, Theme.TEXT)
            y += rowH
        }
        context.disableScissor()
        clipTop = 0
        clipBottom = Int.MAX_VALUE

        // Mobs
        panel(context, rightX, areaY, panelW, areaH, "Mobs")
        val total = event.totalMobs
        var my = areaY + 26
        for ((key, label) in MOBS) {
            val count = event.mobs[key] ?: 0
            context.drawText(label, rightX + 10, my, Theme.TEXT)
            val percent = if (total > 0) "%.2f%%".format(Locale.ROOT, count * 100.0 / total) else "0.00%"
            val value = count.addSeparators()
            context.drawText(value, rightX + panelW - 70 - textWidth(value), my, Theme.TEXT)
            context.drawText("§b$percent", rightX + panelW - 10 - textWidth(percent), my, Theme.TEXT)
            my += rowH
        }
        my += 4
        context.drawText("§eTotal Mobs", rightX + 10, my, Theme.TEXT)
        val totalText = total.addSeparators()
        context.drawText(totalText, rightX + panelW - 70 - textWidth(totalText), my, Theme.TEXT)
        my += rowH
        context.drawText("§7Mobs/h", rightX + 10, my, Theme.TEXT)
        val perHour = "${event.mobsPerHour.addSeparators()}/h"
        context.drawText(perHour, rightX + panelW - 10 - textWidth(perHour), my, Theme.TEXT)
    }

    private val MOBS = listOf(
        "KING" to "§6King Minos",
        "INQUISITOR" to "§dMinos Inquisitors",
        "MANTICORE" to "§2Manticores",
        "SPHINX" to "§9Sphinxes",
    )

    /** The items of an event with the rare drops first, then the rest by amount. */
    private fun detailItems(event: Summary): List<Pair<String, Long>> {
        val rare = listOf(
            "ULTIMATE_CHIMERA;1", "SHIMMERING_WOOL", "MANTI_CORE", "MINOS_RELIC", "LOOTING_NEW;7", "DAEDALUS_STICK",
        )
        val first = rare.mapNotNull { id -> event.items[id]?.let { it.name to it.amount } }
        val rest = event.items.filterKeys { it !in rare }.values
            .sortedByDescending { it.amount }
            .map { it.name to it.amount }
        return (first + rest).filter { it.second > 0 }
    }

    private fun panel(context: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, title: String) {
        context.roundedRect(x, y, w, h, 5, Theme.SURFACE)
        context.roundedOutline(x, y, w, h, 5, Theme.BORDER)
        context.drawText("§l$title", x + 10, y + 7)
        context.fill(x + 8, y + 19, x + w - 8, y + 20, Theme.BORDER_STRONG)
    }

    // ---------------------------------------------------------------- widgets

    private fun drawCloseButton(context: GuiGraphicsExtractor) {
        button(context, winX + winW - 26, winY + 8, 18, 16, "x") { onClose() }
    }

    private fun button(
        context: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        label: String,
        selected: Boolean = false,
        danger: Boolean = false,
        enabled: Boolean = true,
        action: () -> Unit,
    ) {
        val visible = y >= clipTop && y + h <= clipBottom
        val hovered = enabled && visible && isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, w, h)
        val color = when {
            !enabled -> Theme.SURFACE
            danger -> Theme.DANGER
            selected -> Theme.accent
            hovered -> Theme.SURFACE_HOVER
            else -> Theme.CONTROL_OFF
        }
        context.roundedRect(x, y, w, h, 3, color)
        val textColor = if (enabled) 0xFFFFFFFF.toInt() else Theme.TEXT_SUBTLE
        context.drawText(label, x + (w - textWidth(label)) / 2, y + (h - 8) / 2, textColor)
        if (enabled && visible) hits += Hit(x, y, w, h, action)
    }

    // ---------------------------------------------------------------- input

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val hit = hits.lastOrNull { isInside(event.x(), event.y(), it.x, it.y, it.w, it.h) }
        if (hit != null) {
            hit.action()
            return true
        }
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        scroll = (scroll - (scrollY * 20).toInt()).coerceIn(0, maxScroll)
        return true
    }

    override fun isPauseScreen(): Boolean = false

    /** Escape goes back to the config. */
    override fun onClose() {
        McCompat.setScreen(parent)
    }

    companion object {
        private const val CARD_H = 66
        /** Opens the screen over the current one (the config), which it returns to when closed. */
        fun open() {
            val parent = McCompat.currentScreen()
            DelayedRun.runNextTick { McCompat.setScreen(PastEventsScreen(parent)) }
        }

        /** 12_100_000 -> "12.1m", 112_700 -> "112.7k"; the sign is kept. */
        fun compact(value: Double): String {
            val abs = kotlin.math.abs(value)
            val (divisor, unit) = when {
                abs >= 1e9 -> 1e9 to "b"
                abs >= 1e6 -> 1e6 to "m"
                abs >= 1e3 -> 1e3 to "k"
                else -> 1.0 to ""
            }
            val text = "%.1f".format(Locale.ROOT, value / divisor).removeSuffix(".0")
            return text + unit
        }
    }
}
