package com.kai.config.features.foraging

import com.google.gson.annotations.Expose
import com.kai.config.features.mining.HotfConfig
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class ForagingConfig {
    @Expose
    @ConfigOption(name = "Heart of the Forest", desc = "Help to level up your /hotf perks.")
    @Accordion
    val hotf: HotfConfig = HotfConfig()
}
