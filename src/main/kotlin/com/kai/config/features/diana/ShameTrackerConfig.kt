package com.kai.config.features.diana

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import com.kai.features.diana.ShameTracker
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class ShameTrackerConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Count your rare mobs since each best drop.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Show In Menus", desc = "Also show the tracker while a menu or your inventory is open.")
    @ConfigEditorBoolean
    var inMenus: Boolean = false

    @ConfigOption(name = "Reset", desc = "Reset both counters.")
    @ConfigEditorButton(buttonText = "Reset")
    val reset: Runnable = Runnable { ShameTracker.reset() }

    @Expose
    @ConfigLink(owner = ShameTrackerConfig::class, field = "enabled")
    val position: Position = Position(5, 150)
}
