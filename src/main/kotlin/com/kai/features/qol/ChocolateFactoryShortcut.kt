package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.config.ConfigManager
import com.kai.events.inventory.InventoryCloseEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.SlotClickEvent
import com.kai.events.inventory.ToolTipEvent
import com.kai.events.render.ReplaceItemEvent
import com.kai.mixin.AbstractContainerScreenAccessor
import com.kai.module.KaiModule
import com.kai.ui.IconCatalog
import com.kai.utils.ChatUtils
import com.kai.utils.SkyBlockUtils
import com.kai.utils.compat.McCompat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/**
 * Chocolate Factory shortcut, like SkyHanni's: in the SkyBlock Menu, an empty slot (the same one SkyHanni uses) shows
 * Hoppity's head; clicking it runs /chocolatefactory, Ctrl+Click opens this setting. Not on the islands where the
 * Chocolate Factory can not be opened (Rift, Kuudra, Dungeons, Mineshafts).
 */
@KaiModule
object ChocolateFactoryShortcut {
    private const val SLOT = 16
    private val blockedIslands = setOf("rift", "kuudra", "dungeon", "mineshaft")

    private var inMenu = false
    private var lastClick = 0L

    private val enabled: Boolean
        get() = Kai.config.qol.misc.chocolateFactoryShortcut && inMenu && SkyBlockUtils.currentIsland !in blockedIslands

    private val icon: ItemStack
        get() {
            val stack = IconCatalog.get("HOPPITY_NPC")?.stack?.copy() ?: ItemStack(Items.COOKIE)
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("§6Open Chocolate Factory"))
            return stack
        }

    @HandleEvent(onlyOnSkyblock = true)
    fun onOpen(event: InventoryOpenEvent) {
        inMenu = event.cleanInventoryName.trim() == "SkyBlock Menu"
    }

    @HandleEvent
    fun onClose(event: InventoryCloseEvent) {
        inMenu = false
    }

    /** The shortcut only goes on an empty slot or a glass pane, never over one of Hypixel's buttons. */
    private fun free(stack: ItemStack): Boolean =
        stack.isEmpty || BuiltInRegistries.ITEM.getKey(stack.item).path.endsWith("glass_pane")

    @HandleEvent(onlyOnSkyblock = true)
    fun onReplace(event: ReplaceItemEvent) {
        if (!enabled || event.slot.index != SLOT || event.slot.container is Inventory || !free(event.originalItem)) return
        event.replace(icon)
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onToolTip(event: ToolTipEvent) {
        if (!enabled) return
        val screen = McCompat.currentScreen() as? AbstractContainerScreen<*> ?: return
        val hovered = (screen as AbstractContainerScreenAccessor).`kai$getHoveredSlot`() ?: return
        if (hovered.index != SLOT || hovered.container is Inventory || !free(hovered.item)) return
        event.clear()
        event.addLine("§6Open Chocolate Factory")
        event.addLine("§8(From Kai)")
        event.addLine("")
        event.addLine("§7Click here to run")
        event.addLine("§e/chocolatefactory")
        event.addLine("")
        event.addLine("§7Ctrl+Click to open the setting")
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onClick(event: SlotClickEvent) {
        if (!enabled || event.slotId != SLOT) return
        val slot = event.slot ?: return
        if (slot.container is Inventory || !free(slot.item)) return
        event.cancel()
        val now = System.currentTimeMillis()
        if (now - lastClick < 2_000) return
        lastClick = now
        if (Minecraft.getInstance().hasControlDown()) {
            Minecraft.getInstance().execute { ConfigManager.openConfigGui("Chocolate Factory Shortcut") }
            return
        }
        ChatUtils.sendMessageToServer("/chocolatefactory")
    }
}
