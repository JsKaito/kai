package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class RngMeterWarningConfig {
    @Expose
    @ConfigOption(name = "Warning", desc = "Warn when the selected item of an RNG meter reaches 50%.")
    @ConfigEditorBoolean
    var enabled: Boolean = false

    @Expose
    @ConfigOption(name = "Warning Sound", desc = "Play a sound with the warning.")
    @ConfigEditorBoolean
    var sound: Boolean = true

    @Expose
    @ConfigOption(name = "Fractions", desc = "Also show the odds of every RNG meter item as a fraction.")
    @ConfigEditorBoolean
    @com.kai.config.core.Independent
    var rngMeterFractions: Boolean = true
}
