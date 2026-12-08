package com.kai.config.features.mining

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class ForgeHudConfig {
    @Expose
    @ConfigOption(
        name = "Enabled",
        desc = "Show your Forge slots and their time left. Open the Forge, or turn on the Forges widget in /tablist, to fill it.",
    )
    @ConfigEditorBoolean
    var enabled: Boolean = false

    @Expose
    @ConfigOption(name = "Show In Menus", desc = "Also show it while a menu is open.")
    @ConfigEditorBoolean
    var inMenus: Boolean = true

    @Expose
    @ConfigOption(name = "Finished Message", desc = "Send a chat message when the Forge finishes.")
    @ConfigEditorBoolean
    @com.kai.config.core.Independent
    var finishedMessage: Boolean = true

    @Expose
    @ConfigLink(owner = ForgeHudConfig::class, field = "enabled")
    val position: Position = Position(5, 100)
}
