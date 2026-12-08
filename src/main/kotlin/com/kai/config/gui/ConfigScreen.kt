package com.kai.config.gui

import com.kai.utils.StringUtils.removeColor
import com.kai.utils.compat.McCompat
import com.kai.Kai
import com.kai.config.ConfigManager
import com.kai.ui.AnimatedFloat
import com.kai.ui.Render2D.drawText
import com.kai.ui.Render2D.font
import com.kai.ui.Render2D.gradientText
import com.kai.ui.Render2D.isInside
import com.kai.ui.Render2D.roundedRect
import com.kai.ui.Render2D.shadow
import com.kai.ui.Render2D.textWidth
import com.kai.ui.Theme
import com.kai.ui.easeOutCubic
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The modern config screen of the mod. It shows the options of [com.kai.config.KaiConfig],
 * read from their MoulConfig annotations by [ConfigModel].
 *
 * It is an immediate-mode UI: every frame lays out and draws everything, and remembers clickable areas
 * ([Hit]) for the next mouse click.
 */
class ConfigScreen(
    initialSearch: String? = null,
    private val parent: Screen? = null,
) : Screen(Component.literal("Kai Config")) {
    private val categories = ConfigModel.build(Kai.config)
    private var selectedCategory = savedCategory.coerceIn(0, (categories.size - 1).coerceAtLeast(0))

    /** The search bar, the same as in the other screens ([com.kai.ui.SearchBar]). */
    private val searchBar = com.kai.ui.SearchBar(initialSearch ?: savedSearch).apply {
        input.onChange = {
            scrollTarget = 0f
            scroll.snap(0f)
        }
    }
    private val searchField get() = searchBar.input
    private val search: String get() = searchField.text
    private var searchFocused: Boolean
        get() = searchBar.focused
        set(value) {
            searchBar.focused = value
        }

    private var focusedText: OptionNode.TextInput? = null

    /** The text and cursor of [focusedText] while it is edited. */
    private var textField: com.kai.ui.TextFieldState? = null

    private fun focusText(option: OptionNode.TextInput) {
        focusedText = option
        textField = com.kai.ui.TextFieldState(option.value).apply { onChange = { option.value = it } }
    }

    /** The key option waiting for a key press. */
    private var listeningKey: OptionNode.Keybind? = null

    private var draggingSlider: OptionNode.Slider? = null
    private var sliderTrackX = 0
    private var sliderTrackWidth = 1

    private var openDropdown: OptionNode.Dropdown? = null
    private var dropdownX = 0
    private var dropdownY = 0
    private var dropdownWidth = 0

    /** First row shown in the open dropdown: long lists show [DROPDOWN_ROWS] at a time and scroll. */
    private var dropdownScroll = 0
    private var dropdownBox = intArrayOf(0, 0, 0, 0)

    /** The category being drawn while searching was named by the search: all of it is shown, nothing filtered. */
    private var wholeCategory = false

    /** While searching: the names of the category and accordions around the option being drawn. */
    private var searchPath = ""

    /**
     * Whether [option] is found by the search. Every word of the search must be in its name or description, or in the
     * category and accordions it is in: "bazaar orders" finds Orders Menu in Bazaar.
     */
    private fun found(option: OptionNode, path: String = searchPath): Boolean {
        if (option.matches(search.trim())) return true
        val words = search.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val text = "$path ${option.name} ${option.description.removeColor()}".lowercase()
        if (words.all { it in text }) return true
        return option is OptionNode.Group && option.children.any { found(it, "$path ${option.name}") }
    }

    /** Whether the search finds anything in [category]: its name, or any of its settings. */
    private fun hasResults(category: CategoryNode): Boolean =
        category.name.contains(search.trim(), true) || category.options.any { found(it, category.name) }

    // Sortable list: the row being dragged, where it will be dropped, and the ≡ menu of hidden lines
    private var dragList: OptionNode.SortableList? = null
    private var dragEntry: Any? = null
    private var dragMouseY = 0.0
    private var dragGrabOffset = 0.0
    private var dragInsertIndex = 0
    private var dragOverTrash = false
    private var dragTrash: IntArray? = null
    private var openListMenu: OptionNode.SortableList? = null
    private var listMenuX = 0
    private var listMenuY = 0

    private val popupOpen: Boolean get() = openDropdown != null || openListMenu != null

    /**
     * Keys of the sections opened while searching. A search shows what matches closed, and these stay open
     * until the search text changes.
     */
    private val searchOpened = mutableSetOf<String>()
    private val searchOpenedEntries: MutableSet<Any> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())
    private var searchOfCollapsed = ""

    private fun syncSearchCollapsed() {
        if (search == searchOfCollapsed) return
        searchOfCollapsed = search
        searchOpened.clear()
        searchOpenedEntries.clear()
    }

    /**
     * Whether a collapsible section ([OptionNode.key]) is open. Accordions and lists start closed; sections with
     * [openByDefault] start open. While searching, sections start closed unless [openWhenSearching] (an accordion
     * holding a setting the search found), and a click opens or closes them.
     */
    private fun isOpen(key: String, openByDefault: Boolean = false, openWhenSearching: Boolean = false): Boolean = when {
        search.isNotEmpty() -> (key in searchOpened) != openWhenSearching
        openByDefault -> key !in savedCollapsed
        else -> key in savedExpanded
    }

    private fun toggleOpen(key: String, openByDefault: Boolean = false) {
        when {
            search.isNotEmpty() -> if (!searchOpened.remove(key)) searchOpened += key
            openByDefault -> if (!savedCollapsed.remove(key)) savedCollapsed += key
            else -> if (!savedExpanded.remove(key)) savedExpanded += key
        }
    }

    private fun isEntryOpen(entry: Any): Boolean =
        if (search.isNotEmpty()) entry in searchOpenedEntries else entry in savedExpandedEntries

    private fun toggleEntry(entry: Any) {
        val set = if (search.isNotEmpty()) searchOpenedEntries else savedExpandedEntries
        if (!set.remove(entry)) set += entry
    }

    private var scrollTarget = if (initialSearch == null) savedScroll else 0f
    private val scroll = AnimatedFloat(scrollTarget, speed = 18f)
    private var contentHeight = 0

    private val openAnimation = AnimatedFloat(0f, speed = 12f)
    private val hoverAnimations = mutableMapOf<Any, AnimatedFloat>()

    /** A clickable area. [clip] marks areas inside the scrolling content, only clickable inside the viewport. */
    private class Hit(
        val x: Int,
        val y: Int,
        val w: Int,
        val h: Int,
        val clip: Boolean,
        val label: String = "",
        val onClick: (Double, Double) -> Unit,
    )

    private var hits = mutableListOf<Hit>()
    private var popupHits = mutableListOf<Hit>()

    // Layout of the current frame
    private var winX = 0
    private var winY = 0
    private var winW = 0
    private var winH = 0
    private var contentX = 0
    private var contentY = 0
    private var contentW = 0
    private var contentH = 0

    private fun hover(key: Any, hovered: Boolean): Float =
        hoverAnimations.getOrPut(key) { AnimatedFloat() }.update(if (hovered) 1f else 0f)

    // ---------------------------------------------------------------- Rendering

    override fun extractBackground(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractBackground(context, mouseX, mouseY, partialTick)
        val progress = easeOutCubic(openAnimation.update(1f))
        context.fill(0, 0, width, height, Theme.withAlpha(0xFF05060A.toInt(), (110 * progress).roundToInt()))
    }

    override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(context, mouseX, mouseY, partialTick)
        textInput.update(this, searchFocused || focusedText != null)
        syncSearchCollapsed()
        hits = mutableListOf()
        popupHits = mutableListOf()

        val progress = easeOutCubic(openAnimation.value)
        winW = (width - 40).coerceIn(300, 600)
        winH = (height - 30).coerceIn(200, 380)
        winX = (width - winW) / 2
        winY = (height - winH) / 2 + ((1 - progress) * 12).roundToInt()

        context.shadow(winX, winY, winW, winH, 10, 90)
        context.roundedRect(winX, winY, winW, winH, 10, Theme.WINDOW)

        drawHeader(context, mouseX, mouseY)
        drawSidebar(context, mouseX, mouseY)
        drawContent(context, mouseX, mouseY)
        openDropdown?.let { drawDropdownPopup(context, it, mouseX, mouseY) }
        openListMenu?.let { drawListMenuPopup(context, it, mouseX, mouseY) }
    }

    private fun drawHeader(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val titleX = winX + 16
        val titleY = winY + 14
        context.gradientText(Kai.MOD_NAME, titleX, titleY, Theme.accent, Theme.accentSecondary)

        // Search field
        val searchW = 160
        val searchH = com.kai.ui.SearchBar.HEIGHT
        val searchX = winX + winW - searchW - 14
        val searchY = winY + 10
        // The text input is turned on by this screen (text options too), so no owner here
        searchBar.draw(context, searchX, searchY, searchW, mouseX, mouseY, "Search settings…", null)
        hits += Hit(searchX, searchY, searchW, searchH, clip = false) { mx, _ ->
            commitText()
            searchFocused = true
            searchField.clickAt((mx - searchX - 20).toInt())
        }
    }

    private fun drawSidebar(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val x = winX + 8
        val y = winY + HEADER_HEIGHT + 8
        val w = SIDEBAR_WIDTH - 8
        val h = winH - HEADER_HEIGHT - 16
        context.roundedRect(x, y, w, h, 8, Theme.SIDEBAR)

        context.drawText("§lCATEGORIES", x + 10, y + 8, Theme.TEXT_SUBTLE)
        // The list scrolls inside the sidebar when there are more categories than fit
        listX = x
        listY = y + 22
        listW = w
        listH = h - 26
        val rowHeight = 20
        val step = 22
        // While searching, only the categories with something found are listed
        val listed = if (search.isEmpty()) categories.withIndex().toList() else categories.withIndex().filter { hasResults(it.value) }
        val total = max(0, listed.size * step - 2)
        sidebarMaxScroll = max(0, total - listH).toFloat()
        sidebarScrollTarget = sidebarScrollTarget.coerceIn(0f, sidebarMaxScroll)
        val offset = sidebarScroll.update(sidebarScrollTarget).roundToInt()
        val mouseInList = isInside(mouseX.toDouble(), mouseY.toDouble(), listX, listY, listW, listH)

        context.enableScissor(listX, listY, listX + listW, listY + listH)
        var rowY = listY - offset
        for ((index, category) in listed) {
            val visible = rowY + rowHeight > listY && rowY < listY + listH
            if (visible) {
                val selected = search.isEmpty() && index == selectedCategory
                val hovered = mouseInList && isInside(mouseX.toDouble(), mouseY.toDouble(), x + 4, rowY, w - 8, rowHeight)
                val anim = hover(category, selected || hovered)

                if (selected) {
                    context.roundedRect(x + 4, rowY, w - 8, rowHeight, 6, Theme.withAlpha(Theme.accent, 55))
                } else if (anim > 0.01f) {
                    context.roundedRect(x + 4, rowY, w - 8, rowHeight, 6, Theme.withAlpha(0xFFFFFFFF.toInt(), (14 * anim).roundToInt()))
                }
                val color = if (selected) 0xFFFFFFFF.toInt() else Theme.lerpColor(Theme.TEXT_MUTED, Theme.TEXT, anim)
                context.drawText(category.name, x + 14, rowY + 6, color)

                // Only the part of the row inside the list can be clicked
                val top = max(rowY, listY)
                val bottom = minOf(rowY + rowHeight, listY + listH)
                if (bottom > top) {
                    hits += Hit(x + 4, top, w - 8, bottom - top, clip = false, label = "category:${category.name}") { _, _ ->
                        selectedCategory = index
                        searchField.set("")
                        searchFocused = false
                        scrollTarget = 0f
                        scroll.snap(0f)
                    }
                }
            }
            rowY += step
        }
        context.disableScissor()

        if (sidebarMaxScroll > 0) {
            val thumbHeight = max(16, listH * listH / max(1, total))
            val thumbY = listY + ((listH - thumbHeight) * offset / sidebarMaxScroll).roundToInt()
            context.roundedRect(x + w - 4, thumbY, 2, thumbHeight, 1, Theme.withAlpha(Theme.accent, 140))
        }
    }

    // The scrolling category list of the sidebar
    private var listX = 0
    private var listY = 0
    private var listW = 0
    private var listH = 0
    private var sidebarMaxScroll = 0f
    private var sidebarScrollTarget = savedSidebarScroll
    private val sidebarScroll = AnimatedFloat(sidebarScrollTarget, speed = 18f)

    private fun drawContent(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        contentX = winX + SIDEBAR_WIDTH + 10
        contentY = winY + HEADER_HEIGHT + 8
        contentW = winW - SIDEBAR_WIDTH - 24
        contentH = winH - HEADER_HEIGHT - 16

        // The height is only known after the first frame: until then the scroll the screen was left at is kept
        if (contentHeight > 0) {
            val maxScroll = max(0, contentHeight - contentH).toFloat()
            scrollTarget = scrollTarget.coerceIn(0f, maxScroll)
        }
        val offset = scroll.update(scrollTarget).roundToInt()

        context.enableScissor(contentX, contentY, contentX + contentW, contentY + contentH)
        var y = contentY - offset
        val mouseInContent = isInside(mouseX.toDouble(), mouseY.toDouble(), contentX, contentY, contentW, contentH)
        val mx = if (mouseInContent) mouseX else -1
        val my = if (mouseInContent) mouseY else -1

        if (search.isEmpty()) {
            val category = categories.getOrNull(selectedCategory)
            if (category != null) {
                context.drawText("§l${category.name}", contentX + 2, y + 2, Theme.TEXT)
                y += 20
                for (option in category.options) y += drawOption(context, option, contentX, y, contentW - 8, mx, my) + CARD_GAP
            }
        } else {
            var anyResult = false
            for (category in categories) {
                // A search that names a category (e.g. "fishi") shows all of it
                wholeCategory = category.name.contains(search.trim(), true)
                searchPath = category.name
                val matching = if (wholeCategory) category.options else category.options.filter { found(it) }
                if (matching.isEmpty()) continue
                anyResult = true
                context.drawText("§l${category.name.uppercase()}", contentX + 2, y + 2, Theme.accent)
                y += 14
                for (option in matching) y += drawOption(context, option, contentX, y, contentW - 8, mx, my) + CARD_GAP
                y += 6
            }
            wholeCategory = false
            searchPath = ""
            if (!anyResult) context.drawText("No settings match \"$search\"", contentX + 2, y + 4, Theme.TEXT_MUTED)
        }
        context.disableScissor()

        contentHeight = y + offset - contentY
        drawScrollbar(context, offset)
    }

    private fun drawScrollbar(context: GuiGraphicsExtractor, offset: Int) {
        if (contentHeight <= contentH) return
        val trackX = contentX + contentW - 3
        val thumbHeight = max(20, contentH * contentH / contentHeight)
        val thumbY = contentY + ((contentH - thumbHeight) * offset / (contentHeight - contentH).toFloat()).roundToInt()
        context.roundedRect(trackX, thumbY, 3, thumbHeight, 1, Theme.withAlpha(Theme.accent, 170))
    }

    /** Draws one option card and returns its height. */
    private fun drawOption(context: GuiGraphicsExtractor, option: OptionNode, x: Int, y: Int, w: Int, mouseX: Int, mouseY: Int): Int {
        if (option is OptionNode.Group) return drawGroup(context, option, x, y, w, mouseX, mouseY)
        if (option is OptionNode.SortableList) return drawSortableList(context, option, x, y, w, mouseX, mouseY)
        if (option is OptionNode.ObjectList) return drawObjectList(context, option, x, y, w, mouseX, mouseY)

        val controlWidth = controlWidth(option)
        val textWidth = w - 24 - controlWidth - 12
        val descLines = wrap(option.description, textWidth)
        val textHeight = 10 + if (descLines.isEmpty()) 0 else 3 + descLines.size * 10 - 1
        val height = max(textHeight, 16) + 16

        val visible = y + height > contentY && y < contentY + contentH
        val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, w, height)
        val anim = hover(option, hovered)
        context.roundedRect(x, y, w, height, 7, Theme.lerpColor(Theme.SURFACE, Theme.SURFACE_HOVER, anim))

        context.drawText(option.name, x + 12, y + 8, Theme.TEXT)
        descLines.forEachIndexed { index, line ->
            context.text(font, line, x + 12, y + 21 + index * 10, Theme.TEXT_MUTED, false)
        }

        val centerY = y + height / 2
        val controlX = x + w - 12 - controlWidth
        val hitsBefore = hits.size
        drawControl(context, option, controlX, centerY, x, y, w, height, visible, mouseX, mouseY)
        if (option.locked) {
            // Locked by another option: dimmed, and nothing on it can be clicked
            while (hits.size > hitsBefore) hits.removeAt(hits.size - 1)
            context.roundedRect(x, y, w, height, 7, 0x99101218.toInt())
        }
        return height
    }

    private fun drawGroup(context: GuiGraphicsExtractor, group: OptionNode.Group, x: Int, y: Int, w: Int, mouseX: Int, mouseY: Int): Int {
        // While searching, an accordion with a matching setting inside starts open, so the setting is seen right away
        val outerPath = searchPath
        val innerPath = "$outerPath ${group.name}"
        // Settings inside found by the search; none means the accordion itself was found, and it opens with all of them
        val foundChildren = if (search.isEmpty() || wholeCategory) group.children else group.children.filter { found(it, innerPath) }
        val expanded = isOpen(group.key, openWhenSearching = search.isNotEmpty() && !wholeCategory && foundChildren.isNotEmpty())
        val headerHeight = 30
        val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, w, headerHeight)
        val anim = hover(group, hovered || expanded)

        context.roundedRect(x, y, w, headerHeight, 7, Theme.lerpColor(Theme.SURFACE, Theme.SURFACE_HOVER, anim))
        context.drawText(if (expanded) "▾" else "▸", x + 12, y + 11, Theme.accent)
        context.drawText("§l${group.name}", x + 24, y + 11, Theme.TEXT)
        val count = "${group.children.size} options"
        context.drawText(count, x + w - 12 - textWidth(count), y + 11, Theme.TEXT_SUBTLE)

        if (y + headerHeight > contentY && y < contentY + contentH) {
            hits += Hit(x, y, w, headerHeight, clip = true, label = "group:${group.name}") { _, _ ->
                toggleOpen(group.key)
            }
        }

        if (!expanded) return headerHeight

        var childY = y + headerHeight + CARD_GAP
        val children = foundChildren.ifEmpty { group.children }
        searchPath = innerPath
        for (child in children) {
            childY += drawOption(context, child, x + 12, childY, w - 12, mouseX, mouseY) + CARD_GAP
        }
        searchPath = outerPath
        return childY - y - CARD_GAP
    }

    /**
     * A list the user fills: a card with "+ Add", then one collapsible card per entry with its title and an ✕ that
     * deletes it. An open entry shows its options below its header, like an accordion.
     */
    private fun drawObjectList(
        context: GuiGraphicsExtractor,
        option: OptionNode.ObjectList,
        x: Int,
        y: Int,
        w: Int,
        mouseX: Int,
        mouseY: Int,
    ): Int {
        // Header card: ▸/▾, name, description and the add button. A click on the card opens or closes the list.
        val expanded = isOpen(option.key)
        val addText = if (option.canAdd) "+ ${option.addText}" else ""
        val addW = if (option.canAdd) textWidth(addText) + 24 else 0
        val countText = "${option.entries.size}"
        val countW = textWidth(countText) + 10
        val descLines = wrap(option.description, w - 36 - addW - countW - 12)
        val headerHeight = max(10 + if (descLines.isEmpty()) 0 else 3 + descLines.size * 10 - 1, 16) + 16
        val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, w, headerHeight)
        context.roundedRect(x, y, w, headerHeight, 7, Theme.lerpColor(Theme.SURFACE, Theme.SURFACE_HOVER, hover(option, hovered || expanded)))
        context.drawText(if (expanded) "▾" else "▸", x + 12, y + 8, Theme.accent)
        context.drawText("§l${option.name}", x + 24, y + 8, Theme.TEXT)
        descLines.forEachIndexed { index, line ->
            context.text(font, line, x + 24, y + 21 + index * 10, Theme.TEXT_MUTED, false)
        }
        val addX = x + w - 12 - addW
        context.drawText(countText, addX - countW, y + headerHeight / 2 - 4, Theme.TEXT_SUBTLE)
        if (y + headerHeight > contentY && y < contentY + contentH) {
            hits += Hit(x, y, w, headerHeight, clip = true, label = "objectlist:toggle:${option.name}") { _, _ -> toggleOpen(option.key) }
        }
        val addY = y + headerHeight / 2 - 9
        val addHovered = isInside(mouseX.toDouble(), mouseY.toDouble(), addX, addY, addW, 18)
        if (option.canAdd) context.roundedRect(addX, addY, addW, 18, 6, Theme.lighten(Theme.accent, 0.15f * hover(option to "add", addHovered)))
        if (option.canAdd) context.drawText(addText, addX + 12, addY + 5, 0xFFFFFFFF.toInt())
        if (option.canAdd && addY + 18 > contentY && addY < contentY + contentH) {
            hits += Hit(addX, addY, addW, 18, clip = true, label = "objectlist:add:${option.name}") { _, _ ->
                // The list and the new entry open right away, ready to be filled
                if (!isOpen(option.key)) toggleOpen(option.key)
                val entry = option.add()
                if (!isEntryOpen(entry)) toggleEntry(entry)
            }
        }

        if (!expanded) return headerHeight
        var entryY = y + headerHeight + CARD_GAP
        val entries = option.entries.toList()
        if (entries.isEmpty()) {
            val emptyText = if (option.canAdd) "§8Nothing here yet. Use + ${option.addText} to create one." else "§8Nothing here."
            context.drawText(emptyText, x + 14, entryY + 2, Theme.TEXT_SUBTLE)
            return entryY + 12 - y
        }
        entries.forEachIndexed { index, entry ->
            entryY += drawObjectListEntry(context, option, entry, index, x + 12, entryY, w - 12, mouseX, mouseY) + CARD_GAP
        }
        return entryY - y - CARD_GAP
    }

    private fun drawObjectListEntry(
        context: GuiGraphicsExtractor,
        option: OptionNode.ObjectList,
        entry: Any,
        index: Int,
        x: Int,
        y: Int,
        w: Int,
        mouseX: Int,
        mouseY: Int,
    ): Int {
        val expanded = isEntryOpen(entry)
        val headerHeight = 26
        val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, w, headerHeight)
        val anim = hover(entry, hovered || expanded)
        context.roundedRect(x, y, w, headerHeight, 7, Theme.lerpColor(Theme.SURFACE, Theme.SURFACE_HOVER, anim))
        context.drawText(if (expanded) "▾" else "▸", x + 12, y + 9, Theme.accent)
        val toggleEntry = (entry as? com.kai.config.core.ObjectListEntry)?.takeIf { it.hasToggle }
        val listEntry = entry as? com.kai.config.core.ObjectListEntry
        val canDelete = listEntry?.canDelete ?: true
        val titleText = font.plainSubstrByWidth(option.title(entry, index), w - 60 - if (toggleEntry != null) 40 else 0)
        context.drawText(titleText, x + 24, y + 9, Theme.TEXT)
        val subtitle = listEntry?.subtitle().orEmpty()
        if (subtitle.isNotEmpty()) {
            val subtitleX = x + 24 + font.width(titleText) + 8
            context.drawText(font.plainSubstrByWidth(subtitle, (x + w - 40) - subtitleX), subtitleX, y + 9, Theme.TEXT_MUTED)
        }

        // Delete button
        val deleteSize = if (canDelete) 16 else 0
        val deleteX = x + w - 8 - deleteSize
        val deleteY = y + (headerHeight - 16) / 2
        val deleteHovered = canDelete && isInside(mouseX.toDouble(), mouseY.toDouble(), deleteX, deleteY, deleteSize, deleteSize)
        if (deleteHovered) context.roundedRect(deleteX, deleteY, deleteSize, deleteSize, 5, 0xFF5A2328.toInt())
        if (canDelete) context.drawText("✕", deleteX + 4, deleteY + 4, if (deleteHovered) 0xFFFFFFFF.toInt() else Theme.TEXT_MUTED)

        // On/off toggle, left of the ✕
        val toggleW = 28
        val toggleH = 14
        val toggleX = deleteX - 10 - toggleW
        val toggleY = y + (headerHeight - toggleH) / 2
        if (toggleEntry != null) {
            val on = toggleEntry.toggled
            context.roundedRect(toggleX, toggleY, toggleW, toggleH, 7, if (on) Theme.accent else Theme.SURFACE_HOVER)
            val knob = toggleH - 4
            context.roundedRect(if (on) toggleX + toggleW - knob - 2 else toggleX + 2, toggleY + 2, knob, knob, knob / 2, 0xFFFFFFFF.toInt())
        }

        if (y + headerHeight > contentY && y < contentY + contentH) {
            hits += Hit(x, y, w, headerHeight, clip = true, label = "objectlist:entry:${option.name}:$index") { _, _ ->
                toggleEntry(entry)
            }
            if (toggleEntry != null) {
                hits += Hit(toggleX, toggleY, toggleW, toggleH, clip = true, label = "objectlist:toggle:${option.name}:$index") { _, _ ->
                    toggleEntry.toggled = !toggleEntry.toggled
                }
            }
            // After the header, so a click on the ✕ goes here
            if (canDelete) {
                hits += Hit(deleteX, deleteY, deleteSize, deleteSize, clip = true, label = "objectlist:delete:${option.name}:$index") { _, _ ->
                    if (option.children(entry).any { it === focusedText }) focusedText = null
                    option.remove(entry)
                    savedExpandedEntries.remove(entry)
                    searchOpenedEntries.remove(entry)
                }
            }
        }

        if (!expanded) return headerHeight
        var childY = y + headerHeight + CARD_GAP
        for (child in option.children(entry)) {
            childY += drawOption(context, child, x + 12, childY, w - 12, mouseX, mouseY) + CARD_GAP
        }
        return childY - y - CARD_GAP
    }

    /**
     * Sortable list, like SkyHanni's (MoulConfig's) draggable list: every shown entry is a placeholder of the line
     * it adds to the overlay, with a ≡ handle. Drag an entry up or down to change the order, or onto the trash can
     * to hide it. Hidden entries are in the ≡ menu at the bottom, where a click shows them again.
     */
    private fun drawSortableList(
        context: GuiGraphicsExtractor,
        option: OptionNode.SortableList,
        x: Int,
        y: Int,
        w: Int,
        mouseX: Int,
        mouseY: Int,
    ): Int {
        val descLines = wrap(option.description, w - 36)
        val headerHeight = 8 + 10 + if (descLines.isEmpty()) 0 else 3 + descLines.size * 10 - 1

        // Open by default; a click on the name closes it down to this header
        val expanded = isOpen(option.key, openByDefault = true) || (dragList === option && dragEntry != null)
        if (!expanded) {
            val height = headerHeight + 8
            val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, w, height)
            context.roundedRect(x, y, w, height, 7, Theme.lerpColor(Theme.SURFACE, Theme.SURFACE_HOVER, hover(option, hovered)))
            context.drawText("▸", x + 12, y + 8, Theme.accent)
            context.drawText(option.name, x + 24, y + 8, Theme.TEXT)
            descLines.forEachIndexed { index, line -> context.text(font, line, x + 24, y + 21 + index * 10, Theme.TEXT_MUTED, false) }
            val countText = "${option.enabled.count { !option.isDivider(it) }} shown"
            context.drawText(countText, x + w - 12 - textWidth(countText), y + 8, Theme.TEXT_SUBTLE)
            if (y + height > contentY && y < contentY + contentH) {
                hits += Hit(x, y, w, height, clip = true, label = "list:toggle:${option.name}") { _, _ -> toggleOpen(option.key, openByDefault = true) }
            }
            return height
        }

        val enabled = option.enabled
        val dragging = dragList === option && dragEntry != null
        val divider = option.divider
        // With two zones, the first zone gets a header row above the entries
        val zoneHeaderHeight = if (divider != null) LIST_ROW_HEIGHT else 0
        val rowCount = enabled.size.coerceAtLeast(1)
        val panelTop = y + headerHeight + 8
        val rowsTop = panelTop + zoneHeaderHeight
        val rowsHeight = zoneHeaderHeight + rowCount * LIST_ROW_HEIGHT
        val barY = panelTop + rowsHeight + 4
        val height = barY - y + LIST_BAR_HEIGHT + 8

        val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, w, height)
        context.roundedRect(x, y, w, height, 7, Theme.lerpColor(Theme.SURFACE, Theme.SURFACE_HOVER, hover(option, hovered)))
        context.drawText("▾", x + 12, y + 8, Theme.accent)
        context.drawText(option.name, x + 24, y + 8, Theme.TEXT)
        descLines.forEachIndexed { index, line ->
            context.text(font, line, x + 24, y + 21 + index * 10, Theme.TEXT_MUTED, false)
        }
        if (!dragging && y + headerHeight > contentY && y < contentY + contentH) {
            hits += Hit(x, y, w, headerHeight, clip = true, label = "list:toggle:${option.name}") { _, _ -> toggleOpen(option.key, openByDefault = true) }
        }

        // Panel behind the rows, like the overlay the lines end up in
        val rowsX = x + 10
        val rowsW = w - 20
        context.roundedRect(rowsX, panelTop - 3, rowsW, rowsHeight + 6, 5, 0xFF14161C.toInt())
        if (divider != null) drawZoneHeader(context, divider.firstZoneName, rowsX, panelTop)

        if (enabled.isEmpty()) {
            context.drawText("§8Everything is hidden. Add lines back with ≡ below.", rowsX + 8, rowsTop + 3, Theme.TEXT_SUBTLE)
        }

        // While dragging, the other rows leave a gap where the dragged row will be dropped
        val others = if (dragging) enabled.filter { it != dragEntry } else enabled
        val insertIndex = if (dragging) {
            val draggedTop = dragMouseY - dragGrabOffset
            ((draggedTop - rowsTop + LIST_ROW_HEIGHT / 2) / LIST_ROW_HEIGHT).toInt().coerceIn(0, others.size)
        } else {
            -1
        }
        if (dragging) dragInsertIndex = insertIndex

        others.forEachIndexed { index, entry ->
            val slot = if (dragging && index >= insertIndex) index + 1 else index
            val rowY = rowsTop + slot * LIST_ROW_HEIGHT
            // The divider is the header of the second zone: it stays in place and cannot be dragged
            if (option.isDivider(entry)) {
                drawZoneHeader(context, divider!!.secondZoneName, rowsX, rowY)
                return@forEachIndexed
            }
            val rowHovered = !dragging && isInside(mouseX.toDouble(), mouseY.toDouble(), rowsX, rowY, rowsW, LIST_ROW_HEIGHT)
            if (rowHovered) context.roundedRect(rowsX + 2, rowY, rowsW - 4, LIST_ROW_HEIGHT, 4, 0xFF2A2D3A.toInt())
            context.drawText("≡", rowsX + 6, rowY + 3, if (rowHovered) Theme.TEXT else Theme.TEXT_SUBTLE)
            context.drawText(entry.toString(), rowsX + 18, rowY + 3, Theme.TEXT, Theme.textShadow)

            val rowVisible = rowY + LIST_ROW_HEIGHT > contentY && rowY < contentY + contentH
            if (rowVisible && !dragging) {
                hits += Hit(rowsX, rowY, rowsW, LIST_ROW_HEIGHT, clip = true, label = "list:${option.name}:$entry") { _, my ->
                    dragList = option
                    dragEntry = entry
                    dragMouseY = my
                    dragGrabOffset = my - rowY
                    dragInsertIndex = index
                }
            }
        }

        // Bottom bar: ≡ menu with the hidden lines on the left, trash can on the right
        val menuText = "≡  Hidden (${option.disabled.size})"
        val menuW = textWidth(menuText) + 14
        val menuX = rowsX
        val menuOpen = openListMenu === option
        val menuHovered = isInside(mouseX.toDouble(), mouseY.toDouble(), menuX, barY, menuW, LIST_BAR_HEIGHT)
        val menuColor = if (menuOpen || menuHovered) 0xFF323646.toInt() else 0xFF2A2D3A.toInt()
        context.roundedRect(menuX, barY, menuW, LIST_BAR_HEIGHT, 5, menuColor)
        context.drawText(menuText, menuX + 7, barY + 5, if (option.disabled.isEmpty()) Theme.TEXT_SUBTLE else Theme.TEXT)
        if (barY + LIST_BAR_HEIGHT > contentY && barY < contentY + contentH) {
            hits += Hit(menuX, barY, menuW, LIST_BAR_HEIGHT, clip = true, label = "listmenu:${option.name}") { _, _ ->
                if (menuOpen) {
                    openListMenu = null
                } else if (option.disabled.isNotEmpty()) {
                    openListMenu = option
                    listMenuX = menuX
                    listMenuY = barY + LIST_BAR_HEIGHT + 3
                }
            }
        }

        val trashSize = LIST_BAR_HEIGHT
        val trashX = rowsX + rowsW - trashSize
        val overTrash = dragging && isInside(mouseX.toDouble(), mouseY.toDouble(), trashX - 4, barY - 4, trashSize + 8, trashSize + 8)
        if (dragging) {
            dragTrash = intArrayOf(trashX - 4, barY - 4, trashSize + 8, trashSize + 8)
            dragOverTrash = overTrash
        }
        drawTrashCan(context, trashX, barY, trashSize, active = dragging, hot = overTrash)

        // The dragged row follows the mouse, on top of everything else in the card
        if (dragging) {
            val entry = dragEntry!!
            val rowY = (dragMouseY - dragGrabOffset).toInt()
            val color = if (overTrash) 0xFF5A2328.toInt() else Theme.withAlpha(Theme.accent, 90)
            context.roundedRect(rowsX + 2, rowY, rowsW - 4, LIST_ROW_HEIGHT, 4, color)
            context.drawText("≡", rowsX + 6, rowY + 3, Theme.TEXT)
            context.drawText(entry.toString(), rowsX + 18, rowY + 3, Theme.TEXT, Theme.textShadow)
        }
        return height
    }

    /** Name of a zone of a sortable list, in the accent color, like "Priority" or "Secondary". */
    private fun drawZoneHeader(context: GuiGraphicsExtractor, name: String, x: Int, y: Int) {
        context.drawText("§l${name.uppercase()}", x + 8, y + 3, Theme.accent)
    }

    /** A small trash can: lid, handle and body with three slots. Red while a row is dragged over it. */
    private fun drawTrashCan(context: GuiGraphicsExtractor, x: Int, y: Int, size: Int, active: Boolean, hot: Boolean) {
        val background = when {
            hot -> 0xFF7F1D1D.toInt()
            active -> 0xFF3A2328.toInt()
            else -> 0xFF2A2D3A.toInt()
        }
        context.roundedRect(x, y, size, size, 5, background)
        val color = when {
            hot -> 0xFFFFFFFF.toInt()
            active -> Theme.DANGER
            else -> Theme.TEXT_MUTED
        }
        val cx = x + size / 2
        context.fill(cx - 2, y + 4, cx + 2, y + 5, color) // handle
        context.fill(cx - 5, y + 5, cx + 5, y + 6, color) // lid
        context.fill(cx - 4, y + 7, cx + 4, y + size - 4, color) // body
        for (slotX in intArrayOf(cx - 2, cx, cx + 2)) {
            context.fill(slotX, y + 8, slotX + 1, y + size - 5, background)
        }
    }

    /** The ≡ menu of a sortable list: the hidden lines; a click shows the line again. */
    private fun drawListMenuPopup(context: GuiGraphicsExtractor, option: OptionNode.SortableList, mouseX: Int, mouseY: Int) {
        val hidden = option.disabled
        if (hidden.isEmpty()) {
            openListMenu = null
            return
        }
        val rowHeight = 14
        val w = hidden.maxOf { textWidth(it.toString()) } + 30
        val h = hidden.size * rowHeight + 6
        val x = listMenuX
        val y = if (listMenuY + h > height - 4) listMenuY - h - LIST_BAR_HEIGHT - 6 else listMenuY

        context.shadow(x, y, w, h, 6, 90)
        context.roundedRect(x, y, w, h, 6, 0xFF1A1C24.toInt())
        popupHits += Hit(x, y, w, h, clip = false) { _, _ -> }
        hidden.forEachIndexed { index, entry ->
            val rowY = y + 3 + index * rowHeight
            val rowHovered = isInside(mouseX.toDouble(), mouseY.toDouble(), x + 3, rowY, w - 6, rowHeight)
            if (rowHovered) context.roundedRect(x + 3, rowY, w - 6, rowHeight, 4, Theme.withAlpha(Theme.accent, 60))
            context.drawText("§a+", x + 8, rowY + 3, Theme.TEXT)
            context.drawText(entry.toString(), x + 20, rowY + 3, Theme.TEXT, Theme.textShadow)
            popupHits += Hit(x + 3, rowY, w - 6, rowHeight, clip = false, label = "listadd:${option.name}:$entry") { _, _ ->
                option.add(entry)
                if (option.disabled.isEmpty()) openListMenu = null
            }
        }
    }

    /** Ends a drag: drop on the trash can hides the entry, anywhere else puts it at the gap. */
    private fun finishListDrag() {
        val list = dragList
        val entry = dragEntry
        if (list != null && entry != null) {
            if (dragOverTrash) list.remove(entry) else list.moveTo(entry, dragInsertIndex)
        }
        dragList = null
        dragEntry = null
        dragOverTrash = false
        dragTrash = null
    }

    private fun controlWidth(option: OptionNode): Int = when (option) {
        is OptionNode.Toggle -> 24
        is OptionNode.Slider -> 130
        is OptionNode.Dropdown -> 112
        is OptionNode.TextInput -> 130
        is OptionNode.Keybind -> 112
        is OptionNode.Icon -> 130
        is OptionNode.Button -> textWidth(option.buttonText) + 24
        is OptionNode.Unsupported -> textWidth("/ka classic")
        else -> 0
    }

    private fun drawControl(
        context: GuiGraphicsExtractor,
        option: OptionNode,
        controlX: Int,
        centerY: Int,
        cardX: Int,
        cardY: Int,
        cardW: Int,
        cardH: Int,
        visible: Boolean,
        mouseX: Int,
        mouseY: Int,
    ) {
        when (option) {
            is OptionNode.Toggle -> {
                val on = hoverAnimations.getOrPut(option to "toggle") { AnimatedFloat(if (option.value) 1f else 0f) }
                    .update(if (option.value) 1f else 0f)
                val ty = centerY - 6
                context.roundedRect(controlX, ty, 24, 12, 6, Theme.lerpColor(Theme.CONTROL_OFF, Theme.accent, on))
                context.roundedRect(controlX + 2 + (12 * on).roundToInt(), ty + 2, 8, 8, 4, 0xFFFFFFFF.toInt())
                // The whole card toggles the option
                if (visible) hits += Hit(cardX, cardY, cardW, cardH, clip = true, label = "option:${option.name}") { _, _ -> option.value = !option.value }
            }

            is OptionNode.Slider -> {
                val trackW = 86
                val trackX = controlX + 130 - trackW
                val fraction = ((option.value - option.min) / (option.max - option.min)).coerceIn(0f, 1f)
                val valueText = option.format()
                context.drawText(valueText, trackX - 8 - textWidth(valueText), centerY - 4, Theme.TEXT)
                context.roundedRect(trackX, centerY - 2, trackW, 4, 2, Theme.CONTROL_OFF)
                context.roundedRect(trackX, centerY - 2, (trackW * fraction).roundToInt().coerceAtLeast(2), 4, 2, Theme.accent)
                val knobX = trackX + (trackW * fraction).roundToInt() - 5
                val dragging = draggingSlider === option
                val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), trackX - 5, centerY - 7, trackW + 10, 14)
                val grow = hover(option to "knob", dragging || hovered)
                val knobSize = 10 + (2 * grow).roundToInt()
                context.roundedRect(knobX - (knobSize - 10) / 2, centerY - knobSize / 2, knobSize, knobSize, knobSize / 2, 0xFFFFFFFF.toInt())
                if (visible) {
                    hits += Hit(trackX - 5, centerY - 7, trackW + 10, 14, clip = true) { mx, _ ->
                        draggingSlider = option
                        sliderTrackX = trackX
                        sliderTrackWidth = trackW
                        updateSlider(mx)
                    }
                }
            }

            is OptionNode.Dropdown -> {
                val w = 112
                val h = 18
                val y = centerY - h / 2
                val open = openDropdown === option
                val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), controlX, y, w, h)
                val anim = hover(option to "dropdown", open || hovered)
                context.roundedRect(controlX, y, w, h, 6, Theme.lerpColor(0xFF2A2D3A.toInt(), 0xFF323646.toInt(), anim))
                context.drawText(font.plainSubstrByWidth(option.selectedLabel, w - 26), controlX + 8, y + 5, Theme.TEXT)
                context.drawText(if (open) "▴" else "▾", controlX + w - 13, y + 5, Theme.TEXT_MUTED)
                if (visible) {
                    hits += Hit(controlX, y, w, h, clip = true, label = "dropdownbox:${option.name}") { _, _ ->
                        if (open) {
                            openDropdown = null
                        } else {
                            openDropdown = option
                            dropdownX = controlX
                            dropdownY = y + h + 3
                            dropdownWidth = w
                            dropdownScroll = (option.selectedIndex - DROPDOWN_ROWS / 2).coerceIn(0, (option.labels.size - DROPDOWN_ROWS).coerceAtLeast(0))
                        }
                    }
                }
            }

            is OptionNode.TextInput -> {
                val w = 130
                val h = 18
                val y = centerY - h / 2
                val focused = focusedText === option
                val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), controlX, y, w, h)
                val anim = hover(option to "text", focused || hovered)
                context.roundedRect(controlX, y, w, h, 6, Theme.lerpColor(0xFF14161C.toInt(), 0xFF2A2D3A.toInt(), if (focused) 1f else anim * 0.5f))
                val field = textField.takeIf { focused }
                if (field != null) {
                    field.draw(context, controlX + 7, y + 5, w - 14, true, Theme.TEXT)
                } else {
                    val value = option.value
                    val shown = if (value.isEmpty()) "§8${option.placeholder ?: "empty"}" else font.plainSubstrByWidth(value, w - 14)
                    context.drawText(shown, controlX + 7, y + 5, Theme.TEXT)
                }
                if (visible) {
                    hits += Hit(controlX, y, w, h, clip = true) { mx, _ ->
                        searchFocused = false
                        if (focusedText !== option) focusText(option)
                        textField?.clickAt((mx - controlX - 7).toInt())
                    }
                }
            }

            is OptionNode.Keybind -> {
                val w = 112
                val h = 18
                val y = centerY - h / 2
                val listening = listeningKey === option
                val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), controlX, y, w, h)
                val anim = hover(option to "keybind", listening || hovered)
                context.roundedRect(controlX, y, w, h, 6, Theme.lerpColor(0xFF2A2D3A.toInt(), 0xFF323646.toInt(), anim))
                val label = if (listening) "§e> Press a key <" else McCompat.keyName(option.value)
                context.drawText(label, controlX + (w - textWidth(label)) / 2, y + 5, Theme.TEXT)
                if (visible) hits += Hit(controlX, y, w, h, clip = true) { _, _ -> listeningKey = if (listening) null else option }
            }

            is OptionNode.Icon -> {
                // The icon and its name; a click opens the picker
                val w = 130
                val h = 20
                val y = centerY - h / 2
                val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), controlX, y, w, h)
                val anim = hover(option to "icon", hovered)
                context.roundedRect(controlX, y, w, h, 6, Theme.lerpColor(0xFF2A2D3A.toInt(), 0xFF323646.toInt(), anim))
                val value = option.value.trim()
                val stack = com.kai.ui.IconCatalog.iconStack(value)
                context.item(stack, controlX + 2, y + 2)
                val name = if (value.isEmpty()) "§8Choose…" else com.kai.ui.IconCatalog.get(value)?.name ?: value
                context.drawText(font.plainSubstrByWidth(name, w - 34), controlX + 21, y + 6, Theme.TEXT)
                context.drawText("✎", controlX + w - 11, y + 6, Theme.TEXT_MUTED)
                if (visible) {
                    hits += Hit(controlX, y, w, h, clip = true, label = "icon:${option.name}") { _, _ ->
                        McCompat.setScreen(com.kai.ui.IconPickerScreen(this, value) { option.value = it })
                    }
                }
            }

            is OptionNode.Button -> {
                val w = textWidth(option.buttonText) + 24
                val h = 18
                val y = centerY - h / 2
                val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), controlX, y, w, h)
                val anim = hover(option to "button", hovered)
                context.roundedRect(controlX, y, w, h, 6, Theme.lighten(Theme.accent, 0.15f * anim))
                context.drawText(option.buttonText, controlX + 12, y + 5, 0xFFFFFFFF.toInt())
                if (visible) hits += Hit(controlX, y, w, h, clip = true) { _, _ -> option.press() }
            }

            is OptionNode.Unsupported -> context.drawText("§8/ka classic", controlX, centerY - 4, Theme.TEXT_SUBTLE)

            else -> Unit
        }
    }

    private fun drawDropdownPopup(context: GuiGraphicsExtractor, dropdown: OptionNode.Dropdown, mouseX: Int, mouseY: Int) {
        val rowHeight = 16
        val shown = dropdown.labels.size.coerceAtMost(DROPDOWN_ROWS)
        val maxScroll = (dropdown.labels.size - shown).coerceAtLeast(0)
        dropdownScroll = dropdownScroll.coerceIn(0, maxScroll)
        val h = shown * rowHeight + 6
        val y = if (dropdownY + h > height - 4) dropdownY - h - 24 else dropdownY
        // At least as wide as its longest label (with the mark of the selected one and the scroll bar); a wider popup
        // grows to the left, keeping its right edge under the box
        val widest = dropdown.labels.maxOfOrNull { font.width(it) } ?: 0
        val w = maxOf(dropdownWidth, widest + 9 + 16 + if (maxScroll > 0) 5 else 0)
        val x = (dropdownX + dropdownWidth - w).coerceAtLeast(4)
        dropdownBox = intArrayOf(x, y, w, h)

        context.shadow(x, y, w, h, 6, 90)
        context.roundedRect(x, y, w, h, 6, 0xFF1A1C24.toInt())

        // Clicking inside the popup but not on a row keeps it open. Added first: the click handler uses the
        // last area under the mouse, so the rows below must come after this one to receive the click.
        popupHits += Hit(x, y, w, h, clip = false) { _, _ -> }

        val rowW = if (maxScroll > 0) w - 11 else w - 6
        for (index in dropdownScroll until dropdownScroll + shown) {
            val label = dropdown.labels[index]
            val rowY = y + 3 + (index - dropdownScroll) * rowHeight
            val selected = index == dropdown.selectedIndex
            val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), x + 3, rowY, rowW, rowHeight)
            if (hovered) context.roundedRect(x + 3, rowY, rowW, rowHeight, 4, Theme.withAlpha(Theme.accent, 60))
            context.drawText(label, x + 9, rowY + 4, if (selected) Theme.accent else Theme.TEXT)
            if (selected) context.drawText("•", x + rowW - 7, rowY + 4, Theme.accent)
            popupHits += Hit(x + 3, rowY, rowW, rowHeight, clip = false, label = "dropdown:${dropdown.name}:$label") { _, _ ->
                dropdown.selectedIndex = index
                openDropdown = null
            }
        }
        // Scroll bar
        if (maxScroll > 0) {
            val trackY = y + 4
            val trackH = h - 8
            val thumbH = (trackH * shown / dropdown.labels.size).coerceAtLeast(10)
            val thumbY = trackY + (trackH - thumbH) * dropdownScroll / maxScroll
            context.roundedRect(x + w - 6, trackY, 3, trackH, 1, Theme.withAlpha(0xFFFFFF, 20))
            context.roundedRect(x + w - 6, thumbY, 3, thumbH, 1, Theme.withAlpha(0xFFFFFF, 90))
        }
    }

    private fun wrap(text: String, width: Int): List<FormattedCharSequence> {
        if (text.isEmpty() || width <= 10) return emptyList()
        return text.split("\n").flatMap { font.split(Component.literal(it), width) }
    }

    private fun updateSlider(mouseX: Double) {
        val slider = draggingSlider ?: return
        val fraction = ((mouseX - sliderTrackX) / sliderTrackWidth).toFloat().coerceIn(0f, 1f)
        slider.value = slider.min + (slider.max - slider.min) * fraction
    }

    // ---------------------------------------------------------------- Input

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val mx = event.x()
        val my = event.y()

        if (popupOpen) {
            popupHits.lastOrNull { isInside(mx, my, it.x, it.y, it.w, it.h) }?.let {
                it.onClick(mx, my)
                return true
            }
            openDropdown = null
            openListMenu = null
        }

        val inContent = isInside(mx, my, contentX, contentY, contentW, contentH)
        val hit = hits.lastOrNull { isInside(mx, my, it.x, it.y, it.w, it.h) && (!it.clip || inContent) }
        if (hit == null) {
            commitText()
            searchFocused = false
            return super.mouseClicked(event, doubleClick)
        }
        // Clicking anything unfocuses the text fields; the search field and text inputs focus themselves again
        commitText()
        searchFocused = false
        hit.onClick(mx, my)
        return true
    }

    override fun mouseDragged(event: MouseButtonEvent, dragX: Double, dragY: Double): Boolean {
        if (draggingSlider != null) {
            updateSlider(event.x())
            return true
        }
        if (dragList != null) {
            dragMouseY = event.y()
            return true
        }
        // Selecting text with the mouse in the search bar or a text option
        activeField()?.dragTo(event.x())
        return super.mouseDragged(event, dragX, dragY)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        draggingSlider = null
        searchField.release()
        textField?.release()
        if (dragList != null) {
            dragMouseY = event.y()
            dragTrash?.let { (x, y, w, h) -> dragOverTrash = isInside(event.x(), event.y(), x, y, w, h) }
            finishListDrag()
            return true
        }
        return super.mouseReleased(event)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        openDropdown?.let { dropdown ->
            val (bx, by, bw, bh) = dropdownBox
            if (isInside(mouseX, mouseY, bx, by, bw, bh)) {
                dropdownScroll = (dropdownScroll - scrollY.toInt().coerceIn(-3, 3).let { if (it == 0) (if (scrollY > 0) 1 else -1) else it })
                    .coerceIn(0, (dropdown.labels.size - DROPDOWN_ROWS).coerceAtLeast(0))
            }
            return true
        }
        if (popupOpen || dragList != null) return true
        if (sidebarMaxScroll > 0 && isInside(mouseX, mouseY, listX, listY, listW, listH)) {
            sidebarScrollTarget = (sidebarScrollTarget - (scrollY * 22).toFloat()).coerceIn(0f, sidebarMaxScroll)
            return true
        }
        scrollTarget -= (scrollY * 28).toFloat()
        return true
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val ctrl = event.modifiers() and CONTROL_MODIFIER != 0
        val editing = searchFocused || focusedText != null

        listeningKey?.let { option ->
            // Escape clears the key
            option.value = if (event.key() == KEY_ESCAPE) -1 else event.key()
            listeningKey = null
            return true
        }

        if (editing) {
            when (event.key()) {
                KEY_ESCAPE, KEY_ENTER -> {
                    commitText()
                    searchFocused = false
                }
                else -> activeField()?.keyPressed(event.key(), event.modifiers())
            }
            return true
        }

        if (ctrl && event.key() == KEY_F) {
            searchFocused = true
            return true
        }
        if (event.key() == KEY_ESCAPE && popupOpen) {
            openDropdown = null
            openListMenu = null
            return true
        }
        return super.keyPressed(event)
    }

    override fun charTyped(event: CharacterEvent): Boolean {
        if (!searchFocused && focusedText == null) return super.charTyped(event)
        if (event.isAllowedChatCharacter) activeField()?.insert(event.codepointAsString())
        return true
    }

    /** The text field being typed in: the search bar or a text option. */
    private fun activeField(): com.kai.ui.TextFieldState? = if (searchFocused) searchField else textField

    private fun commitText() {
        focusedText = null
        textField = null
    }

    override fun isPauseScreen(): Boolean = false

    /** Escape goes back to the screen that opened the config (for example Mod Menu), or closes it. */
    override fun onClose() {
        McCompat.setScreen(parent)
    }

    /** For the dev self test: center of the clickable area with this label, from the last drawn frame. */
    internal fun hitCenter(label: String): Pair<Double, Double>? =
        (hits + popupHits).lastOrNull { it.label == label }?.let { (it.x + it.w / 2.0) to (it.y + it.h / 2.0) }

    internal fun hitLabels(): List<String> = (hits + popupHits).map { it.label }.filter { it.isNotEmpty() }

    private val textInput = McCompat.TextInput()

    override fun removed() {
        super.removed()
        textInput.update(this, false)
        // Opened again later, the screen comes back exactly like this (until the game closes)
        savedCategory = selectedCategory
        savedSearch = search
        savedScroll = scrollTarget
        savedSidebarScroll = sidebarScrollTarget
        ConfigManager.saveConfig()
    }

    private companion object {
        const val DROPDOWN_ROWS = 8

        /** How the screen was left: the category, search and scroll. The open accordions are [savedExpanded]. */
        var savedCategory = 0
        var savedSearch = ""
        var savedScroll = 0f
        var savedSidebarScroll = 0f
        val savedExpanded = mutableSetOf<String>()

        /** Sections that are open by default (sortable lists) and were closed. */
        val savedCollapsed = mutableSetOf<String>()

        /** The open entries of object lists, by identity (entries of the same class can be equal). */
        val savedExpandedEntries: MutableSet<Any> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        const val HEADER_HEIGHT = 38
        const val SIDEBAR_WIDTH = 132
        const val CARD_GAP = 6
        const val LIST_ROW_HEIGHT = 14
        const val LIST_BAR_HEIGHT = 16

        const val CONTROL_MODIFIER = com.mojang.blaze3d.platform.InputConstants.MOD_CONTROL
        const val KEY_A = com.mojang.blaze3d.platform.InputConstants.KEY_A
        const val KEY_F = com.mojang.blaze3d.platform.InputConstants.KEY_F
        const val KEY_V = com.mojang.blaze3d.platform.InputConstants.KEY_V
        const val KEY_ESCAPE = com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE
        const val KEY_ENTER = com.mojang.blaze3d.platform.InputConstants.KEY_RETURN
        const val KEY_BACKSPACE = com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE
    }
}
