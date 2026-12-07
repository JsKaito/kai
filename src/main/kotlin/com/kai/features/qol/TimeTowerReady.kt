package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.render.SlotBackgroundEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.StringUtils.removeColor
import net.minecraft.world.item.ItemStack
import java.util.WeakHashMap

/**
 * In the Chocolate Factory, the Time Tower turns green when it can be activated: it has a charge left and is not
 * running right now.
 */
@KaiModule
object TimeTowerReady {
    private val charges = Regex("""^Charges: (\d+)/\d+""")
    private const val GREEN = 0x9055FF55.toInt()

    /** Per item stack (by identity), so the lore is not read every frame. */
    private val cache = WeakHashMap<ItemStack, Boolean>()

    @HandleEvent(onlyOnSkyblock = true)
    fun onSlotBackground(event: SlotBackgroundEvent) {
        if (!Kai.config.qol.misc.timeTowerReady) return
        if (event.slot.container is net.minecraft.world.entity.player.Inventory) return
        if (!event.screen.title.string.removeColor().trim().startsWith("Chocolate Factory")) return
        val stack = event.slot.item
        if (stack.isEmpty) return
        if (cache.getOrPut(stack) { ready(stack) }) event.highlight(GREEN)
    }

    private fun ready(stack: ItemStack): Boolean {
        if (!stack.getCleanName().trim().startsWith("Time Tower")) return false
        val lore = stack.getCleanLore().map { it.trim() }
        // Running now: "Status: ACTIVE" (not "INACTIVE")
        if (lore.any { it.startsWith("Status:") && "ACTIVE" in it && "INACTIVE" !in it }) return false
        val left = lore.firstNotNullOfOrNull { charges.find(it)?.groupValues?.get(1)?.toIntOrNull() }
        return left != null && left > 0
    }
}
