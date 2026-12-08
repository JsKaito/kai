package com.kai.config.features.general

import com.google.gson.annotations.Expose
import com.kai.config.core.DisabledBy
import com.kai.data.ItemPriceApi
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class GeneralConfig {
    @Expose
    @ConfigOption(name = "Language", desc = "The language of the mod.")
    @ConfigEditorDropdown
    var language: com.kai.utils.Lang.Language = com.kai.utils.Lang.Language.ENGLISH

    @Expose
    @ConfigOption(name = "Ironman Mode", desc = "Use NPC prices everywhere, and hide bazaar and auction prices.")
    @ConfigEditorBoolean
    var ironmanMode: Boolean = false

    @Expose
    @ConfigOption(name = "Price Source", desc = "Which price the mod uses.")
    @ConfigEditorDropdown
    @DisabledBy("ironmanMode")
    var priceSource: ItemPriceApi.PriceSource = ItemPriceApi.PriceSource.SELL_OFFER

    /** A price source saved by an older version that no longer exists (Ironman, None) is read as null: reset it. */
    fun fixPriceSource() {
        @Suppress("SENSELESS_COMPARISON", "USELESS_CAST")
        if ((priceSource as ItemPriceApi.PriceSource?) == null) priceSource = ItemPriceApi.PriceSource.SELL_OFFER
    }
}
