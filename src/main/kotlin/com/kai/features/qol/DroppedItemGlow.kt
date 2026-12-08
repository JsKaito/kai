package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.api.minecraft.GlowAccessor
import com.kai.events.minecraft.TickEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.ItemUtils.getFormattedName
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.SkyBlockUtils
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.Items

/**
 * Dropped items glow with the vanilla outline (like a Spectral Arrow), which follows the shape of the item, in the
 * color of their name (their rarity). The coins that pop out of mobs are left alone.
 */
@KaiModule
object DroppedItemGlow {
    private val enabled get() = Kai.config.qol.visual.droppedItemGlow && SkyBlockUtils.inSkyBlock

    /** The items glowing now, to turn it off when they are picked up or the option goes off. */
    private val glowing = HashSet<ItemEntity>()

    @HandleEvent
    fun onTick(event: TickEvent) {
        val level = Minecraft.getInstance().level
        if (!enabled || level == null) {
            clear()
            return
        }
        val now = HashSet<ItemEntity>()
        for (entity in level.entitiesForRendering()) {
            if (entity !is ItemEntity || entity.isRemoved) continue
            val stack = entity.item
            if (stack.isEmpty || isCoin(stack)) continue
            setGlow(entity, true, colorOf(stack))
            now += entity
        }
        for (old in glowing) if (old !in now) setGlow(old, false)
        glowing.clear()
        glowing += now
    }

    /** The coins mobs drop: named after coins, or a gold nugget that is no SkyBlock item. */
    private fun isCoin(stack: net.minecraft.world.item.ItemStack): Boolean {
        if (stack.getCleanName().contains("coin", ignoreCase = true)) return true
        return stack.getInternalName() == null && (stack.`is`(Items.GOLD_NUGGET) || stack.`is`(Items.SUNFLOWER))
    }

    /** The color of the item's name (its rarity in SkyBlock), white when it has none. */
    private fun colorOf(stack: net.minecraft.world.item.ItemStack): Int {
        val name = stack.getFormattedName()
        var i = 0
        while (i < name.length - 1) {
            if (name[i] == '§') colorOfCode(name[i + 1].lowercaseChar())?.let { return it }
            i++
        }
        return 0xFFFFFF
    }

    /** The chat colors (§0-§f), or null for formats like bold. */
    private fun colorOfCode(code: Char): Int? = when (code) {
        '0' -> 0x000000
        '1' -> 0x0000AA
        '2' -> 0x00AA00
        '3' -> 0x00AAAA
        '4' -> 0xAA0000
        '5' -> 0xAA00AA
        '6' -> 0xFFAA00
        '7' -> 0xAAAAAA
        '8' -> 0x555555
        '9' -> 0x5555FF
        'a' -> 0x55FF55
        'b' -> 0x55FFFF
        'c' -> 0xFF5555
        'd' -> 0xFF55FF
        'e' -> 0xFFFF55
        'f' -> 0xFFFFFF
        else -> null
    }

    private fun setGlow(entity: ItemEntity, on: Boolean, rgb: Int = 0xFFFFFF) {
        (entity as? GlowAccessor)?.`kai$setGlow`(on, rgb)
    }

    private fun clear() {
        if (glowing.isEmpty()) return
        glowing.forEach { setGlow(it, false) }
        glowing.clear()
    }
}
