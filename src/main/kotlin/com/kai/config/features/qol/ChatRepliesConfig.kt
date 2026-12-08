package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import com.kai.config.core.ObjectListEntry
import com.kai.config.core.ObjectListOption
import com.kai.config.core.Placeholder
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorText
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class ChatRepliesConfig {
    @Expose
    @com.kai.config.core.NotInPresets
    @ObjectListOption(name = "Chat Replies", desc = "Reply automatically when someone says certain words.", addText = "Add Reply")
    var replies: MutableList<ChatReply> = mutableListOf()

    class ChatReply : ObjectListEntry {
        @Expose
        @ConfigOption(name = "Name", desc = "Name of the reply, only for you.")
        @ConfigEditorText
        @Placeholder("New reply")
        var name: String = ""

        /** The on/off toggle of its card. */
        @Expose
        var enabled: Boolean = true

        override val hasToggle: Boolean get() = true
        override var toggled: Boolean
            get() = enabled
            set(value) {
                enabled = value
            }

        @Expose
        @ConfigOption(name = "Chat", desc = "Chat to listen to. The reply goes to the same chat.")
        @ConfigEditorDropdown
        var chat: ChatType = ChatType.GUILD

        @Expose
        @ConfigOption(name = "Words", desc = "Words that trigger it, separated by commas.")
        @ConfigEditorText
        var words: String = ""

        @Expose
        @ConfigOption(name = "Reply", desc = "Message or /command to send.")
        @ConfigEditorText
        var reply: String = ""

        @Expose
        @ConfigOption(name = "Cooldown", desc = "Seconds between replies.")
        @ConfigEditorSlider(minValue = 0f, maxValue = 60f, minStep = 1f)
        var cooldown: Int = 5

        override fun title(): String = name.ifBlank { "New reply" }
    }

    enum class ChatType(private val displayName: String) {
        ANY("Any"),
        GUILD("Guild"),
        PARTY("Party"),
        PRIVATE("Private Messages"),
        COOP("Co-op"),
        PUBLIC("Public"),
        ;

        override fun toString() = displayName
    }

    /** The command that sends a message to a chat; a reply starting with / is sent as it is. */
    enum class ReplyChat(val command: String?) {
        GUILD("/gc"),
        PARTY("/pc"),
        PRIVATE("/msg {player}"),
        COOP("/cc"),
        PUBLIC("/ac"),
    }
}
