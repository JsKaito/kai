package com.kai.features.trading

import com.google.gson.annotations.Expose
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.ProfileStorageData
import com.kai.events.chat.ChatMessageEvent
import com.kai.module.KaiModule
import com.kai.ui.OverlayCell
import com.kai.ui.OverlayLine
import com.kai.utils.MathExpression
import com.kai.utils.StringUtils.shortFormat
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * An estimate of today's use of the bazaar daily limit, like BtrBz's: the coins of the instant buys, of the instant sells
 * (after tax) and of the new orders seen in chat. Resets at 00:00 UTC, like Hypixel's limit. Shown in the Orders HUD.
 */
@KaiModule
object BazaarDailyLimit {
    class Data {
        /** The UTC day counted, as days since 1970. */
        @Expose var day: Long = 0
        @Expose var used: Double = 0.0
    }

    private val config get() = Kai.config.bazaar.dailyLimit

    private val boughtPattern = Regex("^\\[Bazaar] Bought [\\d,]+x .+ for ([\\d,.]+) coins!")
    private val soldPattern = Regex("^\\[Bazaar] Sold [\\d,]+x .+ for ([\\d,.]+) coins!")
    private val setupPattern = Regex("^\\[Bazaar] (?:Buy Order|Sell Offer) Setup! [\\d,]+x .+ for ([\\d,.]+) coins")

    private fun today(): Long = LocalDate.now(ZoneOffset.UTC).toEpochDay()

    private fun data(): Data? {
        val data = ProfileStorageData.profileSpecific?.bazaarDaily ?: return null
        val day = today()
        if (data.day != day) {
            data.day = day
            data.used = 0.0
        }
        return data
    }

    /** The configured limit, or null when it can not be read. */
    fun limit(): Double? = runCatching { MathExpression.evaluate(config.limit) }.getOrNull()?.takeIf { it > 0 }

    fun used(): Double = data()?.used ?: 0.0

    @HandleEvent(onlyOnSkyblock = true)
    fun onChat(event: ChatMessageEvent) {
        val message = event.cleanMessage.trim()
        if (!message.startsWith("[Bazaar]")) return
        val tax = config.taxRate()
        val coins = boughtPattern.find(message)?.let { it.groupValues[1].number() }
            ?: soldPattern.find(message)?.let { it.groupValues[1].number()?.times(1 - tax) }
            ?: setupPattern.find(message)?.let { it.groupValues[1].number() }
            ?: return
        data()?.let { it.used += coins }
    }

    private fun String.number(): Double? = replace(",", "").toDoubleOrNull()

    fun hudLine(): OverlayLine? {
        val limit = limit() ?: return null
        val used = used()
        val fraction = used / limit
        val color = when {
            fraction >= 0.9 -> "§c"
            fraction >= 0.6 -> "§e"
            else -> "§a"
        }
        return OverlayLine(
            "§7Daily limit",
            cells = listOf(OverlayCell("$color${used.shortFormat()}§7/${limit.shortFormat()}")),
        )
    }
}
