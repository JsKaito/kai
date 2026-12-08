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
    @ConfigOption(name = "Price Per Item", desc = "Show the price of each item of a stacked auction under its price.")
    @ConfigEditorBoolean
    var pricePerItem: Boolean = true

    @Expose
    @ConfigOption(
        name = "Best Value Dot",
        desc = "Mark with a gold dot the BIN auction with the lowest price per item among the auctions of the same item on the page.",
    )
    @ConfigEditorBoolean
    var bestValueDot: Boolean = false

    @Expose
    @ConfigOption(
        name = "Warn Below NPC Price",
        desc = "Hold the price sign of a new auction when its price is below what an NPC pays for the item, until Done is pressed again.",
    )
    @ConfigEditorBoolean
    var warnBelowNpc: Boolean = true

    @Expose
    @ConfigOption(name = "Warn Low Listing", desc = "Warn when a new BIN auction costs much less than the lowest BIN or the raw craft cost of the item. Hold Ctrl to confirm anyway.")
    @ConfigEditorBoolean
    var warnLowListing: Boolean = true

    @Expose
    @ConfigOption(name = "Warn Overpaying", desc = "Warn when a BIN purchase or an instant buy costs over 50% more than the usual price. Items whose enchantments or upgrades add value are skipped. Hold Ctrl to buy anyway.")
    @ConfigEditorBoolean
    var warnOverpay: Boolean = true
}
