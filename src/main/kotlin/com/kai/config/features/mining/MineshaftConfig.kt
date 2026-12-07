package com.kai.config.features.mining

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Glacite Mineshafts: corpse waypoints and sharing them, after SkyHanni's and Skyblocker's corpse locators. */
class MineshaftConfig {
    @Expose
    @ConfigOption(name = "Mineshaft Pity", desc = "Your Mineshaft pity on screen.")
    @Accordion
    val pity: MineshaftPityConfig = MineshaftPityConfig()

    @Expose
    @ConfigOption(
        name = "Mineshaft Info",
        desc = "When you enter a mineshaft, say its type, the corpses in it and how many keys you have for each. Keys are " +
            "counted in your inventory, sacks, Ender Chest and backpacks; open those once so they are known.",
    )
    @ConfigEditorBoolean
    var mineshaftInfo: Boolean = true

    @Expose
    @ConfigOption(name = "Info Title", desc = "Also show the mineshaft and your keys as a title.")
    @ConfigEditorBoolean
    var infoTitle: Boolean = true

    @Expose
    @ConfigOption(name = "Info to Party", desc = "Also send the mineshaft and its corpses to party chat.")
    @ConfigEditorBoolean
    var infoParty: Boolean = false

    @Expose
    @ConfigOption(
        name = "Corpse Waypoints",
        desc = "Mark a corpse with a waypoint of its color once you see it.",
    )
    @ConfigEditorBoolean
    var corpseWaypoints: Boolean = true

    @Expose
    @ConfigOption(
        name = "Possible Corpses",
        desc = "Mark the places where corpses can be in this kind of mineshaft. A place goes away once you find its corpse, " +
            "or get close and there is none.",
    )
    @ConfigEditorBoolean
    var possibleSpots: Boolean = true

    @Expose
    @ConfigOption(name = "Auto Share", desc = "Send each corpse you find to party chat right away, when you are in a party.")
    @ConfigEditorBoolean
    var autoShare: Boolean = false

    @Expose
    @ConfigOption(
        name = "Party Corpses",
        desc = "Put a waypoint on the corpses your party shares in chat, also from SkyHanni and Skyblocker.",
    )
    @ConfigEditorBoolean
    var partyCorpses: Boolean = true

    @Expose
    @ConfigOption(name = "Hide Looted", desc = "Remove the waypoint of a corpse once it is looted, instead of turning it green.")
    @ConfigEditorBoolean
    var hideLooted: Boolean = false

    @Expose
    @ConfigOption(name = "Entrance & Ladder", desc = "Mark the entrance of the mineshaft and the bottom of its ladder.")
    @ConfigEditorBoolean
    var entrance: Boolean = true
}
