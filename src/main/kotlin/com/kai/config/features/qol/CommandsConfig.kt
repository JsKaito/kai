package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Commands you set up yourself: aliases, keys and automatic chat replies. */
class CommandsConfig {
    @Expose
    @ConfigOption(
        name = "Tab Completion",
        desc = "Complete item names with TAB in §e/ahs§7, §e/bz§7 and §e/gfs§7, and contacts in §e/call§7.",
    )
    @ConfigEditorBoolean
    var tabCompletion: Boolean = true

    @Expose
    @ConfigOption(name = "Aliases & Shortcuts", desc = "Short commands and command keys.")
    @Accordion
    val shortcuts: ShortcutsConfig = ShortcutsConfig()

    @Expose
    @ConfigOption(name = "Chat Replies", desc = "Reply automatically to words in chat.")
    @Accordion
    val chatReplies: ChatRepliesConfig = ChatRepliesConfig()
}
