package com.kai.config.features.fishing

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorText
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Warns when a fish bites and the rod has to be reeled in. Each way can be turned on or off on its own. */
class FishingHookConfig {
    @Expose
    @ConfigOption(name = "Title", desc = "Show a title when a fish bites.")
    @ConfigEditorBoolean
    var title: Boolean = true

    @Expose
    @ConfigOption(name = "Title Text", desc = "Text of the title.")
    @ConfigEditorText
    var titleText: String = "&6&lFish"

    @Expose
    @ConfigOption(name = "Sound", desc = "Play a sound when a fish bites.")
    @ConfigEditorBoolean
    var sound: Boolean = true

    @Expose
    @ConfigOption(
        name = "Bobber Stuck",
        desc = "Show a title, with its own sound, when your bobber gets caught under the water and no fish can bite.",
    )
    @ConfigEditorBoolean
    var bobberStuck: Boolean = true

    @Expose
    @ConfigOption(name = "Bobber Stuck Sound", desc = "Play a low sound with the Bobber Stuck title.")
    @ConfigEditorBoolean
    var bobberStuckSound: Boolean = true
}
