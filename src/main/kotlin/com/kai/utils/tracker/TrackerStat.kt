package com.kai.utils.tracker

import com.kai.config.gui.SortableListDivider

/** The lines every profit tracker can show in its Stats list. */
enum class CommonStat { TOTAL_PROFIT, PROFIT_PER_HOUR, TOTAL_TIME, SESSION_PROFIT, SESSION_TIME }

/**
 * A line of a tracker's Stats list (/ka > the tracker > Stats), sortable like the slayer and Vanguard ones:
 * Priority (above the divider, big numbers at the top) and Secondary (below the drops). A line is either one of the
 * [common] ones or one of the tracker's own, found by [ownName] among the stats the tracker gives.
 */
interface TrackerStat : SortableListDivider {
    val common: CommonStat?
    val ownName: String?
    override val firstZoneName: String get() = "Priority"
    override val secondZoneName: String get() = "Secondary"
}

enum class DianaStat(private val example: String, override val common: CommonStat? = null, override val ownName: String? = null) : TrackerStat {
    TOTAL_PROFIT("§7Total Profit  §6+250M", CommonStat.TOTAL_PROFIT),
    PROFIT_PER_HOUR("§7Profit/Hour  §6+40M/h", CommonStat.PROFIT_PER_HOUR),
    TOTAL_TIME("§7Total Time  §e6h 12m 3s", CommonStat.TOTAL_TIME),
    BURROWS("§7Burrows  §e1,240", ownName = "Burrows"),
    SESSION_PROFIT("§7Session Profit  §6+18M", CommonStat.SESSION_PROFIT),
    SESSION_TIME("§7Session Time  §e42m 10s", CommonStat.SESSION_TIME),
    DIVIDER("Secondary"),
    ;

    override fun toString() = example
    override val isDivider: Boolean get() = this == DIVIDER

    companion object {
        val defaultOrder = listOf(TOTAL_PROFIT, PROFIT_PER_HOUR, DIVIDER, TOTAL_TIME, BURROWS, SESSION_PROFIT, SESSION_TIME)
    }
}

enum class FishingStat(private val example: String, override val common: CommonStat? = null, override val ownName: String? = null) : TrackerStat {
    TOTAL_PROFIT("§7Total Profit  §6+80M", CommonStat.TOTAL_PROFIT),
    PROFIT_PER_HOUR("§7Profit/Hour  §6+12M/h", CommonStat.PROFIT_PER_HOUR),
    TOTAL_TIME("§7Total Time  §e6h 40m 2s", CommonStat.TOTAL_TIME),
    CATCHES("§7Catches  §e3,512", ownName = "Catches"),
    SESSION_PROFIT("§7Session Profit  §6+9M", CommonStat.SESSION_PROFIT),
    SESSION_TIME("§7Session Time  §e45m 12s", CommonStat.SESSION_TIME),
    DIVIDER("Secondary"),
    ;

    override fun toString() = example
    override val isDivider: Boolean get() = this == DIVIDER

    companion object {
        val defaultOrder = listOf(TOTAL_PROFIT, PROFIT_PER_HOUR, DIVIDER, TOTAL_TIME, CATCHES, SESSION_PROFIT, SESSION_TIME)
    }
}

enum class NucleusStat(private val example: String, override val common: CommonStat? = null, override val ownName: String? = null) : TrackerStat {
    TOTAL_PROFIT("§7Total Profit  §6+60M", CommonStat.TOTAL_PROFIT),
    PROFIT_PER_HOUR("§7Profit/Hour  §6+10M/h", CommonStat.PROFIT_PER_HOUR),
    TOTAL_TIME("§7Total Time  §e6h 2m 40s", CommonStat.TOTAL_TIME),
    RUNS("§7Runs  §e48", ownName = "Runs"),
    SESSION_PROFIT("§7Session Profit  §6+5M", CommonStat.SESSION_PROFIT),
    SESSION_TIME("§7Session Time  §e31m 8s", CommonStat.SESSION_TIME),
    DIVIDER("Secondary"),
    ;

    override fun toString() = example
    override val isDivider: Boolean get() = this == DIVIDER

    companion object {
        val defaultOrder = listOf(TOTAL_PROFIT, PROFIT_PER_HOUR, DIVIDER, TOTAL_TIME, RUNS, SESSION_PROFIT, SESSION_TIME)
    }
}

enum class GhostStat(private val example: String, override val common: CommonStat? = null, override val ownName: String? = null) : TrackerStat {
    TOTAL_PROFIT("§7Total Profit  §6+30M", CommonStat.TOTAL_PROFIT),
    PROFIT_PER_HOUR("§7Profit/Hour  §6+6M/h", CommonStat.PROFIT_PER_HOUR),
    TOTAL_TIME("§7Total Time  §e5h 2m 9s", CommonStat.TOTAL_TIME),
    KILLS("§7Kills  §e8,120", ownName = "Kills"),
    SINCE_SORROW("§7Since Sorrow  §e412", ownName = "Since Sorrow"),
    SESSION_PROFIT("§7Session Profit  §6+2M", CommonStat.SESSION_PROFIT),
    SESSION_TIME("§7Session Time  §e38m 4s", CommonStat.SESSION_TIME),
    DIVIDER("Secondary"),
    ;

    override fun toString() = example
    override val isDivider: Boolean get() = this == DIVIDER

    companion object {
        val defaultOrder = listOf(TOTAL_PROFIT, PROFIT_PER_HOUR, DIVIDER, TOTAL_TIME, KILLS, SINCE_SORROW, SESSION_PROFIT, SESSION_TIME)
    }
}

enum class ExperimentsStat(private val example: String, override val common: CommonStat? = null, override val ownName: String? = null) : TrackerStat {
    TOTAL_PROFIT("§7Total Profit  §6+15M", CommonStat.TOTAL_PROFIT),
    EXPERIMENTS_DONE("§7Experiments Done  §a96", ownName = "Experiments Done"),
    ENCHANTING_EXP("§7Enchanting Exp  §b2,400,000", ownName = "Enchanting Exp"),
    BITS_SPENT("§7Bits Spent  §b12,000", ownName = "Bits Spent"),
    SINCE_ULTRA_RARE("§7Since Last Ultra-Rare Drop  §e14", ownName = "Since Last Ultra-Rare Drop"),
    SESSION_PROFIT("§7Session Profit  §6+1M", CommonStat.SESSION_PROFIT),
    DIVIDER("Secondary"),
    ;

    override fun toString() = example
    override val isDivider: Boolean get() = this == DIVIDER

    companion object {
        val defaultOrder = listOf(TOTAL_PROFIT, DIVIDER, EXPERIMENTS_DONE, SINCE_ULTRA_RARE, ENCHANTING_EXP, BITS_SPENT, SESSION_PROFIT)
    }
}
