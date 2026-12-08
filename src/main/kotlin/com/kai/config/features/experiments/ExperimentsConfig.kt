package com.kai.config.features.experiments

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import com.kai.features.experiments.ExperimentsProfitTracker
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDraggableList
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** The Experimentation Table helpers, ported from SkyHanni. */
class ExperimentsConfig {
    @Expose
    @ConfigOption(name = "Add-ons Helper", desc = "Help with Chronomatron and Ultrasequencer.")
    @Accordion
    val addons: ExperimentsAddonsConfig = ExperimentsAddonsConfig()

    @Expose
    @ConfigOption(name = "Superpairs", desc = "Help with Superpairs.")
    @Accordion
    val superpairs: ExperimentsSuperpairsConfig = ExperimentsSuperpairsConfig()

    @Expose
    @ConfigOption(name = "Experiments Profit Tracker", desc = "Track the loot of experiments.")
    @Accordion
    val profitTracker: ExperimentsProfitTrackerConfig = ExperimentsProfitTrackerConfig()
}

class ExperimentsAddonsConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Help with Chronomatron and Ultrasequencer.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(
        name = "Next Click Helper",
        desc = "Highlight the next slot to click in Chronomatron, and show every item in Ultrasequencer.",
    )
    @ConfigEditorBoolean
    var highlightNextClick: Boolean = true

    @Expose
    @ConfigOption(
        name = "Prevent Misclicks",
        desc = "Block clicks on wrong colors in Chronomatron and wrong slots in Ultrasequencer.",
    )
    @ConfigEditorBoolean
    var preventMisclicks: Boolean = true

    @Expose
    @ConfigOption(
        name = "Hide Button Tooltips",
        desc = "Hide the tooltips of the game buttons and the hidden Superpairs cards while you play.",
    )
    @ConfigEditorBoolean
    var hideItemNames: Boolean = true

    @Expose
    @ConfigOption(
        name = "Max Clicks Alert",
        desc = "Warn when you reach the most clicks that give rewards.",
    )
    @ConfigEditorBoolean
    var maxSequenceAlert: Boolean = true
}

class ExperimentsProfitTrackerConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Track the loot of experiments.")
    @ConfigEditorBoolean
    var enabled: Boolean = false

    @Expose
    @ConfigOption(name = "Stats", desc = "Drag to sort, or hide the lines you don't want.")
    @ConfigEditorDraggableList
    var stats: MutableList<com.kai.utils.tracker.ExperimentsStat> = com.kai.utils.tracker.ExperimentsStat.defaultOrder.toMutableList()

    /** Set once the Since Last Ultra-Rare Drop line was added to a saved Stats list, so hiding it later sticks. */
    @Expose
    @com.kai.config.core.NotInPresets
    var addedUltraRareStat: Boolean = false

    fun fixStats() {
        if (addedUltraRareStat) return
        addedUltraRareStat = true
        val line = com.kai.utils.tracker.ExperimentsStat.SINCE_ULTRA_RARE
        if (line in stats) return
        val at = stats.indexOf(com.kai.utils.tracker.ExperimentsStat.EXPERIMENTS_DONE)
        if (at >= 0) stats.add(at + 1, line) else stats.add(line)
    }

    @Expose
    @ConfigOption(name = "Shown Items", desc = "Items listed in the tracker.")
    @ConfigEditorSlider(minValue = 0f, maxValue = 30f, minStep = 1f)
    var shownItems: Int = 10

    @Expose
    @ConfigOption(name = "Danger Zone", desc = "Edit or reset the tracker.")
    @Accordion
    val dangerZone: DangerZone = DangerZone()

    class DangerZone {
        @ConfigOption(name = "Edit Items", desc = "Change the amount of any item by hand.")
        @ConfigEditorButton(buttonText = "Edit")
        val editItems: Runnable = Runnable { com.kai.features.experiments.ExperimentsProfitTracker.openEditor() }

        @ConfigOption(name = "Reset Session", desc = "Reset the current session.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetSession: Runnable = Runnable { ExperimentsProfitTracker.profit.resetSession() }

        @ConfigOption(name = "Reset Total", desc = "Reset the total of this profile.\n§cClick twice.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetTotal: Runnable = Runnable { ExperimentsProfitTracker.profit.resetTotal() }
    }

    @Expose
    @ConfigLink(owner = ExperimentsProfitTrackerConfig::class, field = "enabled")
    val position: Position = Position(5, 5)
}

class ExperimentsSuperpairsConfig {
    @Expose
    @ConfigOption(name = "Keep Items Visible", desc = "Keep clicked items visible so you can match them.")
    @ConfigEditorBoolean
    var keepItemsVisible: Boolean = true

    @Expose
    @ConfigOption(name = "Highlight Pairs", desc = "Highlight found pairs, known matches and cards seen once.")
    @ConfigEditorBoolean
    var highlightPairs: Boolean = true
}
