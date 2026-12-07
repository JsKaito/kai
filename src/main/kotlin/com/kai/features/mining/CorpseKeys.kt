package com.kai.features.mining

import com.kai.api.event.HandleEvent
import com.kai.data.ProfileStorageData
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.ItemUtils.getInternalName
import net.minecraft.client.Minecraft

/**
 * How many corpse keys (Tungsten, Umber, Skeleton) you have, like SkyOcean counts them: in your inventory now, plus
 * what was seen last time in each Ender Chest page and backpack, and in your sacks ("Stored: 12" in a sack menu).
 */
@KaiModule
object CorpseKeys {
    private val keyIds = MineshaftData.keyOf.values.toSet()
    private val keyNames = mapOf("Tungsten Key" to "TUNGSTEN_KEY", "Umber Key" to "UMBER_KEY", "Skeleton Key" to "SKELETON_KEY")
    private val storedPattern = Regex("""Stored: ([\d,]+)""")

    private val saved get() = ProfileStorageData.profileSpecific?.corpseKeys

    /** Every key by item id, from all the places. */
    fun counts(): Map<String, Int> {
        val total = HashMap<String, Int>()
        val inventory = Minecraft.getInstance().player?.inventory
        if (inventory != null) {
            for (slot in 0 until 36) {
                val stack = inventory.getItem(slot)
                if (stack.isEmpty) continue
                val id = stack.getInternalName() ?: continue
                if (id in keyIds) total.merge(id, stack.count, Int::plus)
            }
        }
        saved?.values?.forEach { place -> place.forEach { (id, n) -> total.merge(id, n, Int::plus) } }
        return total
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onOpen(event: InventoryOpenEvent) = read(event)

    @HandleEvent(onlyOnSkyblock = true)
    fun onUpdate(event: InventoryUpdatedEvent) = read(event)

    private fun read(event: InventoryEvent) {
        val saved = saved ?: return
        val title = event.cleanInventoryName.trim()
        when {
            title.startsWith("Ender Chest") || title.contains("Backpack") -> {
                val here = HashMap<String, Int>()
                for (stack in event.items.values) {
                    val id = stack.getInternalName() ?: continue
                    if (id in keyIds) here.merge(id, stack.count, Int::plus)
                }
                if (here.isEmpty()) saved.remove(title) else saved[title] = here
            }
            title.contains("Sack") -> {
                for (stack in event.items.values) {
                    val id = keyNames[stack.getCleanName().trim()] ?: continue
                    val stored = stack.getCleanLore().firstNotNullOfOrNull { storedPattern.find(it) }?.groupValues?.get(1)
                        ?.replace(",", "")?.toIntOrNull() ?: continue
                    saved.getOrPut("Sacks") { HashMap() }[id] = stored
                }
            }
        }
    }
}
