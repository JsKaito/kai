package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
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
    @ConfigOption(name = "NPC Price", desc = "Also show what an NPC pays.")
    @ConfigEditorBoolean
    var npcPrice: Boolean = false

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
        desc = "Write prices in short form.",
    )
    @ConfigEditorBoolean
    var roundPrices: Boolean = true

    @Expose
    @ConfigOption(
        name = "Stack Value On Shift",
        desc = "Hold Shift to see the price of the whole stack.",
    )
    @ConfigEditorBoolean
    var stackOnShift: Boolean = true

    @Expose
    @ConfigOption(
        name = "Estimated Value",
        desc = "Show the value of the item with everything applied to it.",
    )
    @ConfigEditorBoolean
    var estimatedValue: Boolean = true

    @Expose
    @ConfigOption(name = "Value Breakdown", desc = "List what each part of the estimated value is worth.")
    @ConfigEditorBoolean
    var breakdown: Boolean = true

    @Expose
    @ConfigOption(name = "Price Breakdown On Shift", desc = "Show the value breakdown only while Shift is held.")
    @ConfigEditorBoolean
    var breakdownOnShift: Boolean = true

    @Expose
    @ConfigOption(
        name = "Raw Craft Cost",
        desc = "Show what an item costs to craft from scratch, buying or crafting each ingredient, whichever is cheaper: " +
            "once with instant buys and once with buy orders.",
    )
    @ConfigEditorBoolean
    var rawCraftCost: Boolean = true

    @ConfigOption(
        name = "Craft Helper",
        desc = "Plan a craft: search an item, set how many times to craft it, and get a shopping list and a checklist. " +
            "Also with /crafthelper.",
    )
    @ConfigEditorButton(buttonText = "Open")
    val craftHelperButton: Runnable = Runnable { com.kai.features.qol.CraftHelper.openFromConfig() }

    /** The "Cheapest Way" button of the Craft Helper; set there, not in the config. */
    @Expose
    var craftHelperCheapest: Boolean = false
}
