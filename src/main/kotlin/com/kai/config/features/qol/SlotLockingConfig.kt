package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorKeybind
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Like NotEnoughUpdates' slot locking and slot binding, for the slots of your inventory. */
class SlotLockingConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Locked slots can't be clicked, moved or dropped. Linked slots swap with Shift+Click.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(
        name = "Lock Key",
        desc = "Press it on a slot to lock it. Hold it and let go on a hotbar slot to link them.",
    )
    @ConfigEditorKeybind(defaultKey = -1)
    var key: Int = -1

    /** Inventory indexes: 0-8 hotbar, 9-35 inventory, 36-39 armor, 40 off hand. */
    @Expose
    @com.kai.config.core.NotInPresets
    var lockedSlots: MutableSet<Int> = mutableSetOf()

    /** Inventory slot (9-35) -> hotbar slot (0-8) it is linked to. */
    @Expose
    @com.kai.config.core.NotInPresets
    var links: MutableMap<Int, Int> = mutableMapOf()
}
