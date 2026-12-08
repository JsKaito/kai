package com.kai.utils.tracker

import com.kai.config.ConfigManager
import com.kai.data.ItemPriceApi
import com.kai.ui.ItemIcons
import com.kai.ui.Render2D.drawCenteredText
import com.kai.ui.Render2D.drawText
import com.kai.ui.Render2D.isInside
import com.kai.ui.Render2D.roundedOutline
import com.kai.ui.Render2D.roundedRect
import com.kai.ui.Render2D.shadow
import com.kai.ui.Render2D.textWidth
import com.kai.ui.Theme
import com.kai.utils.DelayedRun
import com.kai.utils.ItemUtils
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.removeColor
import com.kai.utils.compat.McCompat
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.Component
import kotlin.math.max
import kotlin.math.min

/**
 * Edits the items of a tracker by hand: every item the tracker can count (and any it already has) with its amount,
 * a "-" button on the left and a "+" button on the right. Once something was changed the tracker shows
 * "(modified)" next to its Total Profit. A tracker with several pages (a fishing spot, a slayer) gets arrows to
 * switch between them.
 */
class TrackerEditScreen(
    private val parent: Screen?,
    private val title: String,
    private val pages: List<Page>,
    startPage: Int,
) : Screen(Component.literal("Edit $title")) {
    /** One tracker's data: [data] is what the overlay shows, [known] the ids of every item it can count. */
    class Page(val title: String, val known: () -> Collection<String>, val data: () -> ItemTrackerData?)

    private class Hit(val x: Int, val y: Int, val w: Int, val h: Int, val action: () -> Unit)

    /** [amount] is what the tracker has, [edit] what was added (+) or taken away (-) by hand. */
    private class Row(val id: String, val name: String, val amount: Long, val edit: Long)

    private var pageIndex = startPage.coerceIn(0, max(0, pages.size - 1))
    private var scroll = 0

    /** The row whose amount is being typed, and what has been typed so far. */
    private var editingId: String? = null
    private var editingPage = 0
    private var buffer = ""
    private var maxScroll = 0

    private val hits = mutableListOf<Hit>()
    private var clipTop = 0
    private var clipBottom = Int.MAX_VALUE
    private var mouseX = 0
    private var mouseY = 0

    private val winW get() = min(width - 30, 380)
    private val winH get() = min(height - 30, 340)
    private val winX get() = (width - winW) / 2
    private val winY get() = (height - winH) / 2

    override fun extractBackground(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        context.fill(0, 0, width, height, Theme.withAlpha(0xFF05060A.toInt(), 150))
    }

    override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(context, mouseX, mouseY, partialTick)
        textInput.update(this, editingId != null)
        this.mouseX = mouseX
        this.mouseY = mouseY
        hits.clear()
        clipTop = 0
        clipBottom = Int.MAX_VALUE

        context.shadow(winX, winY, winW, winH, 6, 80)
        context.roundedRect(winX, winY, winW, winH, 6, Theme.WINDOW)
        context.roundedOutline(winX, winY, winW, winH, 6, Theme.BORDER_STRONG)

        context.drawText("§b§lEdit $title", winX + 14, winY + 12)
        button(context, winX + winW - 26, winY + 8, 18, 16, "x") { onClose() }

        var top = winY + 32
        val page = pages[pageIndex]
        if (pages.size > 1) {
            button(context, winX + 14, top, 18, 16, "<", enabled = pageIndex > 0) { switchPage(pageIndex - 1) }
            button(context, winX + winW - 32, top, 18, 16, ">", enabled = pageIndex < pages.size - 1) { switchPage(pageIndex + 1) }
            context.drawCenteredText("§f${page.title}", winX + winW / 2, top + 4)
            top += 22
        }

        val data = page.data()
        if (data == null) {
            context.drawCenteredText("§7Waiting for the profile to load...", width / 2, winY + winH / 2)
            return
        }
        context.drawText(
            if (data.edits.isNotEmpty()) "§eModified §7- in brackets, what you added or took away" else "§7Add or take away items with - and +, or click an amount to type it",
            winX + 14, top + 2,
        )
        top += 16

        val rows = rows(page, data)
        val areaX = winX + 10
        val areaW = winW - 20
        val areaH = winY + winH - 10 - top
        val rowH = 20
        maxScroll = max(0, rows.size * rowH - areaH)
        scroll = scroll.coerceIn(0, maxScroll)

        context.enableScissor(areaX, top, areaX + areaW, top + areaH)
        clipTop = top
        clipBottom = top + areaH
        var y = top - scroll
        for (row in rows) {
            if (y + rowH > top && y < top + areaH) drawRow(context, page, row, areaX, y, areaW, rowH)
            y += rowH
        }
        if (rows.isEmpty()) {
            context.drawCenteredText("§7No items yet", width / 2, top + 10)
        }
        context.disableScissor()
        clipTop = 0
        clipBottom = Int.MAX_VALUE
    }

    private fun switchPage(index: Int) {
        commitEditing()
        pageIndex = index
        scroll = 0
    }

    /** The order of each page's rows, worked out once so rows do not jump while editing. */
    private val orders = mutableMapOf<Int, MutableList<String>>()

    /**
     * Every item the tracker can count plus the ones it has, the most valuable first. The order is kept while the
     * editor is open; items gained meanwhile go at the end.
     */
    private fun rows(page: Page, data: ItemTrackerData): List<Row> {
        val ids = LinkedHashSet<String>()
        ids += page.known()
        ids += data.items.keys
        val order = orders.getOrPut(pageIndex) {
            ids.sortedWith(
                compareByDescending<String> { ItemPriceApi.getPrice(it) ?: 0.0 }.thenBy { nameOf(data, it).removeColor().lowercase() },
            ).toMutableList()
        }
        for (id in ids) if (id !in order) order += id
        return order.filter { it in ids }.map { id ->
            Row(id, nameOf(data, id), data.items[id]?.amount ?: 0, data.edits[id] ?: 0)
        }
    }

    private fun nameOf(data: ItemTrackerData, id: String): String =
        ItemUtils.bookName(id, data.items[id]?.name?.takeIf { it.isNotEmpty() } ?: ItemPriceApi.nameOfId(id).orEmpty())

    private fun drawRow(context: GuiGraphicsExtractor, page: Page, row: Row, x: Int, y: Int, w: Int, h: Int) {
        context.roundedRect(x, y + 1, w, h - 2, 3, Theme.SURFACE)
        ItemIcons.get(row.id)?.let { icon ->
            context.blit(RenderPipelines.GUI_TEXTURED, icon, x + 5, y + 2, 0f, 0f, ICON, ICON, ICON, ICON)
        }
        // What was added or taken away by hand, after the name
        val editNote = when {
            row.edit > 0 -> " §a(+${row.edit.addSeparators()})"
            row.edit < 0 -> " §c(${row.edit.addSeparators()})"
            else -> ""
        }
        context.drawText(row.name + editNote, x + 8 + ICON + 2, y + (h - 8) / 2, Theme.TEXT)

        // [-] amount [+] on the right
        val buttonW = 18
        val amountW = 56
        val plusX = x + w - 6 - buttonW
        val amountX = plusX - amountW
        val minusX = amountX - buttonW
        val by = y + 2
        button(context, minusX, by, buttonW, h - 4, "-", enabled = row.amount > 0) { change(page, row.id, row.name, -1) }
        // The amount shown is what the tracker has, hand edits included
        if (editingId == row.id && editingPage == pageIndex) {
            // Typing: a box with the digits and a cursor
            context.roundedRect(amountX, by, amountW, h - 4, 3, Theme.SURFACE_HOVER)
            context.roundedOutline(amountX, by, amountW, h - 4, 3, Theme.accent)
            val shown = buffer + if (System.currentTimeMillis() / 500 % 2 == 0L) "_" else ""
            context.drawText(shown, amountX + (amountW - textWidth(shown)) / 2, y + (h - 8) / 2, Theme.TEXT)
        } else {
            val text = when {
                row.edit > 0 -> "§a${row.amount.addSeparators()}"
                row.edit < 0 -> "§c${row.amount.addSeparators()}"
                row.amount > 0 -> "§f${row.amount.addSeparators()}"
                else -> "§70"
            }
            val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), amountX, by, amountW, h - 4) && y >= clipTop - h && y + h <= clipBottom + h
            if (hovered) context.roundedRect(amountX, by, amountW, h - 4, 3, Theme.SURFACE_HOVER)
            context.drawText(
                text,
                amountX + (amountW - textWidth(text)) / 2, y + (h - 8) / 2, Theme.TEXT,
            )
            // Click the amount to type it
            if (y >= clipTop - 2 && y + h - 2 <= clipBottom + 2) hits += Hit(amountX, by, amountW, h - 4) { startEditing(row) }
        }
        button(context, plusX, by, buttonW, h - 4, "+") { change(page, row.id, row.name, 1) }
    }

    private fun startEditing(row: Row) {
        commitEditing()
        editingId = row.id
        editingPage = pageIndex
        buffer = if (row.amount != 0L) row.amount.toString() else ""
    }

    /**
     * Applies the amount that was typed: the difference with what the tracker counted is kept as a hand edit. The
     * name of the item is looked up again, the row may have been scrolled away.
     */
    private fun commitEditing() {
        val id = editingId ?: return
        editingId = null
        val page = pages.getOrNull(editingPage) ?: return
        val data = page.data() ?: return
        val value = if (buffer.isEmpty()) 0 else buffer.toLongOrNull() ?: return
        val tracked = (data.items[id]?.amount ?: 0) - (data.edits[id] ?: 0)
        setEdit(page, id, nameOf(data, id), value - tracked)
    }

    private fun change(page: Page, id: String, name: String, delta: Long) {
        val current = page.data()?.edits?.get(id) ?: 0
        setEdit(page, id, name, current + delta)
    }

    /**
     * Sets what was added (or taken away, negative) by hand to [id]: the tracker's amount changes by the difference,
     * never below 0.
     */
    private fun setEdit(page: Page, id: String, name: String, edit: Long) {
        val data = page.data() ?: return
        val oldEdit = data.edits[id] ?: 0
        val current = data.items[id]?.amount ?: 0
        val tracked = current - oldEdit
        val updated = (tracked + edit).coerceIn(0, MAX_AMOUNT)
        val newEdit = updated - tracked
        if (newEdit == oldEdit) return
        if (updated == 0L) {
            data.items.remove(id)
        } else {
            val item = data.items.getOrPut(id) { ItemTrackerData.TrackedItem() }
            if (item.name.isEmpty()) item.name = name
            item.amount = updated
        }
        if (newEdit == 0L) data.edits.remove(id) else data.edits[id] = newEdit
        data.modified = data.edits.isNotEmpty()
        ConfigManager.saveStorage()
    }

    private fun button(
        context: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        label: String,
        enabled: Boolean = true,
        action: () -> Unit,
    ) {
        val visible = y >= clipTop && y + h <= clipBottom
        val hovered = enabled && visible && isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, w, h)
        val color = when {
            !enabled -> Theme.SURFACE
            hovered -> Theme.SURFACE_HOVER
            else -> Theme.CONTROL_OFF
        }
        context.roundedRect(x, y, w, h, 3, color)
        val textColor = if (enabled) 0xFFFFFFFF.toInt() else Theme.TEXT_SUBTLE
        context.drawText(label, x + (w - textWidth(label)) / 2, y + (h - 8) / 2, textColor)
        if (enabled && visible) hits += Hit(x, y, w, h, action)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        // Any click confirms what is being typed; the click then does its own thing
        if (editingId != null) {
            val onAmount = hits.lastOrNull { isInside(event.x(), event.y(), it.x, it.y, it.w, it.h) }
            if (onAmount == null) commitEditing()
        }
        val hit = hits.lastOrNull { isInside(event.x(), event.y(), it.x, it.y, it.w, it.h) }
        if (hit != null) {
            hit.action()
            return true
        }
        return super.mouseClicked(event, doubleClick)
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (editingId == null) return super.keyPressed(event)
        when (event.key()) {
            KEY_ENTER, KEY_KP_ENTER -> commitEditing()
            KEY_ESCAPE -> editingId = null
            KEY_BACKSPACE -> buffer = buffer.dropLast(1)
        }
        return true
    }

    override fun charTyped(event: CharacterEvent): Boolean {
        if (editingId == null) return super.charTyped(event)
        val text = event.codepointAsString()
        // The new amount, digits only
        if (buffer.length < 12 && text.all { it.isDigit() }) buffer += text
        return true
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        scroll = (scroll - (scrollY * 20).toInt()).coerceIn(0, maxScroll)
        return true
    }

    override fun isPauseScreen(): Boolean = false

    private val textInput = McCompat.TextInput()

    override fun removed() {
        super.removed()
        textInput.update(this, false)
    }

    override fun onClose() {
        commitEditing()
        ConfigManager.saveStorage()
        McCompat.setScreen(parent)
    }

    companion object {
        private const val ICON = 16
        private const val MAX_AMOUNT = 999_999_999_999L
        private const val KEY_ESCAPE = com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE
        private const val KEY_ENTER = com.mojang.blaze3d.platform.InputConstants.KEY_RETURN
        private const val KEY_BACKSPACE = com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE
        private const val KEY_KP_ENTER = com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER

        /** Opens the editor over the current screen (the config), which it returns to when closed. */
        fun open(title: String, pages: List<Page>, startPage: Int = 0) {
            if (pages.isEmpty()) return
            val parent = McCompat.currentScreen()
            DelayedRun.runNextTick { McCompat.setScreen(TrackerEditScreen(parent, title, pages, startPage)) }
        }

        fun open(title: String, page: Page) = open(title, listOf(page))
    }
}
