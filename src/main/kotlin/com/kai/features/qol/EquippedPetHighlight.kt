package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.render.SlotBackgroundEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanLore
import net.minecraft.world.item.ItemStack
import java.util.WeakHashMap

/**
 * In the pets menu, the pet you have equipped is green behind it instead of its rarity color: it is the one that says
 * "Click to despawn!" (SkyHanni finds the current pet the same way). The menu is not checked by its title, only by
 * that line, so it works in any menu that lists your pets.
 */
@KaiModule
object EquippedPetHighlight {
    private val config get() = Kai.config.inventory.equippedPet

    private const val GREEN = 0xC070E070.toInt()

    /** Per item stack (by identity), so the lore is not read every frame. */
    private val cache = WeakHashMap<ItemStack, Boolean>()

    /** True for the slot of the equipped pet. The rarity background leaves it to this highlight. */
    fun isEquipped(event: SlotBackgroundEvent): Boolean {
        if (!config.enabled) return false
        val stack = event.slot.item
        if (stack.isEmpty || event.slot.index >= event.screen.menu.slots.size - 36) return false
        return cache.getOrPut(stack) { stack.getCleanLore().any { it.contains("Click to despawn", ignoreCase = true) } }
    }

    @HandleEvent
    fun onSlotBackground(event: SlotBackgroundEvent) {
        if (isEquipped(event)) event.highlight(GREEN)
    }
}
