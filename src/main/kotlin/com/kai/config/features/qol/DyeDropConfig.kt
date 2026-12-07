package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** The animation itself (and its sound) is set in General > Rare Drop Animation. */
class DyeDropConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Fly any dye you get at the screen like a Totem of Undying.")
    @ConfigEditorBoolean
    var enabled: Boolean = true
}
