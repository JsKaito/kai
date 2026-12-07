package com.kai.data

import com.kai.utils.compat.McCompat
import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.TabListUpdateEvent
import com.kai.events.minecraft.TickEvent
import com.kai.module.KaiModule
import com.kai.utils.StringUtils.formattedText
import com.kai.utils.StringUtils.removeColor
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.world.level.GameType

/**
 * Reads the tab list a few times per second and posts [TabListUpdateEvent] when it changes.
 * On SkyBlock the tab list holds widgets like Profile, Skills, Stats and Area.
 */
@KaiModule
object TabListData {
    /** Tab list lines with § color codes, in display order. */
    var lines: List<String> = emptyList()
        private set

    /** Tab list lines without color codes, trimmed. */
    var cleanLines: List<String> = emptyList()
        private set

    // Same order as the vanilla tab list: non-spectators first, then by team name, then by player name
    private val tabOrder = compareBy<PlayerInfo>(
        { it.gameMode == GameType.SPECTATOR },
        { it.team?.name.orEmpty() },
        { it.profile.name },
    )

    @HandleEvent
    fun onTick(event: TickEvent) {
        if (!event.isMod(5)) return
        val newLines = fetchLines()
        if (newLines == lines) return

        lines = newLines
        cleanLines = newLines.map { it.removeColor().trim() }
        TabListUpdateEvent(newLines).post()
    }

    private fun fetchLines(): List<String> {
        val minecraft = Minecraft.getInstance()
        val connection = minecraft.player?.connection ?: return emptyList()
        val tabList = McCompat.tabList()
        return connection.onlinePlayers
            .sortedWith(tabOrder)
            .take(MAX_LINES)
            .map { tabList.getNameForDisplay(it).formattedText() }
    }

    private const val MAX_LINES = 80
}
