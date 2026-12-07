package com.kai.data

import com.kai.api.event.HandleEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.ScoreboardUpdateEvent
import com.kai.events.minecraft.ServerDisconnectEvent
import com.kai.events.skyblock.SlayerQuestCompleteEvent
import com.kai.module.KaiModule
import com.kai.utils.RegexUtils.matches
import com.kai.utils.SimpleTimeMark
import com.kai.utils.SkyBlockUtils
import com.kai.utils.repopatterns.RepoPattern

/**
 * Reads the slayer quest from the scoreboard and chat, like SkyHanni's SlayerApi:
 * ```
 * Slayer Quest
 * Tarantula Broodfather IV
 * (123/2,400) Combat XP     or     Slay the boss!
 * ```
 * [isInCorrectArea] is true when the active quest's slayer matches the area the player is in, which is what
 * SkyHanni uses to decide when slayer trackers are shown and counting.
 */
@KaiModule
object SlayerApi {
    private val questStartedPattern by RepoPattern.pattern("slayer.chat.started", "\\s*SLAYER QUEST STARTED!")
    private val questCompletePattern by RepoPattern.pattern("slayer.chat.complete", "\\s*SLAYER QUEST COMPLETE!")

    /** The active quest's scoreboard line, like "Tarantula Broodfather IV", or "" without a quest. */
    var latestCategory: String = ""
        private set

    /** The slayer of the active quest, or null without a quest. */
    var activeType: SlayerType? = null
        private set

    /** The tier of the active quest (1 to 5), or 0 without a quest. */
    var tier: Int = 0
        private set

    /** The progress line below the slayer name, like "(123/2,400) Combat XP" or "Slay the boss!". */
    var progressLine: String? = null
        private set

    var questStartTime = SimpleTimeMark.farPast()
        private set

    /** Last time the quest progressed (a mob kill) or the boss was alive. Used to detect AFK. */
    var lastActivity = SimpleTimeMark.farPast()
        private set

    /**
     * The slayer done in the area the player is in, from the scoreboard location. Revenant: also the Graveyard.
     * Voidgloom: Void Sepulture, Zealot Bruiser Hideout and the Dragon's Nest.
     */
    val currentAreaType: SlayerType?
        get() {
            val area = SkyBlockUtils.currentArea
            val island = SkyBlockUtils.currentIsland
            // The Crypts under the Graveyard, whatever their exact scoreboard name
            if (area != null && "Crypt" in area && island == HUB) return SlayerType.REVENANT
            return when (area) {
                "Graveyard" -> SlayerType.REVENANT.takeIf { island == HUB }
                "Dragon's Nest" -> SlayerType.VOID.takeIf { island == THE_END }
                else -> SlayerType.getByArea(area)
            }
        }

    private const val HUB = "hub"
    private const val THE_END = "combat_3"

    /** Do we have the right slayer quest in the right area? */
    val isInCorrectArea: Boolean
        get() = SkyBlockUtils.inSkyBlock && currentAreaType != null && currentAreaType == activeType

    val isBossAlive: Boolean get() = progressLine == "Slay the boss!"

    @HandleEvent
    fun onScoreboard(event: ScoreboardUpdateEvent) {
        val lines = ScoreboardData.cleanLines.dropWhile { it != "Slayer Quest" }
        val questIndex = lines.indexOfFirst { SlayerType.getByName(it) != null }
        val category = lines.getOrNull(questIndex)?.takeIf { questIndex >= 0 }.orEmpty()
        val progress = lines.getOrNull(questIndex + 1)?.takeIf { questIndex >= 0 }

        latestCategory = category
        activeType = SlayerType.getByName(category)
        tier = romanToInt(category.substringAfterLast(' ', ""))

        if (progress != progressLine) {
            progressLine = progress
            if (progress != null) lastActivity = SimpleTimeMark.now()
        }
        if (isBossAlive) lastActivity = SimpleTimeMark.now()
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (questStartedPattern.matches(event.cleanMessage)) {
            questStartTime = SimpleTimeMark.now()
            lastActivity = SimpleTimeMark.now()
        }
        if (questCompletePattern.matches(event.cleanMessage)) {
            lastActivity = SimpleTimeMark.now()
            SlayerQuestCompleteEvent(latestCategory).post()
        }
    }

    @HandleEvent
    fun onDisconnect(event: ServerDisconnectEvent) {
        latestCategory = ""
        activeType = null
        tier = 0
        progressLine = null
    }

    private fun romanToInt(roman: String): Int = when (roman) {
        "I" -> 1
        "II" -> 2
        "III" -> 3
        "IV" -> 4
        "V" -> 5
        else -> roman.toIntOrNull() ?: 0
    }
}
