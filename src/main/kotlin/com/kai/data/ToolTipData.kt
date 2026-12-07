package com.kai.data

import com.kai.events.inventory.ToolTipEvent
import com.kai.module.KaiModule
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback

/**
 * Posts [ToolTipEvent] whenever Minecraft builds an item tooltip.
 */
@KaiModule
object ToolTipData {
    init {
        ItemTooltipCallback.EVENT.register { stack, _, _, lines ->
            ToolTipEvent(stack, lines).post()
        }
    }
}
