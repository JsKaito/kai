package com.kai.config.features.rng

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class VanguardAnimationConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Play an animation when you open a Vanguard corpse.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Speed Multiplier", desc = "How fast the animation plays.")
    @ConfigEditorSlider(minValue = 0.5f, maxValue = 2f, minStep = 0.1f)
    var speed: Float = 1f

    /** Older versions saved the speed in percent (50-200): read it as a multiplier. */
    fun fixSpeed() {
        if (speed > 2f) speed = (speed / 100f).coerceIn(0.5f, 2f)
        if (speed < 0.5f) speed = 1f
    }
}
