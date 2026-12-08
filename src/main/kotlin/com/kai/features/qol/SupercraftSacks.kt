package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.module.KaiModule
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.removeItemSymbol
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent

/**
 * Supercrafted items go to the sacks: "You Supercrafted Stuffed Chili Pepper!" gets two buttons that take them out
 * with /gfs: [Get N items] for what was just crafted, and [Get all items] for everything of it in the sacks.
 */
@KaiModule
object SupercraftSacks {
    /** "You Supercrafted 2x Item!", "You Supercrafted Item!" or "You Supercrafted Item x968!" */
    private val pattern = Regex("""^You Supercrafted (?:([\d,]+)x )?(.+?)(?: x([\d,]+))?!$""")

    /** Asked for with [Get all items]: /gfs gives what the sacks hold when it is less. */
    private const val ALL = 100_000

    @HandleEvent(onlyOnSkyblock = true)
    fun onChat(event: ChatMessageEvent) {
        if (!Kai.config.qol.misc.supercraftSacks) return
        val match = pattern.find(event.cleanMessage.trim()) ?: return
        val after = match.groupValues[3].replace(",", "").toIntOrNull()
        val amount = after ?: match.groupValues[1].replace(",", "").toIntOrNull() ?: 1
        // Without the symbol in front of gemstones, which /gfs does not know
        val item = match.groupValues[2].removeItemSymbol()
        // Items that do not fit in a sack (Heavy Gabagool…) go to the inventory: /gfs would not find them
        if (!GetFromSacksCommand.fitsInSack(item)) return
        val some = button(" §e[Get ${amount.addSeparators()} item${if (amount == 1) "" else "s"}]", "/gfs $item $amount")
        val all = button(" §e[Get all items]", "/gfs $item $ALL")
        event.replacement = event.chatComponent.copy().append(some).append(all)
    }

    private fun button(text: String, command: String): Component = Component.literal(text).withStyle {
        it.withClickEvent(ClickEvent.RunCommand(command)).withHoverEvent(HoverEvent.ShowText(Component.literal("§e$command")))
    }
}
