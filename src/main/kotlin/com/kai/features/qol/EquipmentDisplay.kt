package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.inventory.InventoryEvent
import com.kai.mixin.AbstractContainerScreenAccessor
import com.kai.module.KaiModule
import com.kai.ui.ScreenMouse
import com.kai.utils.ChatUtils
import com.kai.utils.SkyBlockUtils
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.item.ItemStack

/**
 * Your SkyBlock equipment (necklace, cloak, belt and gloves) in a panel to the right of the inventory, after Skyblocker's
 * equipment slots (which sit inside the inventory) and SkyHanni's equipment data. There is no equipment in the player's
 * inventory: it is read from the equipment menu ([MENU]) every time it is opened, so /equipment has to be opened once
 * per game session.
 */
@KaiModule
object EquipmentDisplay {
    private val config get() = Kai.config.inventory.equipment

    /** "Your Equipment and Stats" (Hypixel's /equipment), or the older "Stats & Equipment". */
    private val MENU = Regex("Your Equipment and Stats|Stats & Equipment")

    private val equipment = Array(4) { ItemStack.EMPTY }
    private var loaded = false

    private const val SLOT = 18
    private const val GAP = 4
    private const val PADDING = 4

    @HandleEvent
    fun onInventoryOpen(event: InventoryOpenEvent) = read(event)

    @HandleEvent
    fun onInventoryUpdated(event: InventoryUpdatedEvent) = read(event)

    /** The equipment is the second column of the menu: four items, skipping the glass panes around. */
    private fun read(event: InventoryEvent) {
        if (!MENU.matches(event.cleanInventoryName)) return
        val column = event.items.entries
            .filter { it.key % 9 == 1 && !isFiller(it.value) }
            .sortedBy { it.key }
            .map { it.value }
        if (column.size < 4) return
        for (index in 0 until 4) {
            val stack = column[index]
            val name = stack.hoverName.string.trim().lowercase()
            equipment[index] = if (name.startsWith("empty") || name.startsWith("slot ")) ItemStack.EMPTY else stack
        }
        loaded = true
    }

    private fun isFiller(stack: ItemStack) = BuiltInRegistries.ITEM.getKey(stack.item).path.endsWith("glass_pane")

    private fun shown(screen: Screen) =
        screen is InventoryScreen && config.enabled && SkyBlockUtils.inSkyBlock && SkyBlockUtils.currentIsland != "rift"

    private fun panelX(screen: InventoryScreen): Int {
        val access = screen as AbstractContainerScreenAccessor
        return access.`kai$getLeftPos`() + access.`kai$getImageWidth`() + GAP
    }

    private fun panelY(screen: InventoryScreen): Int = (screen as AbstractContainerScreenAccessor).`kai$getTopPos`()

    private fun slotX(screen: InventoryScreen) = panelX(screen) + PADDING
    private fun slotY(screen: InventoryScreen, index: Int) = panelY(screen) + PADDING + index * SLOT

    init {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is InventoryScreen) return@register
            ScreenEvents.afterExtract(screen).register { _, context, mouseX, mouseY, _ ->
                if (shown(screen)) draw(screen, context, mouseX, mouseY)
            }
        }
        ScreenMouse.register(object : ScreenMouse.Handler {
            override fun onButton(screen: Screen, x: Double, y: Double, button: Int, pressed: Boolean): Boolean {
                if (screen !is InventoryScreen || !shown(screen) || button != 0) return false
                if (hovered(screen, x, y) == null) return false
                // Used on the press; the release is only swallowed
                if (pressed) ChatUtils.sendMessageToServer("/equipment")
                return true
            }
        })
    }

    private fun hovered(screen: InventoryScreen, x: Double, y: Double): Int? {
        val left = slotX(screen)
        if (x < left || x >= left + 16) return null
        return (0 until 4).firstOrNull { y >= slotY(screen, it) && y < slotY(screen, it) + 16 }
    }

    private fun draw(screen: InventoryScreen, context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val x = panelX(screen)
        val y = panelY(screen)
        val height = PADDING * 2 + SLOT * 4 - 2
        // A dark panel with a light edge, like the inventory's own
        context.fill(x, y, x + SLOT + PADDING * 2 - 2, y + height, 0xFF555555.toInt())
        context.fill(x + 1, y + 1, x + SLOT + PADDING * 2 - 3, y + height - 1, 0xFFC6C6C6.toInt())
        val hovered = hovered(screen, mouseX.toDouble(), mouseY.toDouble())
        for (index in 0 until 4) {
            val sx = slotX(screen)
            val sy = slotY(screen, index)
            context.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xFF373737.toInt())
            context.fill(sx, sy, sx + 16, sy + 16, if (hovered == index) 0xFF8B8B8B.toInt() else 0xFF8B8B8B.toInt() - 0x101010)
            val stack = equipment[index]
            if (!stack.isEmpty) context.item(stack, sx, sy)
        }
        if (hovered != null) {
            val stack = equipment[hovered]
            val font = Minecraft.getInstance().font
            if (!stack.isEmpty) {
                context.setTooltipForNextFrame(font, stack, mouseX, mouseY)
            } else if (!loaded) {
                context.setTooltipForNextFrame(font, net.minecraft.network.chat.Component.literal("Click to open /equipment"), mouseX, mouseY)
            }
        }
    }
}
