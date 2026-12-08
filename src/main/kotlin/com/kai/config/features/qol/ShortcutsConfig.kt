package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import com.kai.config.core.ObjectListEntry
import com.kai.config.core.ObjectListOption
import com.kai.utils.compat.McCompat
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorKeybind
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorText
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Aliases (a short command that runs another one) and shortcuts (a key that runs a command). */
class ShortcutsConfig {
    @Expose
    @com.kai.config.core.NotInPresets
    @ObjectListOption(
        name = "Aliases",
        desc = "Short commands that run another one.",
        addText = "Add Alias",
    )
    var aliases: MutableList<Alias> = mutableListOf()

    @Expose
    @com.kai.config.core.NotInPresets
    @ObjectListOption(name = "Shortcuts", desc = "Keys that run a command.", addText = "Add Shortcut")
    var shortcuts: MutableList<Shortcut> = mutableListOf()

    class Alias : ObjectListEntry {
        @Expose
        @ConfigOption(name = "Alias", desc = "The short command you type.")
        @ConfigEditorText
        var alias: String = ""

        @Expose
        @ConfigOption(name = "Command", desc = "Command it runs.")
        @ConfigEditorText
        var command: String = ""

        @Expose
        var enabled: Boolean = true

        override val hasToggle: Boolean get() = true
        override var toggled: Boolean
            get() = enabled
            set(value) {
                enabled = value
            }

        override fun title(): String =
            if (alias.isBlank()) "New alias" else "/${alias.trim().removePrefix("/")} → /${command.trim().removePrefix("/")}"
    }

    class Shortcut : ObjectListEntry {
        @Expose
        @ConfigOption(name = "Key", desc = "Key that runs it.")
        @ConfigEditorKeybind(defaultKey = -1)
        var key: Int = -1

        @Expose
        @ConfigOption(name = "Command", desc = "Command it runs.")
        @ConfigEditorText
        var command: String = ""

        @Expose
        var enabled: Boolean = true

        override val hasToggle: Boolean get() = true
        override var toggled: Boolean
            get() = enabled
            set(value) {
                enabled = value
            }

        override fun title(): String =
            if (command.isBlank()) "New shortcut" else "${McCompat.keyName(key)} → /${command.trim().removePrefix("/")}"
    }
}
