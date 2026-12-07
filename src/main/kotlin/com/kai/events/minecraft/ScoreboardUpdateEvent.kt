package com.kai.events.minecraft

import com.kai.api.event.KaiEvent

/**
 * Posted when the sidebar scoreboard changes. Lines are ordered top to bottom and keep their § color codes.
 */
class ScoreboardUpdateEvent(
    val lines: List<String>,
    val oldLines: List<String>,
) : KaiEvent() {
    val added: List<String> get() = lines - oldLines.toSet()
    val removed: List<String> get() = oldLines - lines.toSet()
}
