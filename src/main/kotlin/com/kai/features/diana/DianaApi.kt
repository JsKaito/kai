package com.kai.features.diana

import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.TickEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.SimpleTimeMark
import com.kai.utils.SkyBlockUtils
import net.minecraft.client.Minecraft

/** Whether the player is doing Diana: in the Hub with a spade, and what the spade in hand did lately. */
@KaiModule
object DianaApi {
    val SPADES = setOf("ANCESTRAL_SPADE", "ARCHAIC_SPADE", "DEIFIC_SPADE")

    /** When the item in the hand last changed: burrow particles only show while the spade is held. */
    var lastHeldItemChange = SimpleTimeMark.farPast()
        private set
    private var lastHeldItem: String? = null

    fun inHub() = SkyBlockUtils.inSkyBlock && SkyBlockUtils.currentIsland == "hub"

    /** In the Hub with a spade in the hotbar. */
    fun isDoingDiana(): Boolean {
        if (!inHub()) return false
        val inventory = Minecraft.getInstance().player?.inventory ?: return false
        return (0 until 9).any { inventory.getItem(it).getInternalName() in SPADES }
    }

    fun hasSpadeInHand(): Boolean = Minecraft.getInstance().player?.mainHandItem?.getInternalName() in SPADES

    @HandleEvent
    fun onTick(event: TickEvent) {
        val held = Minecraft.getInstance().player?.mainHandItem?.getInternalName()
        if (held != lastHeldItem) {
            lastHeldItem = held
            lastHeldItemChange = SimpleTimeMark.now()
        }
    }
}
