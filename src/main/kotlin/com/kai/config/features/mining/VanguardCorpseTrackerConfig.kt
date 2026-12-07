package com.kai.config.features.mining

import com.google.gson.annotations.Expose
import com.kai.config.core.DisabledBy
import com.kai.config.core.Placeholder
import com.kai.config.core.Position
import com.kai.features.mining.VanguardCorpseTracker
import com.kai.features.mining.VanguardStat
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDraggableList
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorText
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class VanguardCorpseTrackerConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Track the loot of Vanguard corpses, minus Skeleton Keys.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Show In", desc = "Where the tracker shows.")
    @ConfigEditorDropdown
    var showIn: ShowIn = ShowIn.VANGUARD_SHAFTS

    enum class ShowIn(private val displayName: String) {
        VANGUARD_SHAFTS("Vanguard Shafts"),
        MINESHAFTS_AND_TUNNELS("Mineshafts and Glacite Tunnels"),
        ;

        override fun toString() = displayName
    }

    @Expose
    @ConfigOption(name = "Stats", desc = "Drag to sort, or hide the lines you don't want.")
    @ConfigEditorDraggableList
    var stats: MutableList<VanguardStat> = VanguardStat.defaultOrder.toMutableList()

    @Expose
    @ConfigOption(name = "Shown Items", desc = "Items listed in the tracker.")
    @ConfigEditorSlider(minValue = 0f, maxValue = 30f, minStep = 1f)
    var shownItems: Int = 10

    @Expose
    @ConfigOption(name = "Paying For Warp", desc = "Coins you pay for each Vanguard warp.")
    @ConfigEditorText
    @Placeholder("1M")
    var warpPayment: String = ""

    @Expose
    @ConfigOption(name = "Leave Party After Paying", desc = "Leave the party after paying its leader.")
    @ConfigEditorBoolean
    var leavePartyAfterPaying: Boolean = false

    @Expose
    @ConfigOption(
        name = "Message Before Leaving Party",
        desc = "Sent in party chat right before leaving it. Empty sends nothing.",
    )
    @ConfigEditorText
    @DisabledBy("leavePartyAfterPaying", whenOn = false)
    var leaveMessage: String = ""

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
        val editItems: Runnable = Runnable { com.kai.features.mining.VanguardCorpseTracker.openEditor() }

        @ConfigOption(name = "Reset Session", desc = "Reset the current session.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetSession: Runnable = Runnable { VanguardCorpseTracker.resetSession() }

        @ConfigOption(name = "Reset Total", desc = "Reset the total of this profile.\n§cClick twice.")
        @ConfigEditorButton(buttonText = "Reset")
        val resetTotal: Runnable = Runnable { VanguardCorpseTracker.resetTotal() }
    }

    @Expose
    @ConfigLink(owner = VanguardCorpseTrackerConfig::class, field = "enabled")
    val position: Position = Position(5, 5)
}
