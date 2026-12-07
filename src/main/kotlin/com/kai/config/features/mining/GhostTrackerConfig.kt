package com.kai.config.features.mining

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import com.kai.features.mining.GhostTracker
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDraggableList
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class GhostTrackerConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Track the drops and coins of ghosts in the Mist.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Stats", desc = "Drag to sort, or hide the lines you don't want.")
    @ConfigEditorDraggableList
    var stats: MutableList<com.kai.utils.tracker.GhostStat> = com.kai.utils.tracker.GhostStat.defaultOrder.toMutableList()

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
        val editItems: Runnable = Runnable { com.kai.features.mining.GhostTracker.openEditor() }

        @ConfigOption(name = "Reset Session", desc = "Reset the current session.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetSession: Runnable = Runnable { GhostTracker.profit.resetSession() }

        @ConfigOption(name = "Reset Total", desc = "Reset the total of this profile.\n§cClick twice.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetTotal: Runnable = Runnable { GhostTracker.profit.resetTotal() }
    }

    @Expose
    @ConfigLink(owner = GhostTrackerConfig::class, field = "enabled")
    val position: Position = Position(5, 5)
}
