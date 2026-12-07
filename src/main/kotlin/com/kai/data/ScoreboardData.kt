package com.kai.data

import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.ScoreboardUpdateEvent
import com.kai.events.minecraft.TickEvent
import com.kai.module.KaiModule
import com.kai.utils.StringUtils.formattedText
import com.kai.utils.StringUtils.removeColor
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.scores.DisplaySlot

/**
 * Reads the sidebar scoreboard every tick and posts [ScoreboardUpdateEvent] when it changes.
 */
@KaiModule
object ScoreboardData {
    /** Sidebar lines from top to bottom, with § color codes. */
    var lines: List<String> = emptyList()
        private set

    /** Sidebar lines without color codes. */
    var cleanLines: List<String> = emptyList()
        private set

    /** The scoreboard title, for example "SKYBLOCK". */
    var title: String = ""
        private set

    @HandleEvent(priority = HandleEvent.HIGHEST)
    fun onTick(event: TickEvent) {
        val newLines = fetchLines()
        if (newLines == lines) return

        val old = lines
        lines = newLines
        cleanLines = newLines.map { it.removeColor().trim() }
        ScoreboardUpdateEvent(newLines, old).post()
    }

    private fun fetchLines(): List<String> {
        val scoreboard = Minecraft.getInstance().level?.scoreboard ?: return emptyList()
        val objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR) ?: return emptyList()
        title = objective.displayName.formattedText()

        return scoreboard.listPlayerScores(objective)
            .sortedByDescending { it.value() }
            .map { entry ->
                val team = scoreboard.getPlayersTeam(entry.owner())
                val line = Component.empty()
                team?.playerPrefix?.let { line.append(it) }
                team?.playerSuffix?.let { line.append(it) }
                line.formattedText()
            }
    }
}
