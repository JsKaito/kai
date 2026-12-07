package com.kai.utils

import com.kai.api.event.HandleEvent
import com.kai.data.ScoreboardData
import com.kai.events.hypixel.HypixelServerChangeEvent
import com.kai.events.minecraft.ScoreboardUpdateEvent
import com.kai.events.minecraft.ServerDisconnectEvent
import com.kai.module.KaiModule
import com.kai.utils.RegexUtils.firstMatcher
import com.kai.utils.repopatterns.RepoPattern
import net.hypixel.data.type.GameType

/**
 * Tracks whether the player is on SkyBlock and on which island, using the Hypixel Mod API.
 */
@KaiModule
object SkyBlockUtils {
    var inSkyBlock: Boolean = false
        private set

    /** The island id from the Hypixel Mod API, like "hub", or null outside SkyBlock. */
    var currentIsland: String? = null
        private set

    /**
     * The area inside the island from the scoreboard location line, like "Spider Mound", or null if unknown.
     */
    var currentArea: String? = null
        private set

    /**
     * Like SkyHanni's "skyblock.area" pattern, the symbol before the area can be any character: "⏣", "ф" in the
     * Rift, or a custom font icon (private use characters like ) on newer Hypixel versions.
     * REGEX-TEST: "⏣ Spider Mound"
     * REGEX-TEST: "ф Wizard Tower"
     */
    private val areaPattern by RepoPattern.pattern(
        "data.scoreboard.area",
        "\\s*[^\\p{L}\\p{N}\\s()\\[\\]] (?<area>\\S.*)",
    )

    @HandleEvent(priority = HandleEvent.HIGHEST)
    fun onScoreboard(event: ScoreboardUpdateEvent) {
        currentArea = areaPattern.firstMatcher(ScoreboardData.cleanLines) { group("area").trim() }
    }

    @HandleEvent(priority = HandleEvent.HIGHEST)
    fun onServerChange(event: HypixelServerChangeEvent) {
        inSkyBlock = event.serverType == GameType.SKYBLOCK
        currentIsland = if (inSkyBlock) event.mode else null
    }

    @HandleEvent(priority = HandleEvent.HIGHEST)
    fun onDisconnect(event: ServerDisconnectEvent) {
        inSkyBlock = false
        currentIsland = null
        currentArea = null
    }
}
