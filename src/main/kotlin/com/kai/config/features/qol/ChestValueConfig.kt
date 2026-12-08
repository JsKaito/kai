package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** The value of the items of a chest, after SkyHanni's Estimated Chest Value. */
class ChestValueConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "List the value of the items in the chest you open.")
    @ConfigEditorBoolean
    var enabled: Boolean = false

    @Expose
    @ConfigOption(name = "Items Shown", desc = "How many items are listed.")
    @ConfigEditorSlider(minValue = 0f, maxValue = 54f, minStep = 1f)
    var itemToShow: Int = 15

    @Expose
    @ConfigOption(name = "Ignore Soulbound", desc = "Don't count Soulbound items.")
    @ConfigEditorBoolean
    var ignoreSoulbound: Boolean = false

    @Expose
    @ConfigOption(name = "In Storage", desc = "Also show it in the Ender Chest pages and backpacks of /storage.")
    @ConfigEditorBoolean
    var inStorage: Boolean = false

    @Expose
    @ConfigOption(name = "Show Stacks", desc = "Show the item icon before its name.")
    @ConfigEditorBoolean
    var showStacks: Boolean = true

    @Expose
    @ConfigOption(name = "Sorting Type", desc = "How the items are sorted.")
    @ConfigEditorDropdown
    var sortingType: SortingTypeEntry = SortingTypeEntry.DESCENDING

    @Expose
    @ConfigLink(owner = ChestValueConfig::class, field = "enabled")
    val position: Position = Position(107, 141)

    enum class SortingTypeEntry(private val displayName: String) {
        DESCENDING("Descending"),
        ASCENDING("Ascending"),
        ;

        override fun toString() = displayName
    }

    enum class NumberFormatEntry(private val displayName: String) {
        SHORT("Short"),
        LONG("Long"),
        ;

        override fun toString() = displayName
    }
}
