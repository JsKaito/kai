package com.kai.features.trading

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.module.KaiModule
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent

/**
 * Cleaner bazaar chat, like BtrBz's:
 * - hides the progress messages ("[Bazaar] Submitting buy order...", "Claiming orders..."), keeping the results
 * - "was filled!" messages get a [Go To Orders] button
 * - "Buy Order Setup!" / "Sell Offer Setup!" messages get a [Back to Bazaar] button for the same product
 * (the cancel buttons are added by [BazaarOrders], which knows the cancelled order).
 */
@KaiModule
object BazaarChat {
    private val config get() = Kai.config.bazaar.chat

    private val transient = setOf(
        "[Bazaar] Cancelling order...",
        "[Bazaar] Putting goods in escrow...",
        "[Bazaar] Submitting buy order...",
        "[Bazaar] Submitting sell offer...",
        "[Bazaar] Claiming order...",
        "[Bazaar] Claiming orders...",
        "[Bazaar] Executing instant sell...",
        "[Bazaar] Executing instant buy...",
        "[Bazaar] Flipping order...",
    )
    private val setupPattern = Regex("^\\[Bazaar] (?:Buy Order|Sell Offer) Setup! [\\d,]+x (.+) for [\\d,.]+ coins")

    @HandleEvent(onlyOnSkyblock = true)
    fun onChat(event: ChatMessageEvent) {
        val message = event.cleanMessage.trim()
        if (!message.startsWith("[Bazaar]")) return
        if (config.hideTransient && message in transient) {
            event.cancel()
            return
        }
        if (config.filledShortcut && message.endsWith("was filled!")) {
            event.replacement = event.chatComponent.copy().append(
                button(" §e[Go To Orders]", "/managebazaarorders", "§eClick to open your bazaar orders"),
            )
            return
        }
        if (config.backToBazaar) {
            setupPattern.find(message)?.let { match ->
                val name = with(com.kai.utils.StringUtils) { match.groupValues[1].removeItemSymbol() }
                event.replacement = event.chatComponent.copy().append(
                    button(" §e[Back to Bazaar]", "/bz $name", "§eClick to open $name in the bazaar again"),
                )
            }
        }
    }

    private fun button(text: String, command: String, hover: String): Component = Component.literal(text).withStyle {
        it.withClickEvent(ClickEvent.RunCommand(command)).withHoverEvent(HoverEvent.ShowText(Component.literal(hover)))
    }
}
