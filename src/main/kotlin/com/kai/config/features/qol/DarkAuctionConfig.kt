package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class DarkAuctionConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Show the time until the next Dark Auction.")
    @ConfigEditorBoolean
    var enabled: Boolean = false

    @Expose
    @ConfigLink(owner = DarkAuctionConfig::class, field = "enabled")
    val position: Position = Position(345, 46)
}
