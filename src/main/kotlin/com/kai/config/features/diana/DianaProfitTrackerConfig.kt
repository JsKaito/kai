package com.kai.config.features.diana

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import com.kai.features.diana.DianaProfitTracker
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDraggableList
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class DianaProfitTrackerConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Track the loot of your Griffin burrows.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Stats", desc = "Drag to sort, or hide the lines you don't want.")
    @ConfigEditorDraggableList
    var stats: MutableList<com.kai.utils.tracker.DianaStat> = com.kai.utils.tracker.DianaStat.defaultOrder.toMutableList()

    @Expose
    @ConfigOption(name = "Shown Items", desc = "Items listed in the tracker.")
    @ConfigEditorSlider(minValue = 0f, maxValue = 30f, minStep = 1f)
    var shownItems: Int = 10

    class DangerZone {
        @ConfigOption(name = "Edit Items", desc = "Change the amount of any item by hand.")
        @ConfigEditorButton(buttonText = "Edit")
        val editItems: Runnable = Runnable { DianaProfitTracker.openEditor() }

        @ConfigOption(name = "Reset Session", desc = "Reset the current session.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetSession: Runnable = Runnable { DianaProfitTracker.profit.resetSession() }

        @ConfigOption(name = "Reset Event", desc = "Reset this event.\n§cClick twice.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetTotal: Runnable = Runnable { DianaProfitTracker.profit.resetTotal(DianaProfitTracker.mayorData()) }
    }

    @Expose
    @ConfigOption(name = "Show In Menus", desc = "Also show the tracker while a menu or your inventory is open.")
    @ConfigEditorBoolean
    var inMenus: Boolean = false

    @Expose
    @ConfigOption(name = "Danger Zone", desc = "Edit or reset the tracker.")
    @Accordion
    val dangerZone: DangerZone = DangerZone()

    @Expose
    @ConfigLink(owner = DianaProfitTrackerConfig::class, field = "enabled")
    val position: Position = Position(5, 5)
}
