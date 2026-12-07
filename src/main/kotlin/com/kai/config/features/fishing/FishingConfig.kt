package com.kai.config.features.fishing

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class FishingConfig {
    @Expose
    @ConfigOption(name = "Fishing Hook Alert", desc = "Know when a fish bites.")
    @Accordion
    val hook: FishingHookConfig = FishingHookConfig()

    @Expose
    @ConfigOption(name = "Rare Catches", desc = "Alerts for rare sea creatures.")
    @Accordion
    val rareCatches: RareCatchesConfig = RareCatchesConfig()

    @Expose
    @ConfigOption(name = "Fishing Profit Tracker", desc = "Track everything you fish up.")
    @Accordion
    val profitTracker: FishingProfitTrackerConfig = FishingProfitTrackerConfig()
}
