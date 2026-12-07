package com.kai.config.features.fishing

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import com.kai.features.fishing.FishingProfitTracker
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDraggableList
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class FishingProfitTrackerConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Track everything you fish up.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(
        name = "Only Items of Your Spot",
        desc = "Only count items from where you fish: water or lava, and your island.",
    )
    @ConfigEditorBoolean
    var onlySpotItems: Boolean = true

    @Expose
    @ConfigOption(name = "Stats", desc = "Drag to sort, or hide the lines you don't want.")
    @ConfigEditorDraggableList
    var stats: MutableList<com.kai.utils.tracker.FishingStat> = com.kai.utils.tracker.FishingStat.defaultOrder.toMutableList()

    @Expose
    @ConfigOption(name = "Shown Items", desc = "Items listed in the tracker.")
    @ConfigEditorSlider(minValue = 0f, maxValue = 30f, minStep = 1f)
    var shownItems: Int = 10

    @Expose
    @ConfigOption(
        name = "Ignore Big Amounts",
        desc = "Ignore items that arrive in a bigger amount than this, like a cancelled order.",
    )
    @ConfigEditorSlider(minValue = 0f, maxValue = 5000f, minStep = 50f)
    var maxItemsAtOnce: Int = 500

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
        val editItems: Runnable = Runnable { FishingProfitTracker.openEditor() }

        @ConfigOption(name = "Reset Sessions", desc = "Reset the session of every spot.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetSession: Runnable = Runnable { FishingProfitTracker.resetAllSessions() }

        @ConfigOption(name = "Reset Current Spot", desc = "Reset the total of the spot you fish in.\n§cClick twice.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetCurrent: Runnable = Runnable { FishingProfitTracker.resetCurrentTotal() }

        @ConfigOption(name = "Reset All Spots", desc = "Reset the total of every spot on this profile.\n§cClick twice.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetTotal: Runnable = Runnable { FishingProfitTracker.resetAllTotals() }
    }

    @Expose
    @ConfigLink(owner = FishingProfitTrackerConfig::class, field = "enabled")
    val position: Position = Position(5, 5)
}
