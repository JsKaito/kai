package com.kai.features.garden

import com.kai.config.features.garden.VisitorReward

/** Reads the rewards of a visitor's offer (the lore of "Accept Offer", without colors). No game needed. */
object VisitorRewardParser {
    /** The lines under "Rewards:", up to the first empty line; null when the offer has no rewards part. */
    fun rewardLines(lore: List<String>): List<String>? {
        val start = lore.indexOfFirst { it.trim().startsWith("Rewards") }
        if (start == -1) return null
        return lore.drop(start + 1).takeWhile { it.isNotBlank() }.map { it.trim() }
    }

    /** Which of [wanted] the offer gives. */
    fun rareRewards(lore: List<String>, wanted: List<VisitorReward>): List<VisitorReward> {
        val lines = rewardLines(lore) ?: return emptyList()
        return wanted.filter { reward -> lines.any { it.contains(reward.cleanName, ignoreCase = true) } }
    }
}
