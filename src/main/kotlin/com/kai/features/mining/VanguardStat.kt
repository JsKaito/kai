package com.kai.features.mining

import com.kai.config.gui.SortableListDivider

/**
 * The stats of the Vanguard Corpse Tracker, sortable in two zones like the slayer stats:
 * Priority (above [DIVIDER], big numbers at the top) and Secondary (below the drops).
 * [toString] is the placeholder shown in the config list.
 */
enum class VanguardStat(private val example: String) : SortableListDivider {
    TOTAL_PROFIT("§7Total Profit  §6+120M"),
    SESSION_PROFIT("§7Session Profit  §6+18M"),
    VANGUARDS_OPENED("§7Vanguards Opened  §e42"),

    /** Separates the Priority zone (above) from the Secondary zone (below). */
    DIVIDER("Secondary"),
    ;

    override fun toString() = example

    override val isDivider: Boolean get() = this == DIVIDER
    override val firstZoneName: String get() = "Priority"
    override val secondZoneName: String get() = "Secondary"

    companion object {
        val defaultOrder: List<VanguardStat> = listOf(TOTAL_PROFIT, DIVIDER, SESSION_PROFIT, VANGUARDS_OPENED)
    }
}
