package com.kai.config.features.mining

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import com.kai.features.mining.CrystalNucleusTracker
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDraggableList
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class CrystalNucleusTrackerConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Track the loot of Nucleus runs, minus the Jungle Key and the Precursor Apparatus.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Show Outside Nucleus", desc = "Show it anywhere in the Crystal Hollows.")
    @ConfigEditorBoolean
    var showOutsideNucleus: Boolean = false

    @Expose
    @ConfigOption(name = "Profit Per Run", desc = "Send the profit of each run in chat.")
    @ConfigEditorBoolean
    var profitPerRun: Boolean = true

    @Expose
    @ConfigOption(name = "Stats", desc = "Drag to sort, or hide the lines you don't want.")
    @ConfigEditorDraggableList
    var stats: MutableList<com.kai.utils.tracker.NucleusStat> = com.kai.utils.tracker.NucleusStat.defaultOrder.toMutableList()

    @Expose
    @ConfigOption(name = "Shown Items", desc = "Items listed in the tracker.")
    @ConfigEditorSlider(minValue = 0f, maxValue = 30f, minStep = 1f)
    var shownItems: Int = 10

    @Expose
    @ConfigOption(name = "Show In Menus", desc = "Also show the tracker while a menu or your inventory is open.")
    @ConfigEditorBoolean
    var inMenus: Boolean = false

    @Expose
    @ConfigOption(name = "Danger Zone", desc = "Edit or reset the tracker.")
    @Accordion
    val dangerZone: DangerZone = DangerZone()

    class DangerZone {
        @ConfigOption(name = "Edit Items", desc = "Change the amount of any item by hand.")
        @ConfigEditorButton(buttonText = "Edit")
        val editItems: Runnable = Runnable { com.kai.features.mining.CrystalNucleusTracker.openEditor() }

        @ConfigOption(name = "Reset Session", desc = "Reset the current session.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetSession: Runnable = Runnable { CrystalNucleusTracker.profit.resetSession() }

        @ConfigOption(name = "Reset Total", desc = "Reset the total of this profile.\n§cClick twice.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetTotal: Runnable = Runnable { CrystalNucleusTracker.profit.resetTotal() }
    }

    @Expose
    @ConfigLink(owner = CrystalNucleusTrackerConfig::class, field = "enabled")
    val position: Position = Position(5, 5)
}
