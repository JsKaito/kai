package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import com.kai.config.core.IconPicker
import com.kai.config.core.ObjectListEntry
import com.kai.config.core.ObjectListOption
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorText
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Buttons in a row above and below the inventory, each running a command. */
class InventoryButtonsConfig {
    @Expose
    @ConfigOption(
        name = "Buttons per Row",
        desc = "How many buttons fit in each row. A row always goes from one side of the inventory to the other.",
    )
    @ConfigEditorSlider(minValue = 6f, maxValue = 12f, minStep = 1f)
    var buttonsPerRow: Float = 9f

    @Expose
    @ObjectListOption(
        name = "Inventory Buttons",
        desc = "Buttons above and below your inventory that run a command.",
        addText = "Add Button",
    )
    var buttons: MutableList<InventoryButton> = mutableListOf()

    class InventoryButton : ObjectListEntry {
        @Expose
        @ConfigOption(name = "Command", desc = "Command it runs.")
        @ConfigEditorText
        var command: String = ""

        @Expose
        @ConfigOption(name = "Icon", desc = "Item shown on the button. Click to pick one.")
        @IconPicker
        var icon: String = ""

        /** The row and place it was moved to (from the left); null = the first free place, one after another. */
        @Expose
        var row: Row? = null

        @Expose
        var slot: Int? = null

        @Expose
        var enabled: Boolean = true

        override val hasToggle: Boolean get() = true
        override var toggled: Boolean
            get() = enabled
            set(value) {
                enabled = value
            }

        override fun title(): String = if (command.isBlank()) "New button" else "/${command.trim().removePrefix("/")}"
    }

    enum class Row(private val displayName: String) {
        TOP("Above"),
        BOTTOM("Below"),
        ;

        override fun toString() = displayName
    }
}
