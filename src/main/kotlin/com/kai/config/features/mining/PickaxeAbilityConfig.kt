package com.kai.config.features.mining

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class PickaxeAbilityConfig {
    @Expose
    @ConfigOption(name = "Display", desc = "Show the time until your pickaxe ability is ready.")
    @ConfigEditorBoolean
    var display: Boolean = true

    @Expose
    @ConfigOption(name = "Ready Sound", desc = "Play a sound when it is ready.")
    @ConfigEditorBoolean
    var sound: Boolean = true

    @Expose
    @ConfigOption(name = "Volume", desc = "Volume of the sound.")
    @ConfigEditorSlider(minValue = 0.1f, maxValue = 1f, minStep = 0.05f)
    var volume: Float = 0.8f

    @Expose
    @ConfigLink(owner = PickaxeAbilityConfig::class, field = "display")
    val position: Position = Position(345, 26)
}
