package com.kai.data

import com.kai.utils.compat.McCompat
import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.ScoreboardUpdateEvent
import com.kai.events.minecraft.ServerDisconnectEvent
import com.kai.events.skyblock.PurseChangeCause
import com.kai.events.skyblock.PurseChangeEvent
import com.kai.module.KaiModule
import com.kai.utils.RegexUtils.firstMatcher
import com.kai.utils.repopatterns.RepoPattern
import kotlin.time.Duration.Companion.seconds

/**
 * Reads the purse from the scoreboard ("Purse: 1,234" or "Piggy: 1,234") and posts [PurseChangeEvent].
 */
@KaiModule
object PurseData {
    private val pursePattern by RepoPattern.pattern("data.purse.coins", "(?:Purse|Piggy): (?<coins>[\\d,.]+).*")

    /** Current coins in the purse, or null before the scoreboard was read. */
    var purse: Double? = null
        private set

    @HandleEvent
    fun onScoreboard(event: ScoreboardUpdateEvent) {
        val coins = pursePattern.firstMatcher(ScoreboardData.cleanLines) {
            group("coins").replace(",", "").toDoubleOrNull()
        } ?: return

        val old = purse
        purse = coins
        // The first value only initializes the purse
        if (old == null || old == coins) return
        val diff = coins - old
        PurseChangeEvent(diff, coins, getCause(diff)).post()
    }

    private fun getCause(diff: Double): PurseChangeCause {
        if (diff > 0) {
            val noScreen = McCompat.currentScreen() == null
            return if (noScreen && InventoryData.lastClosed.passedSince() > 2.seconds) {
                PurseChangeCause.GAIN_MOB_KILL
            } else {
                PurseChangeCause.GAIN_UNKNOWN
            }
        }
        if (SlayerApi.questStartTime.passedSince() < 2.seconds) return PurseChangeCause.LOSE_SLAYER_QUEST_STARTED
        return PurseChangeCause.LOSE_UNKNOWN
    }

    @HandleEvent
    fun onDisconnect(event: ServerDisconnectEvent) {
        purse = null
    }
}
