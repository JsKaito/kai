package com.kai.features.qol.warpmenu

import com.kai.Kai
import com.kai.config.ConfigManager
import com.kai.ui.AnimatedFloat
import com.kai.ui.Render2D.drawCenteredText
import com.kai.ui.Render2D.drawText
import com.kai.ui.Render2D.isInside
import com.kai.ui.Render2D.roundedOutline
import com.kai.ui.Render2D.roundedRect
import com.kai.ui.Render2D.textWidth
import com.kai.ui.Theme
import com.kai.ui.anim.SmoothImage
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.compat.McCompat
import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.network.chat.Component
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack


/**
 * The Rift's map, shown in place of Porhtal's menu (the eyes of the Broken Cage, in Wyld Woods) when the 3D Warp Menu
 * is on: the wiki's render of the whole Rift with a portal on each eye's destination, like the warp map. Porhtal's
 * menu stays open behind it: clicking a portal clicks that eye's item in it. Eyes not calmed yet are gray.
 */
class RiftMapScreen(private val menu: AbstractContainerScreen<*>) : Screen(Component.literal("Porhtal")) {
    /** A destination: its name, words that find its item in Porhtal's menu, its slot there if no item matches, and where its portal goes on the render (shares of its width and height). */
    private class Destination(val name: String, val keys: List<String>, val slot: Int, val x: Float, val y: Float)

    private class Portal(val destination: Destination, val x: Float, val y: Float, val size: Float, val slot: Int?, val locked: Boolean) {
        val height get() = size * WarpMenuScreen.PORTAL.height / WarpMenuScreen.PORTAL.width
        fun contains(mx: Double, my: Double) = mx >= x - size / 2 && mx <= x + size / 2 && my >= y - height / 2 && my <= y + height / 2
    }

    private val opening = AnimatedFloat(0f, speed = 10f)
    private val hovers = destinations.associateWith { AnimatedFloat(0f, speed = 14f) }
    private var portals = listOf<Portal>()
    private var buttons = listOf<Pair<IntArray, () -> Unit>>()

    /** Each eye's slot and whether it is locked, as last read from the menu. */
    private val known = HashMap<Destination, Pair<Int, Boolean>>()

    /** A portal was clicked: the menu is not read again (the clicked item leaves its slot for a moment). */
    private var clicked = false

    override fun isPauseScreen(): Boolean = false

    /** Closing the map closes Porhtal's menu too. */
    override fun onClose() {
        val player = Minecraft.getInstance().player
        if (player != null) player.closeContainer() else McCompat.setScreen(null)
    }

    override fun extractBackground(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractBackground(context, mouseX, mouseY, partialTick)
        WarpMenuScreen.drawSpace(context, width, height, opening.update(1f))
    }

    override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(context, mouseX, mouseY, partialTick)
        val image = RENDER ?: return
        // The Rift fills most of the screen, a little under the middle
        val w = width * MAP_WIDTH
        val h = w * image.height / image.width
        val x = (width - w) / 2
        val y = (height - h) / 2 + height * DOWN
        image.draw(context, x, y, w, h)

        val size = width * WarpIslands.PORTAL_WIDTH
        // The places were set for the bottom of the portal: its middle is half a portal higher
        val half = size * WarpMenuScreen.PORTAL.height / WarpMenuScreen.PORTAL.width / 2
        portals = destinations.map { d ->
            val found = if (clicked) null else slotOf(d)
            if (found != null) known[d] = found to locked(menu.menu.slots[found].item)
            val state = known[d]
            Portal(d, x + d.x * w, y + d.y * h - half, size, state?.first, state?.second ?: true)
        }
        val hovered = portals.lastOrNull { it.contains(mouseX.toDouble(), mouseY.toDouble()) }
        for (portal in portals) {
            val grow = 1 + HOVER_GROWTH * hovers.getValue(portal.destination).update(if (portal === hovered) 1f else 0f)
            val pw = portal.size * grow
            val ph = pw * WarpMenuScreen.PORTAL.height / WarpMenuScreen.PORTAL.width
            WarpMenuScreen.drawPortalSprite(context, portal.locked, portal.x, portal.y, pw, ph, portal.size * (1 + HOVER_GROWTH), portal.destination.name.hashCode())
            // The name under the portal, growing with it
            val pose = context.pose()
            pose.pushMatrix()
            pose.translate(portal.x, portal.y + ph / 2 + 2)
            pose.scale(grow, grow)
            val name = if (portal.locked) "§7${portal.destination.name} §c(locked)" else "§f${portal.destination.name}"
            context.drawCenteredText(name, 0, 0, Theme.TEXT, shadow = true)
            pose.popMatrix()
        }
        drawButtons(context, mouseX, mouseY)
    }

    private fun drawButtons(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val list = mutableListOf<Pair<IntArray, () -> Unit>>()
        val gridW = width / WarpIslands.GRID_COLUMNS.toFloat()
        val gridH = height / WarpIslands.GRID_ROWS.toFloat()
        fun button(label: String, row: Int, action: () -> Unit) {
            val w = textWidth(label) + 12
            val r = intArrayOf((width - w - 6).coerceAtMost((60 * gridW).toInt()), (row * gridH).toInt(), w, 14)
            val over = isInside(mouseX.toDouble(), mouseY.toDouble(), r[0], r[1], r[2], r[3])
            context.roundedRect(r[0], r[1], r[2], r[3], 5, if (over) Theme.SURFACE_HOVER else Theme.SURFACE)
            context.roundedOutline(r[0], r[1], r[2], r[3], 5, Theme.BORDER_STRONG)
            context.drawText(label, r[0] + 6, r[1] + 3, if (over) Theme.TEXT else Theme.TEXT_MUTED, shadow = true)
            list += r to action
        }
        // Porhtal's own menu is still open behind the map
        button("Porhtal menu", 1) { McCompat.setScreen(menu) }
        button("⚙ Settings", 3) { ConfigManager.openConfigGui("3D Warp Menu") }
        buttons = list
    }

    /** A left click (through [com.kai.ui.ScreenMouse], see [WarpMenu]). True when it hit something. */
    fun click(mx: Double, my: Double): Boolean {
        buttons.firstOrNull { (r, _) -> isInside(mx, my, r[0], r[1], r[2], r[3]) }?.let {
            it.second()
            return true
        }
        val portal = portals.lastOrNull { it.contains(mx, my) } ?: return false
        val slot = portal.slot ?: return true
        val player = Minecraft.getInstance().player ?: return true
        // Hypixel answers by teleporting and closing the menu, which closes the map too
        clicked = true
        Minecraft.getInstance().gameMode?.handleContainerInput(menu.menu.containerId, slot, 0, ContainerInput.PICKUP, player)
        return true
    }

    /** The slot of [d]'s item in Porhtal's menu: found by its name, or its usual slot. */
    private fun slotOf(d: Destination): Int? {
        val slots = menu.menu.slots
        val chest = (slots.size - 36).coerceAtLeast(0)
        for (i in 0 until chest) {
            val stack = slots[i].item
            if (stack.isEmpty) continue
            val text = (stack.getCleanName() + "\n" + stack.getCleanLore().joinToString("\n")).lowercase()
            if (d.keys.any { it in text }) return i
        }
        val stack = slots.getOrNull(d.slot)?.item ?: return null
        if (d.slot >= chest || stack.isEmpty || itemId(stack).endsWith("glass_pane") || itemId(stack) == "barrier") return null
        return d.slot
    }

    private fun itemId(stack: ItemStack): String = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.item).path

    private fun locked(stack: ItemStack): Boolean {
        if (itemId(stack) == "gray_dye" || itemId(stack) == "barrier") return true
        val lore = stack.getCleanLore().joinToString("\n")
        if (clickLore.containsMatchIn(lore)) return false
        return lockedLore.containsMatchIn(lore)
    }

    companion object {
        /** How wide the render is, as a share of the screen, and how far under the middle it is moved. */
        private const val MAP_WIDTH = 0.74f
        private const val DOWN = 0.028f
        private const val HOVER_GROWTH = 0.3f

        private val clickLore = Regex("click to (warp|travel|teleport)", RegexOption.IGNORE_CASE)
        private val lockedLore = Regex("not unlocked|haven't unlocked|\\blocked\\b|calm (this|the) eye|requires", RegexOption.IGNORE_CASE)

        /** Porhtal's eyes: where each one takes you (its usual slot, as Fancy Warp Menu clicks them) and its place on the render. */
        private val destinations = listOf(
            Destination("Wizard Tower", listOf("wizard tower", "intruder"), 10, .529f, .272f),
            Destination("Lagoon Hut", listOf("lagoon hut", "gill-man", "gill man"), 11, .765f, .517f),
            Destination("Dreadfarm", listOf("dreadfarm", "baba yaga"), 12, .374f, .674f),
            Destination("Village Plaza", listOf("plaza", "bankster"), 13, .290f, .543f),
            Destination("Colosseum", listOf("colosseum", "gooey"), 14, .564f, .583f),
            Destination("Stillgore Château", listOf("stillgore", "prince"), 15, .193f, .243f),
            Destination("The Mountaintop", listOf("mountaintop", "7th sin"), 16, .367f, .156f),
        )

        /** The Hypixel SkyBlock Wiki's render of the whole Rift, loaded on first use. */
        private val RENDER: SmoothImage? by lazy {
            runCatching {
                RiftMapScreen::class.java.getResourceAsStream("/assets/kai/warpmenu/islands/the_rift_map.png")?.use { stream ->
                    NativeImage.read(stream).use { img ->
                        SmoothImage("rift_map", IntArray(img.width * img.height) { i -> img.getPixel(i % img.width, i / img.width) }, img.width, img.height)
                    }
                }
            }.onFailure { Kai.logger.warn("Could not load the Rift map", it) }.getOrNull()
        }
    }
}
