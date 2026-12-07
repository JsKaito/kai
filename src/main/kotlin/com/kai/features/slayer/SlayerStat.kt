package com.kai.features.slayer

import com.google.gson.annotations.SerializedName
import com.kai.config.gui.SortableListDivider

/**
 * The stats of the slayer profit tracker. In /ka > Slayer > Profit Tracker > Stats the user picks which ones are
 * shown, in which order, and in which zone:
 * - Priority (above [DIVIDER]): at the top of the tracker, with big numbers
 * - Secondary (below [DIVIDER]): below the drops, normal size
 *
 * Like SkyHanni, [toString] is an example of the line, shown as a placeholder in the config list.
 */
enum class SlayerStat(private val example: String) : SortableListDivider {
    TOTAL_PROFIT("§7Total Profit  §6+12.3M"),
    SESSION_PROFIT("§7Session Profit  §6+1.5M"),

    /** Total profit divided by the total time. */
    PROFIT_PER_HOUR("§7Profit/Hour  §6+2.4M/h"),
    // Called BOSSES_KILLED in older configs
    @SerializedName(value = "TOTAL_BOSSES_KILLED", alternate = ["BOSSES_KILLED"])
    TOTAL_BOSSES_KILLED("§7Total Bosses Killed  §e124"),
    SESSION_BOSSES_KILLED("§7Session Bosses Killed  §e12"),
    TOTAL_TIME("§7Total Time  §e5h 12m 3s"),
    SESSION_TIME("§7Session Time  §e42m 10s"),

    /** Separates the Priority zone (above) from the Secondary zone (below). */
    DIVIDER("Secondary"),
    ;

    override fun toString() = example

    override val isDivider: Boolean get() = this == DIVIDER
    override val firstZoneName: String get() = "Priority"
    override val secondZoneName: String get() = "Secondary"

    companion object {
        /**
         * Priority: Total Profit and Profit/Hour. Secondary: Total Time, Total Bosses Killed and Session Profit.
         * Session Time and Session Bosses Killed start in the trash.
         */
        val defaultOrder: List<SlayerStat> = listOf(
            TOTAL_PROFIT, PROFIT_PER_HOUR,
            DIVIDER,
            TOTAL_TIME, TOTAL_BOSSES_KILLED, SESSION_PROFIT,
        )
    }
}
