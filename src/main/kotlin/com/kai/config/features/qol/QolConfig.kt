package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Small features that fit no other category. */
class QolConfig {
    @Expose
    @ConfigOption(name = "Visual", desc = "Fullbright, dropped item glow and things you can hide from the screen.")
    @Accordion
    val visual: VisualConfig = VisualConfig()

    class VisualConfig {
        @Expose
        @ConfigOption(name = "Fullbright", desc = "Light up everything, like Night Vision without the effect.")
        @ConfigEditorBoolean
        var fullbright: Boolean = false

        @Expose
        @ConfigOption(name = "Hide Potion Effects", desc = "Hide the potion effects next to your inventory.")
        @ConfigEditorBoolean
        var hidePotionEffects: Boolean = false

        @Expose
        @ConfigOption(name = "Hide Hyperion Explosions", desc = "Hide the explosions of Wither Impact, yours and other players'.")
        @ConfigEditorBoolean
        var hideHyperionExplosions: Boolean = false

        @Expose
        @ConfigOption(name = "Dropped Item Glow", desc = "Outline dropped items in the color of their rarity. Coins are left out.")
        @ConfigEditorBoolean
        var droppedItemGlow: Boolean = false
    }

    @Expose
    @ConfigOption(name = "Search History", desc = "Show your recent searches next to search signs.")
    @Accordion
    val searchHistory: SearchHistoryConfig = SearchHistoryConfig()

    @Expose
    @ConfigOption(name = "3D Warp Menu", desc = "Show a 3D map of the islands instead of the Fast Travel menu.")
    @Accordion
    val warpMenu: WarpMenuConfig = WarpMenuConfig()

    @Expose
    @ConfigOption(name = "Misc", desc = "Chocolate Factory and Supercraft helpers.")
    @Accordion
    val misc: MiscConfig = MiscConfig()

    class MiscConfig {
        @Expose
        @ConfigOption(name = "Chocolate Factory Shortcut", desc = "Add a button to the SkyBlock Menu that opens the Chocolate Factory.")
        @ConfigEditorBoolean
        var chocolateFactoryShortcut: Boolean = true

        @Expose
        @ConfigOption(name = "Time Tower Ready", desc = "Highlight the Time Tower in green in the Chocolate Factory when it can be activated.")
        @ConfigEditorBoolean
        var timeTowerReady: Boolean = true

        @Expose
        @ConfigOption(name = "Supercraft From Sacks", desc = "After a Supercraft, add buttons to the message that get the crafted items, or all of them, from your sacks.")
        @ConfigEditorBoolean
        var supercraftSacks: Boolean = true
    }

    @Expose
    @ConfigOption(name = "Dark Auction", desc = "A timer for the Dark Auction.")
    @Accordion
    val darkAuction: DarkAuctionConfig = DarkAuctionConfig()

    @Expose
    @ConfigOption(name = "Bits", desc = "Bits and Booster Cookie helpers.")
    @Accordion
    val bits: BitsConfig = BitsConfig()
}
