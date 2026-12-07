package com.kai.config.features.mining

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class MineshaftPityConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Show your Mineshaft pity.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigLink(owner = MineshaftPityConfig::class, field = "enabled")
    val position: Position = Position(345, 90)
}
