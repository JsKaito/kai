package com.kai.config.features.slayer

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class SvenSolverConfig {
    @Expose
    @ConfigOption(
        name = "Alpha Chief Solver",
        desc = "In Sven Packmaster tier V, highlight the Alpha Chief the boss possesses (the one to kill) and the boss " +
            "itself the rest of the time.",
    )
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Line", desc = "Draw a line from your crosshair to the target.")
    @ConfigEditorBoolean
    var line: Boolean = true
}
