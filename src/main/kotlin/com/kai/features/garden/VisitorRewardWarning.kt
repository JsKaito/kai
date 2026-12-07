package com.kai.features.garden

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.config.features.garden.VisitorReward
import com.kai.events.inventory.InventoryCloseEvent
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.inventory.SlotClickEvent
import com.kai.events.render.SlotBackgroundEvent
import com.kai.module.KaiModule
import com.kai.ui.TitleDisplay
import com.kai.ui.anim.CutsceneSound
import com.kai.utils.ChatUtils
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.SkyBlockUtils
import net.minecraft.client.Minecraft
import net.minecraft.sounds.SoundEvents

/**
 * Rare rewards of Garden visitors, after SkyHanni's Visitor Reward Warning. A visitor's menu has its offer on
 * "Accept Offer" (slot 29): the items it wants, then "Rewards:" and what it gives. When one of the rewards chosen in the
 * config is there, a chat message, a title and a sound say so, once per visitor, the Accept button is lit green and
 * "Refuse Offer" (slot 33) can't be clicked unless Ctrl is held.
 */
@KaiModule
object VisitorRewardWarning {
    private val config get() = Kai.config.garden.visitorRewards

    private const val ACCEPT_SLOT = 29
    private const val REFUSE_SLOT = 33

    /** The rare rewards of the visitor whose menu is open. */
    private var current: List<VisitorReward> = emptyList()

    /** Visitors already warned about (name + rewards), so reopening one doesn't warn again. */
    private val warned = HashSet<String>()

    @HandleEvent(onlyOnSkyblock = true)
    fun onOpen(event: InventoryOpenEvent) = read(event)

    @HandleEvent(onlyOnSkyblock = true)
    fun onUpdate(event: InventoryUpdatedEvent) = read(event)

    @HandleEvent
    fun onClose(event: InventoryCloseEvent) {
        current = emptyList()
    }

    private fun read(event: InventoryEvent) {
        if (!config.enabled || SkyBlockUtils.currentIsland != "garden") {
            current = emptyList()
            return
        }
        val offer = event.items[ACCEPT_SLOT]?.takeIf { it.getCleanName().trim() == "Accept Offer" }
        if (offer == null) {
            current = emptyList()
            return
        }
        current = VisitorRewardParser.rareRewards(offer.getCleanLore(), config.rewards)
        if (current.isEmpty()) return
        val visitor = event.cleanInventoryName.trim()
        if (!warned.add(visitor + current.joinToString { it.name })) return
        val names = current.joinToString("§7, ") { it.display }
        ChatUtils.chat("§e$visitor §7offers a rare reward: $names§7!")
        if (config.title) TitleDisplay.show("§6§lRARE REWARD", current.first().display, fadeInTicks = 0, stayTicks = 40, fadeOutTicks = 10)
        if (config.sound) CutsceneSound.play(SoundEvents.PLAYER_LEVELUP, 1f, 1.5f)
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onSlotBackground(event: SlotBackgroundEvent) {
        if (current.isEmpty() || event.slot.container is net.minecraft.world.entity.player.Inventory) return
        when (event.index) {
            ACCEPT_SLOT -> event.highlight(0x8855FF55.toInt())
            REFUSE_SLOT -> if (config.blockRefusing && !Minecraft.getInstance().hasControlDown()) event.highlight(0xAA333333.toInt())
        }
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onClick(event: SlotClickEvent) {
        if (!config.blockRefusing || current.isEmpty() || event.slotId != REFUSE_SLOT) return
        if (event.item?.getCleanName()?.trim() != "Refuse Offer" || Minecraft.getInstance().hasControlDown()) return
        event.cancel()
        ChatUtils.chat("§cThis visitor offers ${current.joinToString("§c, ") { it.display }}§c! §7Hold Ctrl to refuse anyway.")
    }

    @HandleEvent
    fun onWorldChange(event: com.kai.events.minecraft.WorldChangeEvent) {
        warned.clear()
        current = emptyList()
    }
}
