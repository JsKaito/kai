package com.kai.events.chat

import com.kai.api.event.KaiEvent
import com.kai.utils.StringUtils.formattedText
import net.minecraft.network.chat.Component

/**
 * Posted when the action bar text (above the hotbar: health, mana, defense...) changes.
 */
class ActionBarUpdateEvent(val chatComponent: Component) : KaiEvent() {
    val actionBar: String = chatComponent.formattedText()
}
