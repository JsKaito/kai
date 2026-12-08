package com.kai.events.inventory

import com.kai.api.event.KaiEvent
import com.kai.utils.StringUtils.formattedText
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

/**
 * Posted when an item tooltip is built. Change [toolTip] to add, edit or remove lines.
 */
class ToolTipEvent(val itemStack: ItemStack, val toolTip: MutableList<Component>) : KaiEvent() {
    /** The tooltip lines as strings with § color codes. */
    val lines: List<String> get() = toolTip.map { it.formattedText() }

    fun addLine(text: String) {
        toolTip.add(Component.literal(com.kai.utils.Lang.tr(text)))
    }

    fun insertLine(index: Int, text: String) {
        toolTip.add(index.coerceIn(0, toolTip.size), Component.literal(com.kai.utils.Lang.tr(text)))
    }

    fun clear() = toolTip.clear()
}
