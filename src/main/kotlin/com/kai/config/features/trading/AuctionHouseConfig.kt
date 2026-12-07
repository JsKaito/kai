package com.kai.config.features.trading

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Your BIN auctions: the lowest BIN price when creating one, and warnings when someone lists the same item cheaper. */
class AuctionHouseConfig {

    @Expose
    @ConfigOption(
        name = "Undercut In Description",
        desc = "Show in Manage Auctions if each auction is the lowest BIN or undercut.",
    )
    @ConfigEditorBoolean
    var undercutLore: Boolean = true

    @Expose
    @ConfigOption(name = "Highlight Sold", desc = "Mark your sold auctions in green in Manage Auctions.")
    @ConfigEditorBoolean
    var highlightSold: Boolean = true

    @Expose
    @ConfigOption(
        name = "Warn Below NPC Price",
        desc = "Hold the price sign of a new auction when its price is below what an NPC pays for the item, until Done is pressed again.",
    )
    @ConfigEditorBoolean
    var warnBelowNpc: Boolean = true


    @Expose
    @ConfigOption(name = "Price Per Item", desc = "Show the price of each item of a stacked auction under its price.")
    @ConfigEditorBoolean
    var pricePerItem: Boolean = true

    @Expose
    @ConfigOption(
        name = "Highlight Best Value",
        desc = "Mark in green the BIN auction with the lowest price per item among the auctions of the same item on the page.",
    )
    @ConfigEditorBoolean
    var highlightBestValue: Boolean = true
}
