package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Prices added at the bottom of item tooltips. */
class ItemPricesConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Show the prices of an item in its tooltip.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Bazaar Prices", desc = "Show the buy order and sell offer prices of bazaar items.")
    @ConfigEditorBoolean
    var bazaar: Boolean = true

    @Expose
    @ConfigOption(name = "Lowest BIN", desc = "Show the cheapest Buy It Now of auction items.")
    @ConfigEditorBoolean
    var lowestBin: Boolean = true

    @Expose
    @ConfigOption(
        name = "5-Day Average",
        desc = "Show the average price of the last 5 days in gray.",
    )
    @ConfigEditorBoolean
    var averagePrice: Boolean = true

    @Expose
    @ConfigOption(
        name = "Rounded Prices",
        desc = "Write prices short, like §e1.25M§7 instead of §e1,254,321§7.",
    )
    @ConfigEditorBoolean
    var roundPrices: Boolean = true

    @Expose
    @ConfigOption(
        name = "Estimated Value",
        desc = "Show the value of the item with everything applied to it: enchants, books, gems, stars...",
    )
    @ConfigEditorBoolean
    var estimatedValue: Boolean = true

    @Expose
    @ConfigOption(name = "Value Breakdown", desc = "List what each part of the estimated value is worth.")
    @ConfigEditorBoolean
    var breakdown: Boolean = false

    @Expose
    @ConfigOption(
        name = "Stack Value On Shift",
        desc = "Hold Shift to see the price of the whole stack.",
    )
    @ConfigEditorBoolean
    var stackOnShift: Boolean = true

    @Expose
    @ConfigOption(name = "NPC Price", desc = "Also show what an NPC pays.")
    @ConfigEditorBoolean
    var npcPrice: Boolean = false
}
