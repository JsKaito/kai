package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** The map that replaces Hypixel's Fast Travel menu. */
class WarpMenuConfig {
    @Expose
    @ConfigOption(
        name = "Enabled",
        desc = "Open a 3D map of the islands instead of Hypixel's Fast Travel menu. Click an island to warp there.",
    )
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(
        name = "Hide Locked Warps",
        desc = "Hide the warps you haven't unlocked instead of showing them in gray.",
    )
    @ConfigEditorBoolean
    var hideLocked: Boolean = false

    @Expose
    @ConfigOption(
        name = "Always Show Warps",
        desc = "Show the warps of every island all the time.",
    )
    @ConfigEditorBoolean
    var alwaysShowAllWarps: Boolean = true

    @Expose
    @ConfigOption(
        name = "Solid Color Background",
        desc = "Use a plain dark color behind the islands instead of the nebulas.",
    )
    @ConfigEditorBoolean
    var solidBackground: Boolean = false

    @Expose
    @ConfigOption(name = "Hover Outline", desc = "Draw a thin white outline around the island under the mouse.")
    @ConfigEditorBoolean
    var hoverOutline: Boolean = true
}
