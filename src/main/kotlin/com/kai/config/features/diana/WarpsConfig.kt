package com.kai.config.features.diana

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** The warps the burrow warp helper can pick. A warp you turn off is never suggested. */
class WarpsConfig {
    @Expose
    @ConfigOption(name = "Hub", desc = "Allow /warp hub.")
    @ConfigEditorBoolean
    var hub: Boolean = true

    @Expose
    @ConfigOption(name = "Castle", desc = "Allow /warp castle.")
    @ConfigEditorBoolean
    var castle: Boolean = true

    @Expose
    @ConfigOption(name = "Crypt", desc = "Allow /warp crypt.")
    @ConfigEditorBoolean
    var crypt: Boolean = true

    @Expose
    @ConfigOption(name = "Dark Auction", desc = "Allow /warp da.")
    @ConfigEditorBoolean
    var darkAuction: Boolean = true

    @Expose
    @ConfigOption(name = "Museum", desc = "Allow /warp museum.")
    @ConfigEditorBoolean
    var museum: Boolean = true

    @Expose
    @ConfigOption(name = "Wizard", desc = "Allow /warp wizard.")
    @ConfigEditorBoolean
    var wizard: Boolean = true

    @Expose
    @ConfigOption(name = "Stonks", desc = "Allow /warp stonks.")
    @ConfigEditorBoolean
    var stonks: Boolean = true

    @Expose
    @ConfigOption(name = "Taylor", desc = "Allow /warp taylor.")
    @ConfigEditorBoolean
    var taylor: Boolean = false
}
