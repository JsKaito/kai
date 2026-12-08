package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorKeybind
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Like Skyblocker's item protection: protected items get a gold rhombus and can't be dropped, sold, salvaged or traded. */
class ItemProtectionConfig {
    @Expose
    @ConfigOption(
        name = "Enabled",
        desc = "Protected items show a gold rhombus and can't be dropped, sold, salvaged, auctioned or traded.",
    )
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(
        name = "Protect Key",
        desc = "Key to protect or unprotect the item in your hand or under the mouse.",
    )
    @ConfigEditorKeybind(defaultKey = -1)
    var key: Int = -1

    /** Unique ids (SkyBlock "uuid") of the protected items. */
    @Expose
    @com.kai.config.core.NotInPresets
    var protectedItems: MutableSet<String> = mutableSetOf()
}
