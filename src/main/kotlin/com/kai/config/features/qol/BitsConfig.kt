package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Bits and the Booster Cookie, after SkyHanni's bits options. */
class BitsConfig {
    @Expose
    @ConfigOption(name = "Available Bits on Scoreboard", desc = "Show the bits you can still claim next to your bits in the sidebar.")
    @ConfigEditorBoolean
    var scoreboardAvailable: Boolean = true

    @Expose
    @ConfigOption(name = "Bits on Cookie", desc = "Show the bits a Booster Cookie gives you.")
    @ConfigEditorBoolean
    var showBitsOnCookie: Boolean = true

    @Expose
    @ConfigOption(name = "No Bits Warning", desc = "Warn when you have no bits left to claim.")
    @ConfigEditorBoolean
    var enableWarning: Boolean = true

    @Expose
    @ConfigOption(name = "Notification Sound", desc = "Play a sound with the warning.")
    @ConfigEditorBoolean
    var notificationSound: Boolean = true

    @Expose
    @ConfigOption(name = "Bits Gain Chat Message", desc = "Send a chat message when you gain 300 bits or more at once.")
    @ConfigEditorBoolean
    var bitsGainChatMessage: Boolean = true

}
