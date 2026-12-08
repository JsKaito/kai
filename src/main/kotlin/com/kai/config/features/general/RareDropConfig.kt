package com.kai.config.features.general

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** The animation of the best drops (Diana, slayers and dyes), the same for all of them. */
class RareDropConfig {
    @Expose
    @ConfigOption(name = "Animation", desc = "Fly the item at the screen like a Totem of Undying.")
    @ConfigEditorBoolean
    var animation: Boolean = true

    @Expose
    @ConfigOption(name = "Sound", desc = "Play a sound with the animation.")
    @ConfigEditorBoolean
    var sound: Boolean = true

    @Expose
    @ConfigOption(name = "Volume", desc = "Volume of the sound.")
    @ConfigEditorSlider(minValue = 0.1f, maxValue = 1f, minStep = 0.05f)
    var volume: Float = 0.8f
}
