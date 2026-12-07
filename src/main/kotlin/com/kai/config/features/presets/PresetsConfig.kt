package com.kai.config.features.presets

import com.google.gson.JsonObject
import com.google.gson.annotations.Expose
import com.kai.config.core.ObjectListEntry
import com.kai.config.core.ObjectListOption
import com.kai.config.core.Placeholder
import com.kai.features.presets.PresetsManager
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorText
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/**
 * Sets of settings the user can switch between. The presets of the user are on top, the ready-made ones below, which can
 * only be loaded.
 */
class PresetsConfig {
    @ConfigOption(name = "Import Preset", desc = "Create a preset from a code someone shared.")
    @ConfigEditorButton(buttonText = "Import")
    val importButton: Runnable = Runnable { PresetsManager.importFromClipboard() }

    @Expose
    @ObjectListOption(
        name = "Custom Presets",
        desc = "Your own presets.",
        addText = "New Preset",
    )
    var custom: MutableList<CustomPreset> = mutableListOf()

    @ObjectListOption(name = "Default Presets", desc = "Ready-made presets you can load.", canAdd = false)
    val defaults: MutableList<DefaultPreset> = PresetsManager.defaultPresets().toMutableList()

    /** A preset of the user: it holds every setting as it was when it was saved. */
    class CustomPreset : ObjectListEntry {
        @Expose
        @ConfigOption(name = "Name", desc = "Name of the preset.")
        @ConfigEditorText
        @Placeholder("New preset")
        var name: String = ""

        /** All the settings, except the presets themselves. Null until saved once. */
        @Expose
        var data: JsonObject? = null

        @ConfigOption(name = "Save", desc = "Save your current settings in this preset.")
        @ConfigEditorButton(buttonText = "Save")
        val saveButton: Runnable = Runnable { PresetsManager.save(this) }

        @ConfigOption(name = "Load", desc = "Load the settings of this preset.")
        @ConfigEditorButton(buttonText = "Load")
        val loadButton: Runnable = Runnable { PresetsManager.load(this) }

        @ConfigOption(name = "Share", desc = "Copy a code of this preset that others can import.")
        @ConfigEditorButton(buttonText = "Share")
        val shareButton: Runnable = Runnable { PresetsManager.share(this) }

        override fun title(): String = name.ifBlank { "New preset" }

        override fun subtitle(): String = if (data == null) "empty" else ""

        override fun onCreated() {
            name = PresetsManager.freshName()
            data = PresetsManager.snapshot()
        }
    }

    /** A ready-made preset: only [load][PresetsManager.loadDefault]. It is not saved, it is made each time the mod starts. */
    class DefaultPreset(val label: String, private val summary: String, val build: () -> JsonObject) : ObjectListEntry {
        @ConfigOption(name = "Load", desc = "Load the settings of this preset.")
        @ConfigEditorButton(buttonText = "Load")
        val loadButton: Runnable = Runnable { PresetsManager.loadDefault(this) }

        override val canDelete: Boolean get() = false

        override fun title(): String = label

        override fun subtitle(): String = summary
    }
}
