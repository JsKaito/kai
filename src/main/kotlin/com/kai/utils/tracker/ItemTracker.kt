package com.kai.utils.tracker

import com.kai.utils.ItemUtils
import com.kai.data.ItemPriceApi
import com.kai.ui.ItemIcons
import com.kai.ui.OverlayCell
import com.kai.ui.OverlayLine
import com.kai.ui.OverlayText
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.compactFormat
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.TextColor

/**
 * An item profit tracker with two sets of data, like SkyHanni's trackers:
 * - total: saved per SkyBlock profile, survives restarts
 * - session: only in memory, starts empty every time the game starts
 *
 * [totalData] returns the saved data, or null when the profile is not known yet.
 */
class ItemTracker<T : ItemTrackerData>(
    private val totalData: () -> T?,
    createData: () -> T,
    /** One more saved data changed along with the total, like the Diana tracker of the current mayor. */
    private val extraData: () -> T? = { null },
) {
    val session: T = createData()

    val total: T? get() = totalData()

    /** Changes the total, the session and the extra data. */
    fun modify(change: (T) -> Unit) {
        total?.let(change)
        extraData()?.let(change)
        change(session)
    }

    fun addItem(id: String, name: String, amount: Int) = modify { data ->
        val item = data.items.getOrPut(id) { ItemTrackerData.TrackedItem() }
        item.amount += amount
        item.timesGained++
        if (name.isNotEmpty()) item.name = name
    }

    fun addCoins(coins: Long) = modify { it.coins += coins }

    /** When time was last counted: the timers are paused (no activity) when it is longer ago than a few seconds. */
    private var lastUptime = com.kai.utils.SimpleTimeMark.farPast()

    fun addUptime(seconds: Long) {
        modify { it.uptimeSeconds += seconds }
        lastUptime = com.kai.utils.SimpleTimeMark.now()
    }

    /** The time is not being counted right now (no activity, or not doing the activity). */
    val paused: Boolean get() = lastUptime.passedSince().inWholeMilliseconds > 2_500

    /** One line of the drops area: an item, or the coins gained ([isCoins]). [value] is the total coin value. */
    data class DropLine(val id: String, val name: String, val amount: Long, val value: Double?, val isCoins: Boolean = false)

    /**
     * Every drop with its total value, most valuable first, including the coins (Scavenger Coins) as one more
     * drop. Items without a known price go last.
     */
    fun dropLines(data: T, priceSource: ItemPriceApi.PriceSource, coinsName: String): List<DropLine> {
        val items = data.items.map { (id, item) ->
            DropLine(id, ItemUtils.bookName(id, item.name), item.amount, ItemPriceApi.getPrice(id, priceSource)?.times(item.amount))
        }
        val coins = if (data.coins != 0L) listOf(DropLine(COIN_ID, coinsName, data.coins, data.coins.toDouble(), isCoins = true)) else emptyList()
        return (items + coins).sortedByDescending { it.value ?: -1.0 }
    }

    /** Value of all items plus coins. Items without a known price count as 0. */
    fun itemProfit(data: T, priceSource: ItemPriceApi.PriceSource): Double =
        data.items.entries.sumOf { (id, item) -> ItemPriceApi.getPrice(id, priceSource)?.times(item.amount) ?: 0.0 } + data.coins

    companion object {
        /** Icon id used for the coins line. */
        const val COIN_ID = "SKYBLOCK_COIN"

        /** Color of the k/M/B letter: a bit more orange than the gold of positive numbers... */
        private const val POSITIVE_UNIT_COLOR = 0xFF8A1F

        /** ...and a bit deeper red than the red of negative numbers. */
        private const val NEGATIVE_UNIT_COLOR = 0xE0332E

        /**
         * A coin amount in the tracker format: gold when positive, red when negative, with the k/M/B letter in a
         * slightly different tone. [plusSign] adds "+" to positive numbers (for profits).
         */
        fun formatCoins(value: Double, plusSign: Boolean = false): String {
            val text = value.compactFormat()
            val numberColor = if (value >= 0) "§6" else "§c"
            val unitColor = OverlayText.color(if (value >= 0) POSITIVE_UNIT_COLOR else NEGATIVE_UNIT_COLOR)
            val sign = if (plusSign && value >= 0) "+" else ""
            val unit = text.lastOrNull()?.takeIf { it in "kMB" }
            return if (unit == null) "$numberColor$sign$text" else "$numberColor$sign${text.dropLast(1)}$unitColor$unit"
        }

        /**
         * The same coin format as [formatCoins], as a chat component: gold or red number with the k/M/B letter in
         * a slightly different tone.
         */
        fun coinsComponent(value: Double, plusSign: Boolean = false): MutableComponent {
            val text = value.compactFormat()
            val sign = if (plusSign && value >= 0) "+" else ""
            val numberColor = if (value >= 0) POSITIVE_NUMBER_COLOR else NEGATIVE_NUMBER_COLOR
            val unitColor = if (value >= 0) POSITIVE_UNIT_COLOR else NEGATIVE_UNIT_COLOR
            val unit = text.lastOrNull()?.takeIf { it in "kMB" }
            val number = if (unit == null) text else text.dropLast(1)
            val result = Component.literal(sign + number).withStyle { it.withColor(TextColor.fromRgb(numberColor)) }
            if (unit != null) result.append(Component.literal(unit.toString()).withStyle { it.withColor(TextColor.fromRgb(unitColor)) })
            return result
        }

        /** Colors of §6 and §c, the number part of positive and negative coins. */
        private const val POSITIVE_NUMBER_COLOR = 0xFFAA00
        private const val NEGATIVE_NUMBER_COLOR = 0xFF5555

        /** "+1.2M" for gains, "-228k" for losses. */
        fun formatProfit(value: Double): String = formatCoins(value, plusSign = true)

        /**
         * One line of the drops area: the icon, a space and the name on the left, then two aligned columns on the
         * right: the amount (gray) and, if [showValue], the coin value. The coins line only has the value column:
         * ```
         * [icon] Tarantula Web     183   111k
         * [icon] Scavenger Coins          41k
         * ```
         */
        fun formatDropLine(line: DropLine, showValue: Boolean): OverlayLine {
            val icon = ItemIcons.get(line.id)
            val cells = when {
                line.isCoins -> listOf(OverlayCell(formatCoins(line.amount.toDouble())))
                !showValue -> listOf(OverlayCell("§7${line.amount.addSeparators()}"))
                else -> listOf(
                    OverlayCell("§7${line.amount.addSeparators()}"),
                    OverlayCell(line.value?.let { formatCoins(it) } ?: "§8?"),
                )
            }
            return OverlayLine(" ${line.name}", icon, cells = cells)
        }
    }
}
