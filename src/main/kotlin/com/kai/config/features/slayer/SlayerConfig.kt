package com.kai.config.features.slayer

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class SlayerConfig {
    @Expose
    @ConfigOption(name = "Profit Tracker", desc = "Track the loot of slayer bosses.")
    @Accordion
    val profitTracker: SlayerProfitTrackerConfig = SlayerProfitTrackerConfig()

    @Expose
    @ConfigOption(name = "Sven T5 Solver", desc = "Shows which Alpha Chief of Sven Packmaster tier V is possessed.")
    @Accordion
    val svenSolver: SvenSolverConfig = SvenSolverConfig()
}
