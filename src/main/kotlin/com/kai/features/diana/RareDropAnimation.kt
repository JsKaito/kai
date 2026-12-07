package com.kai.features.diana

import com.kai.api.event.HandleEvent
import com.kai.events.skyblock.ItemAddEvent
import com.kai.module.KaiModule
import com.kai.ui.anim.DropReveal
import com.kai.utils.SkyBlockUtils

/**
 * The best Diana drops are revealed in the middle of the screen (see [DropReveal]). Hypixel's drop messages don't
 * always name the item (books are just "Enchanted Book"), so the drop is found when it reaches the inventory.
 */
@KaiModule
object RareDropAnimation {
    /** A drop, the name shown for it and the color of its effects. */
    enum class Drop(val id: String, val displayName: String, val color: Int) {
        CHIMERA("ULTIMATE_CHIMERA;1", "§d§lChimera I", 0xE04FD6),
        MANTI_CORE("MANTI_CORE", "§6§lManti-core", 0xFFAA00),
        SHIMMERING_WOOL("SHIMMERING_WOOL", "§6§lShimmering Wool", 0xFFC94A),
        LOOTING("LOOTING_NEW;7", "§9§lLooting VII", 0x5577FF),
        MINOS_RELIC("MINOS_RELIC", "§5§lMinos Relic", 0xAA33DD),
        ;

        override fun toString() = displayName.replace(Regex("§."), "")
    }

    private val byId = Drop.entries.associateBy { it.id }

    @HandleEvent
    fun onItemAdd(event: ItemAddEvent) {
        val drop = byId[event.id] ?: return
        if (event.source != ItemAddEvent.Source.INVENTORY) return
        if (!SkyBlockUtils.inSkyBlock || SkyBlockUtils.currentIsland != HUB) return
        play(drop)
    }

    /** Plays the animation of [drop], also to try it out (Debug). */
    fun play(drop: Drop) = DropReveal.show(DropReveal.Drop(drop.id, drop.displayName, drop.color, null))

    private const val HUB = "hub"
}
