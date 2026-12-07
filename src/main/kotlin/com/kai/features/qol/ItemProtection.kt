package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.render.SlotForegroundEvent
import com.kai.config.ConfigManager
import com.kai.events.inventory.SlotClickEvent
import com.kai.events.minecraft.TickEvent
import com.kai.mixin.AbstractContainerScreenAccessor
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getFormattedName
import com.kai.utils.ItemUtils.getItemUuid
import com.kai.utils.SkyBlockUtils
import com.kai.utils.compat.McCompat
import com.mojang.blaze3d.platform.InputConstants
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.event.player.UseEntityCallback
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.decoration.ItemFrame
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack

/**
 * Like Skyblocker's item protection: the player marks items (by their SkyBlock unique id) with a key or /kaprotect.
 * Marked items show a gold rhombus on their slot and can't be dropped (drop key, or clicking outside the window), sold to an
 * NPC, salvaged, put in an auction or trade, or swapped into a dungeon chest, nor put into an item frame.
 */
@KaiModule
object ItemProtection {
    private val config get() = Kai.config.inventory.itemProtection

    private const val OUTSIDE_WINDOW = -999
    private const val STAR_COLOR = 0xFFFFB300.toInt()
    private const val BORDER_COLOR = 0xFF4A2E00.toInt()
    private const val LIGHT_COLOR = 0xFFFFE680.toInt()

    init {
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(
                LiteralArgumentBuilder.literal<FabricClientCommandSource>("kaprotect").executes {
                    Minecraft.getInstance().player?.let { player -> toggle(player.mainHandItem) }
                    1
                },
            )
        }
        UseEntityCallback.EVENT.register { player, level, hand, entity, _ ->
            val blocked = level.isClientSide && entity is ItemFrame && entity.item.isEmpty && isProtected(player.getItemInHand(hand))
            if (blocked) InteractionResult.FAIL else InteractionResult.PASS
        }
    }

    fun isProtected(stack: ItemStack?): Boolean {
        if (stack == null || stack.isEmpty || !config.enabled || !SkyBlockUtils.inSkyBlock) return false
        val uuid = stack.getItemUuid() ?: return false
        return uuid in config.protectedItems
    }

    /** Called by the drop mixin: true cancels dropping the held item with the drop key. */
    @JvmStatic
    fun blocksDrop(stack: ItemStack): Boolean = isProtected(stack)

    private fun toggle(stack: ItemStack) {
        if (!SkyBlockUtils.inSkyBlock) {
            ChatUtils.chat("§cItems can only be protected in SkyBlock.")
            return
        }
        val uuid = stack.takeIf { !it.isEmpty }?.getItemUuid()
        if (uuid == null) {
            ChatUtils.chat("§cThis item can't be protected: it has no unique id.")
            return
        }
        val added = config.protectedItems.add(uuid)
        if (!added) config.protectedItems.remove(uuid)
        ConfigManager.saveConfig()
        val name = stack.getFormattedName()
        ChatUtils.chat(if (added) "§aProtected $name§a." else "§eRemoved the protection of $name§e.")
    }

    // ---------------------------------------------------------------- key

    private var wasDown = false

    @HandleEvent
    fun onTick(event: TickEvent) {
        val player = Minecraft.getInstance().player ?: return
        val key = config.key
        val down = key > 0 && config.enabled && isDown(key)
        val pressed = down && !wasDown
        wasDown = down
        if (!pressed) return
        val screen = McCompat.currentScreen()
        when {
            screen == null -> toggle(player.mainHandItem)
            screen is ChatScreen || screen.focused is EditBox -> return
            screen is AbstractContainerScreen<*> -> {
                val slot = (screen as AbstractContainerScreenAccessor).`kai$getHoveredSlot`() ?: return
                // Only your own items: your inventory, or your storage
                if (slot.container == player.inventory || isPersonalStorage(screen.title.string)) toggle(slot.item)
            }
        }
    }

    private fun isDown(key: Int): Boolean {
        //? if >=26.3 {
        return InputConstants.isKeyDown(key)
        //?} else {
        /*return InputConstants.isKeyDown(Minecraft.getInstance().window, key)
        *///?}
    }

    // ---------------------------------------------------------------- clicks

    @HandleEvent
    fun onSlotClick(event: SlotClickEvent) {
        if (!config.enabled || !SkyBlockUtils.inSkyBlock) return
        // Picked up and clicked outside the window: that drops it
        if (event.slotId == OUTSIDE_WINDOW && isProtected(event.carried)) return event.cancel()
        val stack = event.item ?: return
        if (!isProtected(stack)) return
        val screen = McCompat.currentScreen() as? AbstractContainerScreen<*> ?: return
        val title = screen.title.string
        val blocked = event.input == ContainerInput.THROW ||
            title == "Salvage Items" ||
            title.startsWith("You  ") ||
            title.endsWith("Auction House") || title == "Create Auction" || title == "Create BIN Auction" ||
            (SkyBlockUtils.currentIsland == "dungeon" && title == "Chest") ||
            isNpcSellMenu(screen.menu)
        if (blocked) event.cancel()
    }

    private fun isNpcSellMenu(menu: AbstractContainerMenu): Boolean = menu.slots.any { slot ->
        val stack = slot.item
        if (stack.isEmpty) return@any false
        val name = stack.hoverName.string
        name == "Sell Item" || name == "Sell Inventory" || stack.getCleanLore().any { "buyback" in it }
    }

    private fun isPersonalStorage(title: String): Boolean =
        title == "Storage" || title.startsWith("Storage (") ||
            title == "Rift Storage" || title.startsWith("Rift Storage (") ||
            title.startsWith("Ender Chest") || title.startsWith("Chest") || title.startsWith("Trapped Chest") ||
            ("Backpack" in title && "(Slot #" in title) ||
            listOf(
                "Medium Shelves", "Wood Chest", "Diamond Chest", "Emerald Chest", "Iron Chest", "Gold Chest", "Lapis Chest",
                "Redstone Chest", "Endstone Chest", "Skull Chest", "Weapon Rack", "Armor Stand",
            ).any { title.startsWith(it) } ||
            listOf("Stats & Equipment", "Equipment Sets", "Armor Sets", "Loadouts", "Pets").any { it in title }

    // ---------------------------------------------------------------- rhombus

    /** Drawn with the slot's item, so menus and tooltips stay on top of it. */
    @HandleEvent
    fun onSlotForeground(event: SlotForegroundEvent) {
        if (!config.enabled || !SkyBlockUtils.inSkyBlock || config.protectedItems.isEmpty()) return
        if (isProtected(event.slot.item)) drawStar(event.context, event.slot.x, event.slot.y)
    }

    /** Called by the hotbar mixin after each hotbar item is drawn. */
    @JvmStatic
    fun drawOnHotbar(context: GuiGraphicsExtractor, x: Int, y: Int, stack: ItemStack) {
        if (config.protectedItems.isNotEmpty() && isProtected(stack)) drawStar(context, x, y)
    }

    /** A small gold rhombus in the bottom right corner of the item, with a dark border and a light top. */
    private fun drawStar(context: GuiGraphicsExtractor, x: Int, y: Int) {
        val cx = x + 12
        val cy = y + 12
        diamond(context, cx, cy, 3, BORDER_COLOR)
        diamond(context, cx, cy, 2, STAR_COLOR)
        context.fill(cx - 1, cy - 1, cx + 1, cy, LIGHT_COLOR)
        context.fill(cx, cy - 2, cx + 1, cy - 1, LIGHT_COLOR)
    }

    /** A filled rhombus around [cx], [cy] reaching [radius] pixels to each side. */
    private fun diamond(context: GuiGraphicsExtractor, cx: Int, cy: Int, radius: Int, color: Int) {
        for (dy in -radius..radius) {
            val half = radius - kotlin.math.abs(dy)
            context.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color)
        }
    }
}
