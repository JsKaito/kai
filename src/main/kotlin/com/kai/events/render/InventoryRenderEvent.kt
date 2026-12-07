package com.kai.events.render

import com.kai.api.event.KaiEvent
import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * Posted every frame while the player's own inventory (E) is open, after it is drawn. Overlays that should
 * also be visible in the inventory, like SkyHanni's trackers, draw here too.
 */
class InventoryRenderEvent(val context: GuiGraphicsExtractor) : KaiEvent()
