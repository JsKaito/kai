package com.kai.ui

import com.kai.ui.Render2D.drawText
import com.kai.ui.Render2D.font
import com.kai.ui.Render2D.isInside
import com.kai.ui.Render2D.roundedRect
import com.kai.ui.Render2D.shadow
import com.kai.ui.Render2D.textWidth
import com.kai.utils.compat.McCompat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Picks an icon by clicking it: SkyBlock items, heads, NPCs, mobs and Minecraft items ([IconCatalog]), with a search
 * field and one tab per kind. [onPick] gets the id of the clicked icon, or "" for none.
 */
class IconPickerScreen(
    private val parent: Screen?,
    private val current: String,
    private val onPick: (String) -> Unit,
) : Screen(Component.literal("Choose an Icon")) {
    private val searchBar = SearchBar(alwaysFocused = true).apply { input.onChange = { resetScroll() } }
    private val search: String get() = searchBar.text

    /** How many new items may be built this frame, so opening or scrolling never freezes the game. */
    private val buildBudget = IntArray(1)
    private var tab: IconCatalog.Category? = null
    private var scroll = 0f
    private val scrollAnimation = AnimatedFloat(0f, speed = 18f)

    private var filtered: List<IconCatalog.Entry> = emptyList()
    private var filterKey: Triple<String, IconCatalog.Category?, Int>? = null

    private fun resetScroll() {
        scroll = 0f
        scrollAnimation.snap(0f)
    }

    private class Hit(val x: Int, val y: Int, val w: Int, val h: Int, val onClick: () -> Unit)

    private var hits = mutableListOf<Hit>()

    // Grid of the current frame
    private var gridX = 0
    private var gridY = 0
    private var gridW = 0
    private var gridH = 0
    private var columns = 1
    private var maxScroll = 0f

    init {
        IconCatalog.loadHeads()
    }

    private fun entries(): List<IconCatalog.Entry> {
        val all = IconCatalog.entries()
        // Filters again only when the search, the tab or the catalog changed, not every frame
        val key = Triple(search.lowercase(), tab, IconCatalog.version)
        if (key != filterKey) {
            filterKey = key
            val words = search.lowercase().split(' ').filter { it.isNotEmpty() }
            filtered = all.filter { entry ->
                (tab == null || entry.category == tab) && words.all { it in entry.searchText }
            }
        }
        return filtered
    }

    override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(context, mouseX, mouseY, partialTick)
        hits = mutableListOf()
        buildBudget[0] = ITEMS_PER_FRAME
        val winW = (width - 40).coerceIn(280, 460)
        val winH = (height - 30).coerceIn(200, 340)
        val winX = (width - winW) / 2
        val winY = (height - winH) / 2
        context.shadow(winX, winY, winW, winH, 10, 90)
        context.roundedRect(winX, winY, winW, winH, 10, Theme.WINDOW)
        context.drawText("§lChoose an Icon", winX + 14, winY + 12, Theme.TEXT)

        // Search field, always focused
        val searchW = 170
        val searchX = winX + winW - searchW - 12
        val searchY = winY + 8
        searchBar.draw(context, searchX, searchY, searchW, mouseX, mouseY, "Search items, heads, NPCs…", this)

        // Tabs
        var tabX = winX + 12
        val tabY = winY + 32
        for (category in listOf<IconCatalog.Category?>(null) + IconCatalog.Category.entries) {
            val label = category?.label ?: "All"
            val w = textWidth(label) + 14
            val selected = tab == category
            val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), tabX, tabY, w, 16)
            val color = when {
                selected -> Theme.withAlpha(Theme.accent, 90)
                hovered -> Theme.SURFACE_HOVER
                else -> Theme.SURFACE
            }
            context.roundedRect(tabX, tabY, w, 16, 6, color)
            context.drawText(label, tabX + 7, tabY + 4, if (selected) 0xFFFFFFFF.toInt() else Theme.TEXT_MUTED)
            hits += Hit(tabX, tabY, w, 16) {
                tab = category
                resetScroll()
            }
            tabX += w + 4
        }

        // Grid
        gridX = winX + 12
        gridY = tabY + 22
        gridW = winW - 24
        gridH = winH - (gridY - winY) - 32
        columns = max(1, gridW / SLOT)
        val list = entries()
        val rows = (list.size + columns - 1) / columns
        maxScroll = max(0, rows * SLOT - gridH).toFloat()
        scroll = scroll.coerceIn(0f, maxScroll)
        val offset = scrollAnimation.update(scroll).roundToInt()
        context.roundedRect(gridX - 2, gridY - 2, gridW + 4, gridH + 4, 6, 0xFF14161C.toInt())

        var hoveredEntry: IconCatalog.Entry? = null
        context.enableScissor(gridX, gridY, gridX + gridW, gridY + gridH)
        val firstRow = offset / SLOT
        val lastRow = (offset + gridH) / SLOT
        for (row in firstRow..lastRow) {
            for (column in 0 until columns) {
                val entry = list.getOrNull(row * columns + column) ?: break
                val x = gridX + column * SLOT
                val y = gridY + row * SLOT - offset
                val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, SLOT, SLOT) &&
                    isInside(mouseX.toDouble(), mouseY.toDouble(), gridX, gridY, gridW, gridH)
                if (entry.id == current) context.fill(x, y, x + SLOT, y + SLOT, Theme.withAlpha(Theme.accent, 110))
                if (hovered) {
                    context.fill(x, y, x + SLOT, y + SLOT, 0x50FFFFFF)
                    hoveredEntry = entry
                }
                // Items not built yet show a placeholder; a few more are built every frame
                context.item(entry.stackOrNull(buildBudget) ?: placeholder(entry), x + 1, y + 1)
            }
        }
        context.disableScissor()
        if (maxScroll > 0) {
            val thumbH = max(16, (gridH * gridH / (rows * SLOT).toFloat()).roundToInt())
            val thumbY = gridY + ((gridH - thumbH) * (offset / maxScroll)).roundToInt()
            context.roundedRect(gridX + gridW + 1, thumbY, 2, thumbH, 1, Theme.withAlpha(Theme.accent, 170))
        }
        if (list.isEmpty()) {
            val text = if (IconCatalog.entries().isEmpty()) "Loading items…" else "Nothing matches \"$search\""
            context.drawText(text, gridX + 6, gridY + 6, Theme.TEXT_MUTED)
        }

        // Bottom bar: the current icon, how many there are, and the buttons
        val barY = winY + winH - 24
        val currentEntry = current.takeIf { it.isNotEmpty() }?.let(IconCatalog::get)
        if (currentEntry != null) {
            context.item(currentEntry.stack, gridX, barY)
            context.drawText(font.plainSubstrByWidth(currentEntry.name, 140), gridX + 20, barY + 4, Theme.TEXT)
        } else {
            context.drawText("§8No icon (paper)", gridX, barY + 4, Theme.TEXT_SUBTLE)
        }
        val count = "${list.size} icons" + if (IconCatalog.loadingHeads) " · loading NPCs…" else ""
        var buttonX = winX + winW - 12
        for ((label, action) in listOf("Cancel" to { close() }, "No Icon" to { pick("") })) {
            val w = textWidth(label) + 18
            buttonX -= w
            val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), buttonX, barY, w, 16)
            context.roundedRect(buttonX, barY, w, 16, 6, if (hovered) Theme.SURFACE_HOVER else Theme.SURFACE)
            context.drawText(label, buttonX + 9, barY + 4, Theme.TEXT)
            hits += Hit(buttonX, barY, w, 16, action)
            buttonX -= 4
        }
        context.drawText(count, buttonX - textWidth(count) - 6, barY + 4, Theme.TEXT_SUBTLE)

        hoveredEntry?.let { entry ->
            context.setTooltipForNextFrame(font, listOf(Component.literal(entry.name), Component.literal("§8${entry.id}")), java.util.Optional.empty(), mouseX, mouseY)
            hits += Hit(mouseX, mouseY, 1, 1) { pick(entry.id) }
        }
    }

    private val headPlaceholder by lazy { net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PLAYER_HEAD) }
    private val itemPlaceholder by lazy { net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PAPER) }

    private fun placeholder(entry: IconCatalog.Entry) = when (entry.category) {
        IconCatalog.Category.MENU, IconCatalog.Category.HEADS, IconCatalog.Category.NPCS, IconCatalog.Category.MOBS -> headPlaceholder
        else -> itemPlaceholder
    }

    private fun pick(id: String) {
        onPick(id)
        close()
    }

    private fun close() = McCompat.setScreen(parent)

    override fun removed() {
        super.removed()
        searchBar.close(this)
    }

    override fun onClose() = close()

    override fun isPauseScreen(): Boolean = false

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val mx = event.x()
        val my = event.y()
        // The hovered icon is the last area: a click anywhere on it picks it
        val hovered = hits.lastOrNull { it.w == 1 && it.h == 1 }
        if (hovered != null && isInside(mx, my, gridX, gridY, gridW, gridH)) {
            hovered.onClick()
            return true
        }
        if (searchBar.mouseClicked(mx, my)) return true
        hits.lastOrNull { it.w > 1 && isInside(mx, my, it.x, it.y, it.w, it.h) }?.let {
            it.onClick()
            return true
        }
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseDragged(event: MouseButtonEvent, dragX: Double, dragY: Double): Boolean {
        searchBar.mouseDragged(event.x())
        return super.mouseDragged(event, dragX, dragY)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        searchBar.mouseReleased()
        return super.mouseReleased(event)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        scroll = (scroll - (scrollY * SLOT * 2).toFloat()).coerceIn(0f, maxScroll)
        return true
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (event.key() == KEY_ESCAPE) {
            close()
            return true
        }
        return searchBar.keyPressed(event) || super.keyPressed(event)
    }

    override fun charTyped(event: CharacterEvent): Boolean {
        return searchBar.charTyped(event)
    }

    private companion object {
        const val SLOT = 18
        const val ITEMS_PER_FRAME = 24
        const val CONTROL_MODIFIER = com.mojang.blaze3d.platform.InputConstants.MOD_CONTROL
        const val KEY_V = com.mojang.blaze3d.platform.InputConstants.KEY_V
        const val KEY_ESCAPE = com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE
        const val KEY_BACKSPACE = com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE
    }
}
