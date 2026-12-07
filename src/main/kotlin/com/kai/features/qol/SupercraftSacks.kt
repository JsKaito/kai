package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.module.KaiModule
import com.kai.utils.StringUtils.addSeparators
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent

/**
 * Supercrafted items go to the sacks: "You Supercrafted Stuffed Chili Pepper!" gets a button that takes them out
 * with /gfs, like "[Click to get 1x Stuffed Chili Pepper from sacks]".
 */
@KaiModule
object SupercraftSacks {
    /** "You Supercrafted 2x Item!", "You Supercrafted Item!" or "You Supercrafted Item x968!" */
    private val pattern = Regex("""^You Supercrafted (?:([\d,]+)x )?(.+?)(?: x([\d,]+))?!$""")

    @HandleEvent(onlyOnSkyblock = true)
    fun onChat(event: ChatMessageEvent) {
        if (!Kai.config.qol.misc.supercraftSacks) return
        val match = pattern.find(event.cleanMessage.trim()) ?: return
        val after = match.groupValues[3].replace(",", "").toIntOrNull()
        val amount = after ?: match.groupValues[1].replace(",", "").toIntOrNull() ?: 1
        val item = match.groupValues[2].trim()
        // The amount is written the way Hypixel wrote it: "x968 Item" or "2x Item"
        val label = if (after != null) "x${amount.addSeparators()} $item" else "${amount.addSeparators()}x $item"
        val button = Component.literal(" §e[Click to get $label from sacks]").withStyle {
            it.withClickEvent(ClickEvent.RunCommand("/gfs $item $amount"))
                .withHoverEvent(HoverEvent.ShowText(Component.literal("§e/gfs $item $amount")))
        }
        event.replacement = event.chatComponent.copy().append(button)
    }
}
