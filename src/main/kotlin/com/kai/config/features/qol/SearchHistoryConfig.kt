package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Recent searches next to the search signs of the Auction House, the Bazaar and the Museum. */
class SearchHistoryConfig {
    @Expose
    @ConfigOption(
        name = "Enabled",
        desc = "Show your recent searches next to search signs. Click one to search it again.",
    )
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Suggestions", desc = "Suggest item names while you type.")
    @ConfigEditorBoolean
    var suggestions: Boolean = true

    @Expose
    @ConfigOption(name = "History Length", desc = "How many searches are kept for each place.")
    @ConfigEditorSlider(minValue = 3f, maxValue = 25f, minStep = 1f)
    var length: Float = 10f

    /** Place (AUCTION, BAZAAR, MUSEUM, OTHER) -> its searches, the most recent first. Not shown in the config. */
    @Expose
    @com.kai.config.core.NotInPresets
    var history: MutableMap<String, MutableList<String>> = mutableMapOf()
}
