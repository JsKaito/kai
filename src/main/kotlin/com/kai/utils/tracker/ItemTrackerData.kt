package com.kai.utils.tracker

import com.google.gson.annotations.Expose

/**
 * Data of an item profit tracker: items gained, coins and the time spent. Extend it to add tracker specific
 * fields (with @Expose so they are saved).
 */
open class ItemTrackerData {
    class TrackedItem {
        /** Display name with § color codes. */
        @Expose
        var name: String = ""

        @Expose
        var amount: Long = 0

        @Expose
        var timesGained: Long = 0
    }

    /** SkyBlock item id -> amount gained. */
    @Expose
    val items: MutableMap<String, TrackedItem> = mutableMapOf()

    /** Coins gained directly, for example from killing mobs. */
    @Expose
    var coins: Long = 0

    /** Seconds spent doing the tracked activity. */
    @Expose
    var uptimeSeconds: Long = 0

    /** True once the amounts were edited by hand in the tracker editor: the total profit says so. */
    @Expose
    var modified: Boolean = false

    /** Items added (positive) or taken away (negative) by hand in the tracker editor, by id. Already in [items]. */
    @Expose
    val edits: MutableMap<String, Long> = mutableMapOf()

    /** What the hand edits are worth at today's prices: positive when items were added. */
    fun editValue(): Double = edits.entries.sumOf { (id, amount) ->
        (com.kai.data.ItemPriceApi.getPrice(id) ?: 0.0) * amount
    }

    /**
     * "Total Profit", with what the hand edits are worth next to it: "(modified +103.4M)" in gold, or in red when
     * items were taken away. Edits that add up to nothing say nothing.
     */
    val totalProfitLabel: String
        get() {
            if (edits.isEmpty()) return if (modified) "Total Profit §e(modified)" else "Total Profit"
            val value = editValue()
            if (kotlin.math.abs(value) < 1) return "Total Profit"
            val color = if (value > 0) "§6" else "§c"
            val sign = if (value > 0) "+" else ""
            return "Total Profit $color(modified $sign${value.compactFormatText()})"
        }

    /** The edits in words for chat: " (modified +103.4M)", or nothing. */
    val modifiedNote: String
        get() {
            if (edits.isEmpty()) return if (modified) " (modified)" else ""
            val value = editValue()
            if (kotlin.math.abs(value) < 1) return ""
            return " (modified ${if (value > 0) "+" else ""}${value.compactFormatText()})"
        }

    private fun Double.compactFormatText(): String = with(com.kai.utils.StringUtils) { this@compactFormatText.compactFormat() }

    open fun reset() {
        modified = false
        edits.clear()
        items.clear()
        coins = 0
        uptimeSeconds = 0
    }
}
