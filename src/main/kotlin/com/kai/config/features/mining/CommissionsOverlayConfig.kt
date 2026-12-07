package com.kai.config.features.mining

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class CommissionsOverlayConfig {
    @Expose
    @ConfigOption(
        name = "Enabled",
        desc = "Show the commissions of the island you are on.",
    )
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Progress Bar", desc = "Show a progress bar for each commission.")
    @ConfigEditorBoolean
    var progressBar: Boolean = true

    @Expose
    @ConfigLink(owner = CommissionsOverlayConfig::class, field = "enabled")
    val position: Position = Position(5, 150)
}
