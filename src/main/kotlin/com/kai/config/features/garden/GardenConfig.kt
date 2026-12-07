package com.kai.config.features.garden

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class GardenConfig {
    @Expose
    @ConfigOption(name = "Visitor Rewards", desc = "Warn when a visitor offers a rare reward.")
    @Accordion
    val visitorRewards: VisitorRewardsConfig = VisitorRewardsConfig()
}
