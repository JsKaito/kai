package com.kai.config.features.gui

import com.google.gson.annotations.Expose
import com.kai.config.core.gui.GuiEditManager
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorKeybind
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class GuiConfig {
    @ConfigOption(name = "Edit GUI Locations", desc = "Move and resize the mod's widgets.")
    @ConfigEditorButton(buttonText = "Edit")
    val positions: Runnable = Runnable { GuiEditManager.openEditor() }

    @Expose
    @ConfigOption(name = "Open Key", desc = "Key to open the GUI editor.")
    @ConfigEditorKeybind(defaultKey = -1)
    var openKey: Int = -1

    @Expose
    @ConfigOption(name = "Kai Main Menu", desc = "Replace Minecraft's main menu with Kai's, with a button to join Hypixel.")
    @io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
    var mainMenu: Boolean = true

    @Expose
    @ConfigOption(name = "Theme", desc = "Colors of the mod's menus and widgets.")
    @Accordion
    val theme: ThemeConfig = ThemeConfig()

    /** Where the user moved the panels next to menus (by panel id), and their size. */
    @Expose
    var panels: MutableMap<String, PanelLayout> = mutableMapOf()

    class PanelLayout {
        @Expose var dx: Int = 0

        @Expose var dy: Int = 0

        @Expose var scale: Float = 1f
    }
}
