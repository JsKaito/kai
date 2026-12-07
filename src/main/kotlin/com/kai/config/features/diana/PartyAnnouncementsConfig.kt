package com.kai.config.features.diana

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorText
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Everything the mod tells the party in chat while you do Diana. */
class PartyAnnouncementsConfig {
    @Expose
    @ConfigOption(name = "Announce Rare Mobs", desc = "Tell your party right away where a rare mob you find is, and when it dies.")
    @ConfigEditorBoolean
    var share: Boolean = true

    @Expose
    @ConfigOption(name = "Announce Cocoon", desc = "Tell your party when you cocoon an Inquisitor, Manticore, King or Sphinx.")
    @ConfigEditorBoolean
    var announceCocoon: Boolean = true
}
