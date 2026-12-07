package com.kai.events.chat

import com.kai.api.event.CancellableKaiEvent
import com.kai.utils.StringUtils.formattedText
import com.kai.utils.StringUtils.removeColor
import net.minecraft.network.chat.Component

/**
 * Posted for every chat message from the server. Cancel it to hide the message.
 * [message] keeps the § color codes, [cleanMessage] has none.
 */
class ChatMessageEvent(val chatComponent: Component) : CancellableKaiEvent() {
    val message: String = chatComponent.formattedText()
    val cleanMessage: String = message.removeColor()

    /** Set to show this text instead of the message, in the same place of the chat. */
    var replacement: Component? = null
}
