package com.kai.features.qol

import com.kai.features.qol.CraftHelper.Project
import com.kai.ui.IconCatalog
import com.kai.ui.Render2D.drawCenteredText
import com.kai.ui.Render2D.drawText
import com.kai.ui.Render2D.isInside
import com.kai.ui.Render2D.roundedOutline
import com.kai.ui.Render2D.roundedRect
import com.kai.ui.Render2D.shadow
import com.kai.ui.Render2D.textWidth
import com.kai.ui.Theme
import com.kai.utils.StringUtils.addSeparators
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import kotlin.math.max
import kotlin.math.min

/**
 * The window of /crafthelper: a search to add items and the saved crafts on the left; on the right the number of crafts, the prices to use,
 * the shopping list (tick what you bought, click an item to open it in the bazaar with the amount copied) and the
 * crafts to do in order (tick them as you go). Every ingredient can be switched between buying and crafting it.
 */
class CraftHelperScreen(private val parent: Screen? = null) : Screen(Component.literal("Craft Helper")) {
    private class Hit(
        val x: Int,
        val y: Int,
        val w: Int,
        val h: Int,
        val tooltip: String?,
        val rightAction: (() -> Unit)? = null,
        val action: (() -> Unit)?,
    )

    private val hits = mutableListOf<Hit>()
    private var mouseX = 0
    private var mouseY = 0
    private var scroll = 0

    /** Smooth scrolling: where the list is going, and where it is shown this frame. */
    private var scrollTarget = 0.0
    private var scrollShown = 0.0
    private var lastFrame = 0L

    /** The item whose recipes are being picked from (items with more than one), or null. */
    private var choosing: String? = null

    /** An item of the name whose variant is being picked (see [drawVariantPicker]), and the rarity picked for it. */
    private var variantPick: String? = CraftHelper.pendingVariants.also { CraftHelper.pendingVariants = null }
    private var variantRarity: String? = null

    /** The first hit of the recipe picker this frame: only those take clicks while it is open. */
    private var modalStart = -1
    private var maxScroll = 0
    private var clipTop = 0
    private var clipBottom = Int.MAX_VALUE

    /** The crafts box is being typed in, and what was typed. */
    private var editing = false
    private var typed = ""

    /** The game only sends typed letters while some text field asks for them: the search bar or the crafts box. */
    private val textInput = com.kai.utils.compat.McCompat.TextInput()

    /** Search of craftable items, on top of the saved crafts; its results open under it. */
    private val searchBar = com.kai.ui.SearchBar()

    /** Where the search results were drawn this frame (x, y, w, h), or null; nothing under them shows its tooltip. */
    private var resultsBox: IntArray? = null

    private val ironman get() = com.kai.data.ItemPriceApi.ironman

    private val winW get() = min(width - 20, 640)
    private val winH get() = min(height - 20, 380)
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
        modalStart = -1
        // The list glides to where it was scrolled
        val now = System.nanoTime()
        val dt = if (lastFrame == 0L) 0.0 else (now - lastFrame) / 1e9
        lastFrame = now
        scrollShown += (scrollTarget - scrollShown) * (1 - kotlin.math.exp(-dt * 16))
        if (kotlin.math.abs(scrollTarget - scrollShown) < 0.5) scrollShown = scrollTarget
        scroll = kotlin.math.round(scrollShown).toInt()

        context.shadow(winX, winY, winW, winH, 6, 80)
        context.roundedRect(winX, winY, winW, winH, 6, Theme.WINDOW)
        context.roundedOutline(winX, winY, winW, winH, 6, Theme.BORDER_STRONG)
        context.drawText("§lCraft Helper", winX + 12, winY + 10, Theme.accent)
        button(context, winX + winW - 24, winY + 7, 16, 14, "x") { onClose() }

        drawProjects(context)
        val project = CraftHelper.current
        val centerX = winX + LEFT_W + (winW - LEFT_W) / 2
        when {
            CraftHelper.projects == null -> context.drawCenteredText("§7Join SkyBlock to plan crafts", centerX, winY + winH / 2)
            project == null -> {
                context.drawCenteredText("§7Search an item on the left to plan its craft", centerX, winY + winH / 2 - 6)
                context.drawCenteredText("§8or use /crafthelper <item> [crafts]", centerX, winY + winH / 2 + 6)
            }
            else -> drawProject(context, project)
        }
        drawSearch(context)
        project?.let { drawChooser(context, it) }
        drawVariantPicker(context)
        drawTooltip(context)
        textInput.update(this, editing || searchBar.focused)
    }

    // ---------------------------------------------------------------- saved crafts

    private fun drawProjects(context: GuiGraphicsExtractor) {
        val x = winX + 8
        var y = winY + 28
        val w = LEFT_W - 16
        context.roundedRect(x, y + 24, w, winH - 60, 5, Theme.SURFACE)
        y += 24
        context.drawText("§7Saved crafts", x + 6, y + 6, Theme.TEXT_SUBTLE)
        y += 20
        val list = CraftHelper.projects.orEmpty()
        if (list.isEmpty()) context.drawText("§8None yet", x + 6, y)
        projectRows.clear()
        val dragged = draggedProject.takeIf { dragging }
        for (project in list.asReversed()) {
            if (y + 18 > winY + winH - 10) break
            projectRows += project to y
            // The row being dragged is drawn under the mouse instead, its place left empty
            if (project === dragged) {
                context.roundedOutline(x + 2, y, w - 4, 18, 3, Theme.BORDER)
                y += 20
                continue
            }
            val selected = project === CraftHelper.current
            val hovered = dragged == null && isInside(mouseX.toDouble(), mouseY.toDouble(), x + 2, y, w - 4, 18)
            if (selected || hovered) context.roundedRect(x + 2, y, w - 4, 18, 3, if (selected) Theme.withAlpha(Theme.accent, 60) else Theme.SURFACE_HOVER)
            context.fakeItem(IconCatalog.iconStack(project.item), x + 4, y + 1)
            val label = fit("${CraftHelper.fullName(project.item)}${rarityOf(project, project.item)} §7x${project.crafts}", w - 40)
            context.drawText(label, x + 22, y + 5)
            hits += Hit(x + 2, y, w - 20, 18, null) {
                CraftHelper.current = project
                resetScroll()
                choosing = null
                editing = false
            }
            val del = "✕"
            val dx = x + w - 14
            val overDel = isInside(mouseX.toDouble(), mouseY.toDouble(), dx - 2, y, 12, 18)
            context.drawText(del, dx, y + 5, if (overDel) Theme.DANGER else Theme.TEXT_SUBTLE)
            hits += Hit(dx - 2, y, 12, 18, "§7Delete this craft") { CraftHelper.delete(project) }
            y += 20
        }
        // The dragged craft follows the mouse, with a line where it would go
        if (dragged != null && projectRows.isNotEmpty()) {
            val target = dropIndex()
            val lineY = if (target < projectRows.size) projectRows[target].second - 1 else projectRows.last().second + 19
            context.fill(x + 4, lineY, x + w - 4, lineY + 1, Theme.accent)
            val rowY = (mouseY - 9).coerceIn(projectRows.first().second, projectRows.last().second)
            context.roundedRect(x + 2, rowY, w - 4, 18, 3, Theme.withAlpha(Theme.accent, 90))
            context.fakeItem(IconCatalog.iconStack(dragged.item), x + 4, rowY + 1)
            context.drawText(fit("${CraftHelper.fullName(dragged.item)}${rarityOf(dragged, dragged.item)} §7x${dragged.crafts}", w - 40), x + 22, rowY + 5)
        }
    }

    /** Where each saved craft was drawn this frame (top to bottom), for dragging them. */
    private val projectRows = mutableListOf<Pair<Project, Int>>()

    /** The saved craft pressed on (it is dragged once the mouse moves a little), and whether it is being dragged. */
    private var draggedProject: Project? = null
    private var dragFromY = 0.0
    private var dragging = false

    /** The row (top to bottom) the dragged craft would go to, from the mouse. */
    private fun dropIndex(): Int {
        val index = projectRows.indexOfFirst { (_, rowY) -> mouseY < rowY + 9 }
        return if (index < 0) projectRows.size else index
    }

    /** Moves the dragged craft to where it was let go. The list is drawn newest first, so the order is reversed. */
    private fun dropProject() {
        val project = draggedProject ?: return
        val list = CraftHelper.projects ?: return
        val shown = projectRows.map { it.first }.toMutableList()
        val from = shown.indexOf(project)
        if (from < 0) return
        var to = dropIndex()
        if (to > from) to--
        if (to == from) return
        shown.removeAt(from)
        shown.add(to, project)
        // Crafts not drawn (below the bottom) keep their place, before the drawn ones
        val hidden = list.filter { it !in shown }
        list.clear()
        list += hidden
        list += shown.asReversed()
        CraftHelper.save()
    }

    // ---------------------------------------------------------------- search

    private fun drawSearch(context: GuiGraphicsExtractor) {
        val x = winX + 8
        val y = winY + 28
        val w = LEFT_W - 16
        searchBar.draw(context, x, y, w, mouseX, mouseY, "Add an item…", null)
        resultsBox = null
        val query = searchBar.text
        if (!searchBar.focused || query.isBlank()) return

        val results = CraftHelper.search(query, MAX_RESULTS)
        val listW = 240
        val rows = max(1, results.size)
        val listY = y + com.kai.ui.SearchBar.HEIGHT + 2
        val listH = rows * RESULT_H + 6
        resultsBox = intArrayOf(x, listY, listW, listH)
        // Clicks on the list never reach what is under it
        hits += Hit(x, listY, listW, listH, null) {}
        context.shadow(x, listY, listW, listH, 4, 60)
        context.roundedRect(x, listY, listW, listH, 4, Theme.WINDOW)
        context.roundedOutline(x, listY, listW, listH, 4, Theme.BORDER_STRONG)
        if (results.isEmpty()) {
            val text = if (CraftHelper.recipesLoaded) "§8No craftable item matches" else "§8Loading the recipes…"
            context.drawText(text, x + 8, listY + 7)
            return
        }
        results.forEachIndexed { index, (id, name) ->
            val rowY = listY + 3 + index * RESULT_H
            val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), x + 2, rowY, listW - 4, RESULT_H)
            if (hovered || (index == 0 && !resultsHovered(x, listY, listW, listH))) {
                context.roundedRect(x + 2, rowY, listW - 4, RESULT_H, 3, Theme.SURFACE_HOVER)
            }
            context.fakeItem(IconCatalog.iconStack(id), x + 5, rowY + 1)
            context.drawText(fit(name + CraftHelper.variantsOf(id).size.let { if (it > 1) " §8($it variants)" else "" }, listW - 32), x + 25, rowY + 5)
            hits += Hit(x + 2, rowY, listW - 4, RESULT_H, null) { pick(id) }
        }
    }

    private fun resultsHovered(x: Int, y: Int, w: Int, h: Int) = isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, w, h)

    /** Adds the item chosen in the search and shows it. */
    private fun pick(id: String) {
        searchBar.input.set("")
        searchBar.focused = false
        // A name with variants: one is picked first
        if (variantPick == null && CraftHelper.variantsOf(id).size > 1) {
            variantPick = id
            variantRarity = null
            return
        }
        CraftHelper.add(id)
        editing = false
        resetScroll()
        choosing = null
    }

    private fun resetScroll() {
        scroll = 0
        scrollTarget = 0.0
        scrollShown = 0.0
    }

    // ---------------------------------------------------------------- variants

    /** Rarities the items of [family] are made in (their recipe labels), in order; empty when they have one. */
    private fun raritiesOf(family: List<String>): List<String> =
        family.flatMap { id -> CraftHelper.recipesOf(id).mapNotNull { it.label } }.distinct()

    /**
     * The picker of an item with variants (the Inferno Minion Fuel): its rarity first, when it has several, then the
     * variant (the specialty). Picking adds the item with that rarity's recipe.
     */
    private fun drawVariantPicker(context: GuiGraphicsExtractor) {
        val any = variantPick ?: return
        val family = CraftHelper.variantsOf(any)
        val rarities = raritiesOf(family)
        val rarity = variantRarity
        val pickingRarity = rarities.size > 1 && rarity == null
        val options: List<Pair<String, () -> Unit>> = if (pickingRarity) {
            rarities.map { label -> "${rarityColor(label)}$label" to { variantRarity = label } }
        } else {
            family.filter { id -> rarity == null || CraftHelper.recipesOf(id).any { it.label == rarity } }.map { id ->
                "§f${CraftHelper.variantLabel(id) ?: CraftHelper.nameOf(id)}" to { addVariant(id, rarity) }
            }
        }
        val icons = if (pickingRarity) null else family.filter { id -> rarity == null || CraftHelper.recipesOf(id).any { it.label == rarity } }

        modalStart = hits.size
        context.fill(winX, winY, winX + winW, winY + winH, Theme.withAlpha(0xFF05060A.toInt(), 170))
        hits += Hit(winX, winY, winW, winH, null) {}
        val cardH = 22
        val columns = if (options.size > 6) 2 else 1
        val boxW = min(winW - 40, if (columns == 2) 420 else 260)
        val cardW = (boxW - 12 - (columns - 1) * 4) / columns
        val rows = (options.size + columns - 1) / columns
        val boxH = 34 + rows * (cardH + 4) + 6
        val bx = winX + (winW - boxW) / 2
        val by = winY + max(8, (winH - boxH) / 2)
        context.shadow(bx, by, boxW, boxH, 6, 80)
        context.roundedRect(bx, by, boxW, boxH, 6, Theme.WINDOW)
        context.roundedOutline(bx, by, boxW, boxH, 6, Theme.BORDER_STRONG)
        context.fakeItem(IconCatalog.iconStack(any), bx + 8, by + 6)
        val step = if (pickingRarity) com.kai.utils.Lang.tr("Rarity") else if (rarities.size > 1) "Specialty §8· ${rarityColor(rarity!!)}$rarity" else com.kai.utils.Lang.tr("Variant")
        context.drawText(fit("§l${CraftHelper.familyName(any)} §r§7— $step", boxW - 60), bx + 28, by + 10)
        button(context, bx + boxW - 22, by + 6, 16, 14, "x") { closeVariants() }
        // Back to the rarities
        if (!pickingRarity && rarities.size > 1) button(context, bx + boxW - 44, by + 6, 18, 14, "<", tooltip = "§7Pick another rarity") { variantRarity = null }
        options.forEachIndexed { index, (text, action) ->
            val cx = bx + 6 + (index % columns) * (cardW + 4)
            val cy = by + 30 + (index / columns) * (cardH + 4)
            val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), cx, cy, cardW, cardH)
            context.roundedRect(cx, cy, cardW, cardH, 4, if (hovered) Theme.SURFACE_HOVER else Theme.SURFACE)
            val textX = icons?.getOrNull(index)?.let { id ->
                context.fakeItem(IconCatalog.iconStack(CraftHelper.variantItem(id)?.takeIf { com.kai.data.ItemPriceApi.nameOfId(it) != null || com.kai.data.CraftRecipes.icons.containsKey(it) } ?: id), cx + 3, cy + 3)
                cx + 22
            } ?: (cx + 8)
            context.drawText(fit(text, cardW - (textX - cx) - 4), textX, cy + 7)
            hits += Hit(cx, cy, cardW, cardH, null, action = action)
        }
    }

    /** Adds the variant [id], using the recipe of [rarity] when one was picked. */
    private fun addVariant(id: String, rarity: String?) {
        closeVariants()
        // Added straight away: pick() would open the picker again for an item with variants
        CraftHelper.add(id)
        editing = false
        resetScroll()
        choosing = null
        val project = CraftHelper.current ?: return
        val index = rarity?.let { label -> CraftHelper.recipesOf(id).indexOfFirst { it.label == label } } ?: -1
        if (index >= 0) project.recipeChoice[id] = index
        CraftHelper.save()
    }

    private fun closeVariants() {
        variantPick = null
        variantRarity = null
    }

    // ---------------------------------------------------------------- one craft

    private fun drawProject(context: GuiGraphicsExtractor, project: Project) {
        val x = winX + LEFT_W
        val w = winW - LEFT_W - 10
        var y = winY + 28
        val plan = CraftHelper.plan(project)

        // The main action, at the very top: the recipe of the item in game, or the Forge for Forge recipes, which
        // /viewrecipe does not open ("Invalid recipe")
        run {
            val text = if (isForge(project.item)) "⚒ Forge" else "⚒ Craft"
            val bw = textWidth(text) + 20
            val bx = winX + winW - 30 - bw
            val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), bx, winY + 6, bw, 18)
            context.roundedRect(bx, winY + 6, bw, 18, 4, if (hovered) Theme.lerpColor(Theme.accent, 0xFFFFFFFF.toInt(), 0.2f) else Theme.accent)
            context.drawText("§l$text", bx + (bw - textWidth("§l$text")) / 2, winY + 11, 0xFFFFFFFF.toInt())
            hits += Hit(bx, winY + 6, bw, 18, recipeTip(project.item)) { openRecipe(project.item) }
        }

        // Item and crafts
        context.fakeItem(IconCatalog.iconStack(project.item), x, y + 2)
        val root = plan?.steps?.lastOrNull()
        val infoParts = mutableListOf<String>()
        if (root != null) infoParts += "§7makes §f${root.made.addSeparators()}"
        if (plan != null) {
            // Ironman: no costs, NPC prices say nothing about what to buy
            if (!ironman) infoParts += "§7Cost §6" + (if (plan.complete) "" else "≥ ") + ItemPriceTooltip.coins(plan.total)
            val forgeTime = plan.steps.filter { it.forge }.sumOf { it.seconds.toLong() }
            if (forgeTime > 0) infoParts += "§7Forge §b${duration(forgeTime)}"
        }
        val info = infoParts.joinToString(" §8· ") { com.kai.utils.Lang.tr(it) }

        var bx = x + w
        val boxText = if (editing) typed + if ((System.currentTimeMillis() / 500) % 2 == 0L) "_" else " " else project.crafts.addSeparators()
        bx -= 18
        button(context, bx, y + 2, 16, 16, "+") { changeCrafts(project, if (Minecraft.getInstance().hasShiftDown()) 10 else 1) }
        val boxW = max(44, textWidth(boxText) + 12)
        bx -= boxW + 3
        context.roundedRect(bx, y + 2, boxW, 16, 3, if (editing) Theme.withAlpha(Theme.accent, 70) else Theme.CONTROL_OFF)
        context.drawText(boxText, bx + (boxW - textWidth(boxText)) / 2, y + 6)
        hits += Hit(bx, y + 2, boxW, 16, "§7Click and type the number of crafts\n§8Formulas work too: 3*7, 4x7, 2k") {
            editing = true
            typed = ""
        }
        bx -= 19
        button(context, bx, y + 2, 16, 16, "-") { changeCrafts(project, if (Minecraft.getInstance().hasShiftDown()) -10 else -1) }
        val label = "Crafts"
        context.drawText("§7$label", bx - textWidth(label) - 5, y + 6)
        val headerW = bx - textWidth(label) - 12 - (x + 20)
        context.drawText(fit("§l${CraftHelper.nameOf(project.item)}§r${rarityOf(project, project.item)}${CraftHelper.variantSuffix(project.item)}", headerW), x + 20, y + 2)
        context.drawText(fit(info, headerW), x + 20, y + 12)
        y += 26

        // Prices
        var mx = x
        for (instabuy in if (ironman) emptyList() else listOf(false, true)) {
            val text = if (instabuy) "Instabuy" else "Buy Order"
            val bw = textWidth(text) + 14
            button(context, mx, y, bw, 16, text, selected = project.instabuy == instabuy) {
                project.instabuy = instabuy
                CraftHelper.save()
            }
            mx += bw + 4
        }
        if (!ironman) run {
            val settings = com.kai.Kai.config.inventory.itemPrices
            val text = "Cheapest Way"
            val bw = textWidth(text) + 14
            button(
                context, mx + 6, y, bw, 16, text, selected = settings.craftHelperCheapest,
                tooltip = "§7On: craft every ingredient that is cheaper to craft than to buy\n§7Off: only the item's own recipe",
            ) {
                settings.craftHelperCheapest = !settings.craftHelperCheapest
                com.kai.config.ConfigManager.saveConfig()
            }
            mx += bw + 10
        }
        if (project.choices.isNotEmpty()) {
            val text = "Reset choices"
            val bw = textWidth(text) + 14
            button(context, mx + 6, y, bw, 16, text) {
                project.choices.clear()
                CraftHelper.save()
            }
            mx += bw + 10
        }
        recipeLabel(project, project.item)?.let { text ->
            val bw = textWidth(text) + 14
            button(context, mx + 6, y, bw, 16, text, tooltip = "§7This item has more than one recipe: pick the one to use") {
                choosing = project.item
            }
        }
        y += 24

        if (plan == null) {
            if (CraftHelper.needsChoice(project, project.item)) {
                // It has more than one recipe: one has to be picked first
                choosing = project.item
                context.drawText("§7Pick the recipe to use for this item.", x, y)
            } else {
                context.drawText("§cThis item has no recipe any more.", x, y)
            }
            return
        }

        // Lists
        val areaTop = y
        val areaBottom = winY + winH - 8
        context.enableScissor(x - 2, areaTop, x + w + 2, areaBottom)
        clipTop = areaTop
        clipBottom = areaBottom
        var rowY = areaTop - scroll
        rowY = section(context, x, rowY, w, "Shopping list", "")
        var hx = x + w - 4
        for ((label, colW) in COLUMNS.asReversed()) {
            if (ironman && label == COLUMNS.last().first) {
                hx -= colW
                continue
            }
            context.drawText(label, hx - textWidth(label), rowY - 15)
            hx -= colW
        }
        for (purchase in plan.purchases) {
            rowY = purchaseRow(context, project, purchase, x, rowY, w)
        }
        if (plan.purchases.isEmpty()) {
            context.drawText("§8Nothing to buy", x + 4, rowY + 4)
            rowY += ROW_H
        }
        rowY += 8
        rowY = section(context, x, rowY, w, "Crafts, in order", "")
        // The item itself is not listed: its button is the one on top
        val steps = plan.steps.filter { !it.root }
        for (step in steps) rowY = stepRow(context, project, step, x, rowY, w)
        if (steps.isEmpty()) {
            context.drawText("§8Nothing to craft before the item itself", x + 4, rowY + 4)
            rowY += ROW_H
        }
        context.disableScissor()
        clipTop = 0
        clipBottom = Int.MAX_VALUE
        maxScroll = max(0, rowY + scroll - areaBottom + 4)
        scrollTarget = scrollTarget.coerceIn(0.0, maxScroll.toDouble())
        scroll = scroll.coerceIn(0, maxScroll)
    }

    private fun section(context: GuiGraphicsExtractor, x: Int, y: Int, w: Int, title: String, columns: String): Int {
        context.drawText("§l$title", x, y + 2, Theme.TEXT)
        if (columns.isNotEmpty()) context.drawText(columns, x + w - textWidth(columns) - 4, y + 2)
        context.fill(x, y + 13, x + w, y + 14, Theme.BORDER_STRONG)
        return y + 17
    }

    private fun purchaseRow(context: GuiGraphicsExtractor, project: Project, purchase: CraftHelper.Purchase, x: Int, y: Int, w: Int): Int {
        val key = "buy:${purchase.id}"
        val done = key in project.done
        val have = CraftHelper.inInventory(purchase.id)
        val toBuy = CraftHelper.toBuy(purchase)
        rowBackground(context, x, y, w, done)
        // The whole row opens the item in the market; the checkbox and the Craft button, drawn after, keep their clicks
        val market = if (com.kai.data.ItemPriceApi.bazaarId(purchase.id) != null) "bazaar" else "auction house"
        val price = if (ironman) "" else purchase.unit?.let { "\n§7Price: §6${ItemPriceTooltip.coins(it)} §7each" } ?: "\n§cNo price known"
        // Right-click: undo the Craft Materials it came from (its crafted ingredient goes back to being bought)
        val tip = "§7Click: open it in the $market§7, copying §f${toBuy.addSeparators()}$price" +
            "\n§7Right-click: undo the Craft Materials it came from"
        addHit(x, y, w, ROW_H - 2, tip, rightAction = { undoMaterialsOf(project, purchase.id) }) {
            CraftHelper.openMarket(purchase.id, toBuy)
        }
        checkbox(context, project, key, x + 3, y + 3)
        context.fakeItem(IconCatalog.iconStack(purchase.id), x + 17, y + 1)

        // Columns on the right: need, in inventory, to buy, cost
        val cost = purchase.unit?.let { ItemPriceTooltip.coins(it * toBuy) } ?: "§c?"
        val cols = listOf(
            "§7${purchase.need.addSeparators()}",
            if (have > 0) "§a${have.addSeparators()}" else "§8-",
            if (toBuy == 0L) "§a✔" else "§f${toBuy.addSeparators()}",
            if (ironman) "" else "§6$cost",
        )
        var cx = x + w - 4
        for (i in cols.indices.reversed()) {
            context.drawText(cols[i], cx - textWidth(cols[i]), y + 5)
            cx -= COLUMNS[i].second
        }
        // Switch to crafting it, when it has a recipe
        var nameRight = cx - 4
        // The buttons only show on the hovered row, so the names have room
        val rowHovered = y >= clipTop && y + ROW_H <= clipBottom && isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, w, ROW_H - 1)
        if (purchase.craftable && rowHovered) {
            // Craft Materials: craft it, with its own materials one level down (bought until you go further)
            val more = "Craft Materials"
            val mw = textWidth(more) + 8
            nameRight -= mw + 4
            button(context, nameRight + 4, y + 2, mw, 14, more, tooltip = "§7Craft it: its materials go to the shopping list\n§8Right-click it in \"Crafts, in order\" to undo") {
                if (CraftHelper.needsChoice(project, purchase.id)) choosing = purchase.id else craftMaterials(project, purchase.id)
            }
            val text = if (isForge(purchase.id)) "Forge" else "Craft"
            val bw = textWidth(text) + 8
            nameRight -= bw + 4
            button(context, nameRight + 4, y + 2, bw, 14, text, tooltip = recipeTip(purchase.id)) { openRecipe(purchase.id) }
        }
        val name = (if (done) "§8§m" else "§f") + CraftHelper.nameOf(purchase.id)
        context.drawText(fit(name, nameRight - x - 38), x + 37, y + 5)
        return y + ROW_H
    }

    private fun stepRow(context: GuiGraphicsExtractor, project: Project, step: CraftHelper.Step, x: Int, y: Int, w: Int): Int {
        val key = "craft:${step.id}"
        val done = key in project.done
        // Covered by the inventory: nothing to craft, shown like a done row
        rowBackground(context, x, y, w, done || (!step.root && step.crafts <= 0))
        // Right-click puts a crafted ingredient back on the shopping list
        if (!step.root) {
            addHit(x, y, w, ROW_H - 2, "§7Right-click: buy it instead (one level less)", rightAction = {
                project.choices[step.id] = false
                CraftHelper.save()
            }) {}
        }
        checkbox(context, project, key, x + 3, y + 3)
        context.fakeItem(IconCatalog.iconStack(step.id), x + 17, y + 1)
        val where = if (step.forge) "§bForge §7${duration(step.seconds.toLong())}" else "§7Crafting table"
        // With some in the inventory: how many are needed, how many you have, and the crafts for the rest, so it adds up
        val inInv = com.kai.utils.Lang.tr("in inv")
        val right = when {
            step.root || step.have <= 0 -> "§7x${step.crafts.addSeparators()} §8→ §f${step.made.addSeparators()}"
            step.crafts <= 0 -> "§7Need §f${step.need.addSeparators()} §8· §a✔ ${step.have.addSeparators()} $inInv"
            else -> "§7Need §f${step.need.addSeparators()} §8· §a${step.have.addSeparators()} $inInv §8· " +
                "§7x${step.crafts.addSeparators()} §8→ §f${step.made.addSeparators()}"
        } + "   $where"
        context.drawText(right, x + w - 4 - textWidth(right), y + 5)
        var nameRight = x + w - 8 - textWidth(right)
        if (!step.root) {
            val text = "Buy"
            val bw = textWidth(text) + 8
            nameRight -= bw + 4
            button(context, nameRight + 4, y + 2, bw, 14, text, tooltip = "§7Buy it instead of crafting it §8(or right-click the row)") {
                project.choices[step.id] = false
                CraftHelper.save()
            }
        }
        run {
            val text = if (step.forge) "Forge" else "Craft"
            val bw = textWidth(text) + 8
            nameRight -= bw + 4
            button(context, nameRight + 4, y + 2, bw, 14, text, tooltip = recipeTip(step.id)) { openRecipe(step.id) }
        }
        recipeLabel(project, step.id)?.let { text ->
            val bw = textWidth(text) + 8
            nameRight -= bw + 4
            button(context, nameRight + 4, y + 2, bw, 14, text, tooltip = "§7Pick another of its recipes") { choosing = step.id }
        }
        val name = (if (done) "§8§m" else "§f") + CraftHelper.nameOf(step.id) + rarityOf(project, step.id)
        context.drawText(fit(name, nameRight - x - 38), x + 37, y + 5)
        return y + ROW_H
    }

    private fun rowBackground(context: GuiGraphicsExtractor, x: Int, y: Int, w: Int, done: Boolean) {
        val hovered = y >= clipTop && y + ROW_H <= clipBottom && isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, w, ROW_H - 1)
        val color = when {
            done -> Theme.withAlpha(Theme.SUCCESS, 25)
            hovered -> Theme.SURFACE_HOVER
            else -> Theme.SURFACE
        }
        context.roundedRect(x, y, w, ROW_H - 2, 3, color)
    }

    private fun checkbox(context: GuiGraphicsExtractor, project: Project, key: String, x: Int, y: Int) {
        val done = key in project.done
        context.roundedRect(x, y, 11, 11, 2, if (done) Theme.SUCCESS else Theme.CONTROL_OFF)
        if (done) context.drawText("✔", x + 2, y + 2, 0xFFFFFFFF.toInt())
        addHit(x - 2, y - 2, 15, 15, null) {
            if (!project.done.remove(key)) project.done += key
            CraftHelper.save()
        }
    }

    // ---------------------------------------------------------------- widgets

    private fun button(
        context: GuiGraphicsExtractor,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        label: String,
        selected: Boolean = false,
        tooltip: String? = null,
        action: () -> Unit,
    ) {
        val visible = y >= clipTop && y + h <= clipBottom
        val hovered = visible && isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, w, h)
        val color = when {
            selected -> Theme.accent
            hovered -> Theme.SURFACE_HOVER
            else -> Theme.CONTROL_OFF
        }
        context.roundedRect(x, y, w, h, 3, color)
        context.drawText(label, x + (w - textWidth(label)) / 2, y + (h - 8) / 2, 0xFFFFFFFF.toInt())
        addHit(x, y, w, h, tooltip, action = action)
    }

    private fun addHit(x: Int, y: Int, w: Int, h: Int, tooltip: String?, rightAction: (() -> Unit)? = null, action: () -> Unit) {
        if (y < clipTop || y + h > clipBottom) return
        hits += Hit(x, y, w, h, tooltip, rightAction, action)
    }

    private fun isForge(id: String) =
        (CraftHelper.current?.let { CraftHelper.recipeFor(it, id) } ?: com.kai.data.CraftRecipes.recipes[id])?.forge == true

    /** " (Legendary)" after the name of an item whose rarity depends on the recipe picked for it, else "". */
    private fun rarityOf(project: Project, id: String): String =
        CraftHelper.recipeFor(project, id)?.label?.let { " ${rarityColor(it)}($it)" } ?: ""

    private fun rarityColor(rarity: String) = when (rarity.uppercase()) {
        "UNCOMMON" -> "§a"
        "RARE" -> "§9"
        "EPIC" -> "§5"
        "LEGENDARY" -> "§6"
        "MYTHIC" -> "§d"
        else -> "§f"
    }

    /** "Recipe 2/3" for an item with more than one recipe ("Recipe ?/3" until one is picked), else null. */
    private fun recipeLabel(project: Project, id: String): String? {
        val count = CraftHelper.recipesOf(id).size
        if (count <= 1) return null
        val picked = project.recipeChoice[id]?.takeIf { it in 0 until count }
        // Rarities show the one picked
        picked?.let { CraftHelper.recipesOf(id)[it].label }?.let { return "$it ▾" }
        return "Recipe ${picked?.plus(1) ?: "?"}/$count"
    }

    /** Uses recipe [index] of [id]; an ingredient picked this way is crafted, one level down. */
    private fun pickRecipe(project: Project, id: String, index: Int) {
        project.recipeChoice[id] = index
        choosing = null
        if (id != project.item) craftMaterials(project, id) else CraftHelper.save()
    }

    /** The recipe picker, over the window: every recipe of the item with its materials; a click picks one. */
    private fun drawChooser(context: GuiGraphicsExtractor, project: Project) {
        val id = choosing ?: return
        val list = CraftHelper.recipesOf(id)
        if (list.size <= 1) {
            choosing = null
            return
        }
        modalStart = hits.size
        context.fill(winX, winY, winX + winW, winY + winH, Theme.withAlpha(0xFF05060A.toInt(), 170))
        // Takes every click outside the picker, so nothing under it is clicked
        hits += Hit(winX, winY, winW, winH, null) {}
        val cardH = 22
        val boxW = min(winW - 40, 460)
        val boxH = 34 + list.size * (cardH + 4) + 6
        val bx = winX + (winW - boxW) / 2
        val by = winY + max(8, (winH - boxH) / 2)
        context.shadow(bx, by, boxW, boxH, 6, 80)
        context.roundedRect(bx, by, boxW, boxH, 6, Theme.WINDOW)
        context.roundedOutline(bx, by, boxW, boxH, 6, Theme.BORDER_STRONG)
        context.fakeItem(IconCatalog.iconStack(id), bx + 8, by + 6)
        context.drawText(fit("§lPick a recipe: §f${CraftHelper.fullName(id)}", boxW - 60), bx + 28, by + 10)
        // The item itself can't go on without a recipe: Escape closes the window then
        val required = id == project.item && CraftHelper.needsChoice(project, id)
        if (!required) button(context, bx + boxW - 22, by + 6, 16, 14, "x") { choosing = null }
        var y = by + 30
        val picked = project.recipeChoice[id]
        list.forEachIndexed { index, recipe ->
            val hovered = isInside(mouseX.toDouble(), mouseY.toDouble(), bx + 6, y, boxW - 12, cardH)
            val color = when {
                picked == index -> Theme.withAlpha(Theme.accent, 70)
                hovered -> Theme.SURFACE_HOVER
                else -> Theme.SURFACE
            }
            context.roundedRect(bx + 6, y, boxW - 12, cardH, 4, color)
            val where = (recipe.label?.let { "${rarityColor(it)}$it §8· " } ?: "") +
                if (recipe.forge) "§bForge §7${duration(recipe.seconds.toLong())}" else "§7Crafting table"
            val made = "§8→ §f${recipe.output}"
            context.drawText(where, bx + 12, y + 7)
            var ix = bx + 12 + max(92, textWidth(where) + 8)
            val right = bx + boxW - 16 - textWidth(made)
            for ((input, amount) in recipe.inputs) {
                val count = if (amount == Math.floor(amount)) amount.toLong().toString() else amount.toString()
                val w = 18 + textWidth("§7x$count") + 6
                if (ix + w > right - 4) {
                    context.drawText("§8…", ix, y + 7)
                    break
                }
                context.fakeItem(IconCatalog.iconStack(input), ix, y + 3)
                context.drawText("§7x$count", ix + 18, y + 7)
                ix += w
            }
            context.drawText(made, right, y + 7)
            val tip = buildString {
                append("§7Recipe ${index + 1}: ")
                append(if (recipe.forge) "Forge" else "Crafting table")
                for ((input, amount) in recipe.inputs) append("\n§7- §f${CraftHelper.nameOf(input)} §7x${amount.toLong()}")
                append("\n§eClick to use it")
            }
            hits += Hit(bx + 6, y, boxW - 12, cardH, tip) { pickRecipe(project, id, index) }
            y += cardH + 4
        }
    }

    private fun activeHits(): List<Hit> = if (modalStart >= 0) hits.subList(modalStart, hits.size) else hits

    private fun recipeTip(id: String) =
        if (isForge(id)) "§7Made in the Forge: warp there §8(/warp forge)" else "§7Open its recipe in game §8(/viewrecipe $id)"

    /**
     * Closes the window and opens the crafting menu of the item's recipe in game, or warps to the Forge for a Forge
     * recipe, which /viewrecipe does not open ("Invalid recipe").
     */
    private fun openRecipe(id: String) {
        searchBar.close(this)
        textInput.update(this, false)
        com.kai.utils.compat.McCompat.setScreen(null)
        com.kai.utils.ChatUtils.sendMessageToServer(if (isForge(id)) "/warp forge" else "/viewrecipe $id")
    }

    /** Crafts [id] instead of buying it, one level at a time: its materials are bought until you craft them too. */
    /**
     * The step back from a material on the shopping list: the crafts you chose to make (Craft Materials) that use it go
     * back to being bought, like right-clicking them in "Crafts, in order". The materials of the item itself have none.
     */
    private fun undoMaterialsOf(project: Project, material: String) {
        val plan = CraftHelper.plan(project) ?: return
        val parents = plan.steps.filter { step ->
            !step.root && project.choices[step.id] == true &&
                CraftHelper.recipeFor(project, step.id)?.inputs?.containsKey(material) == true
        }
        if (parents.isEmpty()) return
        parents.forEach { project.choices[it.id] = false }
        CraftHelper.save()
    }

    private fun craftMaterials(project: Project, id: String) {
        project.choices[id] = true
        com.kai.data.CraftRecipes.recipes[id]?.inputs?.keys?.forEach { project.choices.putIfAbsent(it, false) }
        CraftHelper.save()
    }

    private fun drawTooltip(context: GuiGraphicsExtractor) {
        resultsBox?.let { (bx, by, bw, bh) -> if (isInside(mouseX.toDouble(), mouseY.toDouble(), bx, by, bw, bh)) return }
        val tip = activeHits().lastOrNull { it.tooltip != null && isInside(mouseX.toDouble(), mouseY.toDouble(), it.x, it.y, it.w, it.h) }?.tooltip ?: return
        val lines = tip.split('\n')
        val tipW = lines.maxOf { textWidth(it) } + 8
        val tipH = lines.size * 10 + 6
        val tx = (mouseX + 10).coerceAtMost(width - tipW - 2)
        val ty = (mouseY + 10).coerceAtMost(height - tipH - 2)
        context.roundedRect(tx, ty, tipW, tipH, 3, Theme.WINDOW)
        context.roundedOutline(tx, ty, tipW, tipH, 3, Theme.BORDER_STRONG)
        lines.forEachIndexed { i, line -> context.drawText(line, tx + 4, ty + 4 + i * 10) }
    }

    private fun fit(text: String, maxWidth: Int): String {
        if (textWidth(text) <= maxWidth) return text
        var cut = text
        while (cut.isNotEmpty() && textWidth("$cut…") > maxWidth) cut = cut.dropLast(1)
        return "$cut…"
    }

    private fun duration(seconds: Long): String {
        val h = seconds / 3600
        val m = seconds % 3600 / 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${max(1, m)}m"
        }
    }

    private fun changeCrafts(project: Project, by: Int) {
        project.crafts = (project.crafts + by).coerceIn(1, CraftHelper.MAX_CRAFTS)
        editing = false
        CraftHelper.save()
    }

    private fun finishTyping() {
        val project = CraftHelper.current
        evaluate(typed)?.let { value ->
            if (project != null) {
                project.crafts = Math.round(value).coerceIn(1L, CraftHelper.MAX_CRAFTS.toLong()).toInt()
                CraftHelper.save()
            }
        }
        editing = false
    }

    /**
     * The number in the crafts box: a plain number or a formula with + - * / (x also multiplies), brackets and k/m
     * suffixes. Null when it does not make sense.
     */
    private fun evaluate(text: String): Double? {
        val input = text.lowercase().replace(" ", "").replace(",", "")
        if (input.isEmpty()) return null
        var pos = 0
        lateinit var sum: () -> Double?
        fun number(): Double? {
            if (pos < input.length && input[pos] == '(') {
                pos++
                val value = sum() ?: return null
                if (pos >= input.length || input[pos] != ')') return null
                pos++
                return value
            }
            if (pos < input.length && input[pos] == '-') {
                pos++
                return number()?.let { -it }
            }
            val start = pos
            while (pos < input.length && (input[pos].isDigit() || input[pos] == '.')) pos++
            var value = input.substring(start, pos).toDoubleOrNull() ?: return null
            if (pos < input.length && input[pos] == 'k') {
                value *= 1_000
                pos++
            } else if (pos < input.length && input[pos] == 'm') {
                value *= 1_000_000
                pos++
            }
            return value
        }
        fun product(): Double? {
            var value = number() ?: return null
            while (pos < input.length && input[pos] in "*x/") {
                val op = input[pos++]
                val next = number() ?: return null
                value = if (op == '/') {
                    if (next == 0.0) return null
                    value / next
                } else {
                    value * next
                }
            }
            return value
        }
        sum = {
            var value = product()
            while (value != null && pos < input.length && input[pos] in "+-") {
                val op = input[pos++]
                val next = product()
                value = if (next == null) null else if (op == '+') value + next else value - next
            }
            value
        }
        val result = sum() ?: return null
        return if (pos == input.length && result.isFinite()) result else null
    }

    // ---------------------------------------------------------------- input

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            val right = activeHits().lastOrNull { it.rightAction != null && isInside(event.x(), event.y(), it.x, it.y, it.w, it.h) }
            right?.rightAction?.invoke()
            return true
        }
        val hit = activeHits().lastOrNull { it.action != null && isInside(event.x(), event.y(), it.x, it.y, it.w, it.h) }
        // A saved craft can be dragged to another place (not by its delete cross, nor under the search results)
        if (modalStart < 0 && resultsBox == null) {
            val rowX = winX + 10
            val rowW = LEFT_W - 20
            draggedProject = projectRows.firstOrNull { (_, rowY) ->
                isInside(event.x(), event.y(), rowX, rowY, rowW - 18, 18)
            }?.first
            dragFromY = event.y()
            dragging = false
        }
        if (modalStart >= 0) {
            hit?.action?.invoke()
            return true
        }
        // The search bar focuses itself; a click anywhere else closes its results (after a result is picked)
        if (searchBar.mouseClicked(event.x(), event.y())) {
            if (editing) finishTyping()
            return true
        }
        if (editing && hit?.tooltip?.contains("type the number") != true) finishTyping()
        if (hit != null) {
            hit.action?.invoke()
            return true
        }
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseDragged(event: MouseButtonEvent, dragX: Double, dragY: Double): Boolean {
        if (draggedProject != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (!dragging && kotlin.math.abs(event.y() - dragFromY) > 3) dragging = true
            return true
        }
        return super.mouseDragged(event, dragX, dragY)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        if (draggedProject != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (dragging) dropProject()
            draggedProject = null
            dragging = false
            return true
        }
        return super.mouseReleased(event)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (choosing == null && variantPick == null) scrollTarget = (scrollTarget - scrollY * 30).coerceIn(0.0, maxScroll.toDouble())
        return true
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (variantPick != null && event.key() == InputConstants.KEY_ESCAPE) {
            closeVariants()
            return true
        }
        // Escape closes the recipe picker (or the window, when the item itself still needs a recipe)
        val picking = choosing
        if (picking != null && event.key() == InputConstants.KEY_ESCAPE) {
            val project = CraftHelper.current
            if (project == null || picking != project.item || !CraftHelper.needsChoice(project, picking)) {
                choosing = null
                return true
            }
        }
        if (searchBar.focused) {
            when (event.key()) {
                InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                    CraftHelper.search(searchBar.text, 1).firstOrNull()?.let { pick(it.first) }
                    return true
                }
                InputConstants.KEY_ESCAPE -> {
                    searchBar.focused = false
                    return true
                }
            }
            return searchBar.keyPressed(event) || true
        }
        if (editing) {
            when (event.key()) {
                InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> finishTyping()
                InputConstants.KEY_ESCAPE -> editing = false
                InputConstants.KEY_BACKSPACE -> typed = typed.dropLast(1)
            }
            return true
        }
        return super.keyPressed(event)
    }

    override fun charTyped(event: CharacterEvent): Boolean {
        // Typing anywhere searches
        if (!editing && !searchBar.focused && event.isAllowedChatCharacter && event.codepointAsString().isNotBlank()) searchBar.focused = true
        if (searchBar.focused) return searchBar.charTyped(event)
        if (!editing) return super.charTyped(event)
        val text = event.codepointAsString()
        if (text.all { it.isDigit() || it in "+-*/xX().,kKmM " } && typed.length < 24) typed += text
        return true
    }

    override fun isPauseScreen(): Boolean = false

    /** Escape goes back to where it was opened from (the config, or the game). */
    override fun onClose() {
        searchBar.close(this)
        textInput.update(this, false)
        com.kai.utils.compat.McCompat.setScreen(parent)
    }

    private companion object {
        const val LEFT_W = 150
        const val ROW_H = 19
        const val RESULT_H = 18
        const val MAX_RESULTS = 10
        /** Shopping list columns, right to left from the edge: label and width. */
        val COLUMNS = listOf("§7Need" to 50, "§7In inv" to 50, "§fTo buy" to 52, "§6Cost" to 56)
    }
}
