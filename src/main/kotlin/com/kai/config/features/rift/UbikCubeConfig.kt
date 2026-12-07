package com.kai.config.features.rift

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class UbikCubeConfig {
    @Expose
    @ConfigOption(name = "Timer", desc = "Show the time until Ubik's Cube is ready.")
    @ConfigEditorBoolean
    var timer: Boolean = false

    @Expose
    @ConfigOption(name = "Only When Ready", desc = "Only show it when it is ready.")
    @ConfigEditorBoolean
    var onlyWhenReady: Boolean = false

    @Expose
    @ConfigOption(name = "Chat Reminder", desc = "Remind you in chat every 2 minutes while it is ready.")
    @ConfigEditorBoolean
    var reminder: Boolean = false

    @Expose
    @ConfigLink(owner = UbikCubeConfig::class, field = "timer")
    val position: Position = Position(345, 26)
}
