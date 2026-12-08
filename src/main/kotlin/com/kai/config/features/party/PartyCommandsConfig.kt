package com.kai.config.features.party

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Party features: the invite sound, and commands party members type in party chat. Leader commands only run when you lead the party. */
class PartyCommandsConfig {
    @Expose
    @ConfigOption(name = "Invite Sound", desc = "Play a sound when you get a party invite.")
    @Accordion
    @com.kai.config.core.Independent
    val inviteSound: com.kai.config.features.qol.PartyInviteSoundConfig = com.kai.config.features.qol.PartyInviteSoundConfig()

    @Expose
    @ConfigOption(name = "Party Commands", desc = "Answer commands your party types in chat.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Utility", desc = "Commands to manage the party.")
    @Accordion
    val utility: Utility = Utility()

    @Expose
    @ConfigOption(name = "Profit", desc = "Commands about your trackers.")
    @Accordion
    val profitCommands: Profit = Profit()

    @Expose
    @ConfigOption(name = "Diana", desc = "Commands about Diana.")
    @Accordion
    val diana: Diana = Diana()

    class Utility {
        @Expose
        @ConfigOption(name = "!warp / !w", desc = "Warp the party when you are the leader.")
        @ConfigEditorBoolean
        var warp: Boolean = true

        @Expose
        @ConfigOption(name = "!pt", desc = "Give the party to whoever asks, when you are the leader.")
        @ConfigEditorBoolean
        var transfer: Boolean = false

        @Expose
        @ConfigOption(name = "!ptw", desc = "Like !pt, and warp once you get the party.")
        @ConfigEditorBoolean
        var transferWarp: Boolean = false

        @Expose
        @ConfigOption(name = "!allinv", desc = "Toggle All Invite when you are the leader.")
        @ConfigEditorBoolean
        var allInvite: Boolean = false

        @Expose
        @ConfigOption(name = "!pme", desc = "Invite whoever asks again if they leave, when you are the leader.")
        @ConfigEditorBoolean
        var inviteBack: Boolean = true

        @Expose
        @ConfigOption(name = "!coords", desc = "Send your coordinates.")
        @ConfigEditorBoolean
        var coords: Boolean = true

        @Expose
        @ConfigOption(name = "!ping", desc = "Send your ping.")
        @ConfigEditorBoolean
        var ping: Boolean = true

        @Expose
        @ConfigOption(name = "!tps", desc = "Send the server TPS.")
        @ConfigEditorBoolean
        var tps: Boolean = true
    }

    class Profit {
        @Expose
        @ConfigOption(name = "!profit", desc = "Send your profit: !profit diana or !profit fishing.")
        @ConfigEditorBoolean
        var profit: Boolean = true
    }

    class Diana {
        @Expose
        @ConfigOption(name = "!burrows", desc = "Send the burrows you dig per hour.")
        @ConfigEditorBoolean
        var burrows: Boolean = true

        @Expose
        @ConfigOption(name = "!shame", desc = "Send a shame count: manticore, wool, chimera, looting or relic.")
        @ConfigEditorBoolean
        var shame: Boolean = true

        @Expose
        @ConfigOption(name = "!mobs", desc = "Send the mobs you dug out this event: inquisitor, manticore, king or sphinx.")
        @ConfigEditorBoolean
        var mobs: Boolean = true

        @Expose
        @ConfigOption(name = "!drops", desc = "Send the drops of this event: manticore, wool, chimera, looting or relic.")
        @ConfigEditorBoolean
        var drops: Boolean = true

        @Expose
        @ConfigOption(name = "!chances / !lschances", desc = "Send your Diana drop chances, or the lootshare ones.")
        @ConfigEditorBoolean
        var chances: Boolean = false
    }
}
