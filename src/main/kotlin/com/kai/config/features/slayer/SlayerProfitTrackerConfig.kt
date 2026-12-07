package com.kai.config.features.slayer

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import com.kai.data.SlayerType
import com.kai.features.slayer.SlayerProfitTracker
import com.kai.features.slayer.SlayerStat
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDraggableList
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class SlayerProfitTrackerConfig {
    @Expose
    @ConfigOption(name = "Revenant", desc = "Track Revenant in the Graveyard and Crypts.")
    @ConfigEditorBoolean
    var revenant: Boolean = true

    @Expose
    @ConfigOption(name = "Tarantula", desc = "Track Tarantula in the Spider's Den and Burning Desert.")
    @ConfigEditorBoolean
    var tarantula: Boolean = true

    @Expose
    @ConfigOption(name = "Sven", desc = "Track Sven in the Howling Cave and Ruins.")
    @ConfigEditorBoolean
    var sven: Boolean = true

    @Expose
    @ConfigOption(name = "Voidgloom", desc = "Track Voidgloom in the Void Sepulture, Bruiser Hideout and Dragon's Nest.")
    @ConfigEditorBoolean
    var voidgloom: Boolean = true

    @Expose
    @ConfigOption(name = "Inferno", desc = "Track Inferno in the Stronghold, Wasteland and Smoldering Tomb.")
    @ConfigEditorBoolean
    var inferno: Boolean = true

    @Expose
    @ConfigOption(name = "Vampire", desc = "Track Vampire in Stillgore Château and the Oubliette.")
    @ConfigEditorBoolean
    var vampire: Boolean = true

    fun isEnabled(type: SlayerType): Boolean = when (type) {
        SlayerType.REVENANT -> revenant
        SlayerType.TARANTULA -> tarantula
        SlayerType.SVEN -> sven
        SlayerType.VOID -> voidgloom
        SlayerType.INFERNO -> inferno
        SlayerType.VAMPIRE -> vampire
    }

    @Expose
    @ConfigOption(name = "Stats", desc = "Drag to sort, or hide the lines you don't want.")
    @ConfigEditorDraggableList
    var stats: MutableList<SlayerStat> = SlayerStat.defaultOrder.toMutableList()

    /**
     * Fixes saved stats lists from older versions, called after the config is loaded: drops unknown entries and,
     * when there is no divider yet, keeps the old look (the profits in Priority, the rest in Secondary).
     */
    fun fixStats() {
        @Suppress("USELESS_CAST")
        val saved = (stats as List<SlayerStat?>).filterNotNull().distinct()
        stats = if (SlayerStat.DIVIDER in saved) {
            saved.toMutableList()
        } else {
            val priority = saved.filter { it == SlayerStat.TOTAL_PROFIT || it == SlayerStat.PROFIT_PER_HOUR }
            (priority + SlayerStat.DIVIDER + (saved - priority.toSet())).toMutableList()
        }
    }

    @Expose
    @ConfigOption(name = "Shown Items", desc = "Items listed in the tracker.")
    @ConfigEditorSlider(minValue = 0f, maxValue = 20f, minStep = 1f)
    var shownItems: Int = 8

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
        val editItems: Runnable = Runnable { com.kai.features.slayer.SlayerProfitTracker.openEditor() }

        @ConfigOption(name = "Reset Session", desc = "Reset the session of the active slayer.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetSession: Runnable = Runnable { SlayerProfitTracker.resetSession() }

        @ConfigOption(name = "Reset Total", desc = "Reset the total of the active slayer.\n§cClick twice.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetTotal: Runnable = Runnable { SlayerProfitTracker.resetTotal() }
    }

    @Expose
    @ConfigLink(owner = SlayerProfitTrackerConfig::class, field = "revenant")
    val position: Position = Position(5, 5)
}
