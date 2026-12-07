package com.kai.config.features.gui

import com.google.gson.annotations.Expose
import com.kai.ui.Theme
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class ThemeConfig {
    @Expose
    @ConfigOption(name = "Accent Color", desc = "Color of buttons and highlights in the mod's menus.")
    @ConfigEditorDropdown
    var accent: Theme.Accent = Theme.Accent.CYAN

    @Expose
    @ConfigOption(name = "Background Opacity", desc = "How dark the background of widgets is.")
    @ConfigEditorSlider(minValue = 0f, maxValue = 100f, minStep = 5f)
    var overlayBackgroundOpacity: Int = 0

    @Expose
    @ConfigOption(name = "Text Shadow", desc = "Draw a shadow under the text of widgets.")
    @ConfigEditorDropdown
    var textShadowStyle: TextShadow = TextShadow.SHADOW

    /** Minecraft's three text styles: plain, the normal drop shadow, and the outline of glowing sign text. */
    enum class TextShadow(private val displayName: String) {
        NONE("No Shadow"),
        SHADOW("Shadow"),
        FULL("Full Shadow"),
        ;

        override fun toString() = displayName
    }

    /** A value this version does not know is read as null: use the default. (The old on/off "textShadow" is not read.) */
    fun fixTextShadow() {
        @Suppress("SENSELESS_COMPARISON", "USELESS_CAST")
        if ((textShadowStyle as TextShadow?) == null) textShadowStyle = TextShadow.SHADOW
        @Suppress("SENSELESS_COMPARISON", "USELESS_CAST")
        if ((accent as Theme.Accent?) == null) accent = Theme.Accent.CYAN
    }
}
