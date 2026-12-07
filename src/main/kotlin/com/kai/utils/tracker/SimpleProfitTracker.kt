package com.kai.utils.tracker

import com.kai.config.ConfigManager
import com.kai.data.ItemPriceApi
import com.kai.ui.ItemIcons
import com.kai.ui.OverlayCell
import com.kai.ui.OverlayLine
import com.kai.utils.ChatUtils
import com.kai.utils.SimpleTimeMark
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.TimeUtils
import kotlin.time.Duration.Companion.seconds

/**
 * An item profit tracker with the same look as the slayer and Vanguard ones, for trackers without sortable stats:
 * ```
 * Total Profit          +12M   (big)
 *
 * [icon] Sorrow     3   9M
 * [icon] Coins          1M
 * [icon] Jungle Key 4  -400k   (a cost)
 *
 * Session Profit        +2M
 * Kills                 1,234
 * Profit/Hour           +6M    (when the time is tracked)
 * ```
 */
class SimpleProfitTracker<T : ItemTrackerData>(
    private val name: String,
    totalData: () -> T?,
    createData: () -> T,
    extraData: () -> T? = { null },
) {
    val tracker = ItemTracker(totalData, createData, extraData)

    /** A cost below the drops, like keys spent: [amount] of them for [coins] in total (positive). */
    data class Cost(val id: String?, val name: String, val amount: Long, val coins: Double)

    /** A stat below the session profit, like "Kills: 1,234". */
    data class Stat(val name: String, val value: String)

    fun display(
        shownItems: Int,
        coinsName: String,
        costs: (T) -> List<Cost> = { emptyList() },
        stats: (T) -> List<Stat> = { emptyList() },
        /** The data shown as the total, like the Diana tracker of the current event. */
        totalData: T? = tracker.total,
        /** The user's Stats list: which lines, in which order and zone. Null: the fixed layout below. */
        order: List<TrackerStat?>? = null,
        /** Lines always shown at the end, whatever the Stats list says. */
        always: (T) -> List<Stat> = { emptyList() },
        /** False for a tracker without times, like the experiments one. */
        times: Boolean = true,
    ): List<OverlayLine> {
        val total = totalData ?: return listOf(OverlayLine("§7Waiting for the profile to load..."))
        val totalProfit = profit(total, costs)
        if (order != null) return sorted(total, totalProfit, order.filterNotNull(), shownItems, coinsName, costs, stats, always, times)

        val lines = mutableListOf<OverlayLine>()
        lines += OverlayLine("§7${total.totalProfitLabel}", cells = listOf(OverlayCell(ItemTracker.formatProfit(totalProfit), PRIORITY_SCALE)))
        lines += OverlayLine("§7Total Time", cells = listOf(OverlayCell(time(total), PRIORITY_SCALE)))

        val drops = tracker.dropLines(total, ItemPriceApi.source, coinsName).take(shownItems)
            .map { ItemTracker.formatDropLine(it, showValue = true) }
        val costLines = costs(total).filter { it.amount > 0 }.map { cost ->
            OverlayLine(
                " ${cost.name}",
                icon = cost.id?.let(ItemIcons::get),
                reserveIconSpace = true,
                cells = listOf(OverlayCell("§7${cost.amount.addSeparators()}"), OverlayCell(ItemTracker.formatCoins(-cost.coins))),
            )
        }
        if (drops.isNotEmpty() || costLines.isNotEmpty()) {
            lines += OverlayLine.spacer()
            lines += drops + costLines
        }

        lines += OverlayLine.spacer()
        lines += OverlayLine("§7Session Profit", cells = listOf(OverlayCell(ItemTracker.formatProfit(profit(tracker.session, costs)))))
        lines += OverlayLine("§7Session Time", cells = listOf(OverlayCell(time(tracker.session))))
        if (total.uptimeSeconds > 60) {
            val perHour = totalProfit / (total.uptimeSeconds / 3600.0)
            lines += OverlayLine("§7Profit/Hour", cells = listOf(OverlayCell(ItemTracker.formatProfit(perHour) + "/h")))
        }
        for (stat in stats(total)) lines += OverlayLine("§7${stat.name}", cells = listOf(OverlayCell(stat.value)))
        return lines
    }

    /**
     * Like the slayer tracker: the Priority stats with big numbers, the drops (and costs), then the Secondary stats.
     * A line with nothing to say (no time tracked) is left out.
     */
    private fun sorted(
        total: T,
        totalProfit: Double,
        order: List<TrackerStat>,
        shownItems: Int,
        coinsName: String,
        costs: (T) -> List<Cost>,
        stats: (T) -> List<Stat>,
        always: (T) -> List<Stat>,
        times: Boolean,
    ): List<OverlayLine> {
        val own = stats(total).associateBy { it.name }
        fun line(stat: TrackerStat, scale: Float): OverlayLine? {
            val (name, value) = when (stat.common) {
                CommonStat.TOTAL_PROFIT -> total.totalProfitLabel to ItemTracker.formatProfit(totalProfit)
                CommonStat.PROFIT_PER_HOUR -> {
                    if (total.uptimeSeconds <= 60) return null
                    "Profit/Hour" to ItemTracker.formatProfit(totalProfit / (total.uptimeSeconds / 3600.0)) + "/h"
                }
                CommonStat.TOTAL_TIME -> "Total Time" to time(total)
                CommonStat.SESSION_PROFIT -> "Session Profit" to ItemTracker.formatProfit(profit(tracker.session, costs))
                CommonStat.SESSION_TIME -> "Session Time" to time(tracker.session)
                null -> own[stat.ownName ?: return null]?.let { it.name to it.value } ?: return null
            }
            return OverlayLine("§7$name", cells = listOf(OverlayCell(value, scale)))
        }
        val divider = order.indexOfFirst { it.isDivider }.takeIf { it >= 0 } ?: order.size
        val priority = order.take(divider).mapNotNull { line(it, PRIORITY_SCALE) }
        // Every tracker shows both times: one taken out of the list goes at the end
        val missingTimes = listOf(CommonStat.TOTAL_TIME to "Total Time", CommonStat.SESSION_TIME to "Session Time")
            .filter { (common, _) -> times && order.none { it.common == common } }
            .map { (common, name) -> OverlayLine("§7$name", cells = listOf(OverlayCell(time(if (common == CommonStat.TOTAL_TIME) total else tracker.session)))) }
        val secondary = order.drop(divider + 1).mapNotNull { line(it, 1f) } + missingTimes +
            always(total).map { OverlayLine("§7${it.name}", cells = listOf(OverlayCell(it.value))) }

        val drops = tracker.dropLines(total, ItemPriceApi.source, coinsName).take(shownItems)
            .map { ItemTracker.formatDropLine(it, showValue = true) }
        val costLines = costs(total).filter { it.amount > 0 }.map { cost ->
            OverlayLine(
                " ${cost.name}",
                icon = cost.id?.let(ItemIcons::get),
                reserveIconSpace = true,
                cells = listOf(OverlayCell("§7${cost.amount.addSeparators()}"), OverlayCell(ItemTracker.formatCoins(-cost.coins))),
            )
        }
        val areas = listOf(priority, drops + costLines, secondary).filter { it.isNotEmpty() }
        return areas.flatMapIndexed { index, area -> if (index == 0) area else listOf(OverlayLine.spacer()) + area }
    }

    /** A time of the tracker, with a pause sign while it is not counting (no activity). */
    private fun time(data: T): String = (if (tracker.paused) "§7⏸ " else "") + "§e" + TimeUtils.formatSeconds(data.uptimeSeconds)

    fun profit(data: T, costs: (T) -> List<Cost> = { emptyList() }): Double =
        tracker.itemProfit(data, ItemPriceApi.source) - costs(data).sumOf { it.coins }

    /** One line for party chat: "Diana profit: 1.12b (1d 12h 56m at 56.7m/h)". */
    fun partyLine(label: String, data: T, costs: (T) -> List<Cost> = { emptyList() }, extra: String? = null): String {
        val total = profit(data, costs)
        val seconds = data.uptimeSeconds
        val perHour = if (seconds > 0) total / (seconds / 3600.0) else 0.0
        val details = listOfNotNull(
            "${TimeUtils.formatDaysHoursMinutes(seconds)} at ${chatCoins(perHour)}/h", extra,
        ).joinToString(", ")
        // A total edited by hand says so
        val prefix = if (ItemPriceApi.ironman) "[NPC] " else ""
        return "$prefix$label: ${chatCoins(total)} ($details)" + data.modifiedNote
    }

    /** 1_120_000_000 -> "1.12b", 56_700_000 -> "56.7m", -3500 -> "-3.5k". */
    private fun chatCoins(value: Double): String {
        val abs = kotlin.math.abs(value)
        val (divisor, unit) = when {
            abs >= 1e9 -> 1e9 to "b"
            abs >= 1e6 -> 1e6 to "m"
            abs >= 1e3 -> 1e3 to "k"
            else -> 1.0 to ""
        }
        val text = "%.2f".format(java.util.Locale.ROOT, value / divisor).trimEnd('0').trimEnd('.')
        return text + unit
    }

    private var resetTotalRequested = SimpleTimeMark.farPast()

    fun resetSession() {
        tracker.session.reset()
        ChatUtils.chat("$name session reset.")
    }

    /** Needs two clicks within 5 seconds, like the other trackers. */
    fun resetTotal(data: T? = tracker.total) {
        val total = data ?: return ChatUtils.error("The profile is not loaded yet.")
        if (resetTotalRequested.passedSince() > 5.seconds) {
            resetTotalRequested = SimpleTimeMark.now()
            ChatUtils.chat("§eClick Reset again within 5 seconds to clear the total of the $name on this profile.")
            return
        }
        resetTotalRequested = SimpleTimeMark.farPast()
        total.reset()
        ConfigManager.saveStorage()
        ChatUtils.chat("$name total reset.")
    }

    private companion object {
        const val PRIORITY_SCALE = 1.5f
    }
}
