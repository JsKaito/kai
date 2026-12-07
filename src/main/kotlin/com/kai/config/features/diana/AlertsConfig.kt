package com.kai.config.features.diana

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** The titles, warnings and sounds that tell you something while you do Diana. */
class AlertsConfig {
    @Expose
    @ConfigOption(name = "Rare Mob Title", desc = "Show a title when you dig out a rare mob.")
    @ConfigEditorBoolean
    var rareMobTitle: Boolean = true

    @Expose
    @ConfigOption(name = "Rare Mob Sound", desc = "Play a sound when your party finds a rare mob.")
    @ConfigEditorBoolean
    var sound: Boolean = true

    @Expose
    @ConfigOption(name = "Cocoon Title", desc = "Show a title when you cocoon a rare mob.")
    @ConfigEditorBoolean
    var cocoonTitle: Boolean = true

    @Expose
    @ConfigOption(name = "Lootshare Notice", desc = "Show a title and play a sound when you get a lootshare.")
    @ConfigEditorBoolean
    var lootshareNotice: Boolean = true

    @Expose
    @ConfigOption(name = "Use Spade Title", desc = "Show \"Use Spade\" when a chain ends and no burrow is near.")
    @ConfigEditorBoolean
    var useSpadeTitle: Boolean = true

    @Expose
    @ConfigOption(name = "Use Spade Distance", desc = "Only show \"Use Spade\" if no burrow is within this many blocks.")
    @ConfigEditorSlider(minValue = 0f, maxValue = 150f, minStep = 1f)
    var useSpadeDistance: Float = 90f

    @Expose
    @ConfigOption(name = "No Shuriken Warning", desc = "Warn when the closest rare mob has no shuriken on it.")
    @ConfigEditorBoolean
    var noShuriken: Boolean = false
}
