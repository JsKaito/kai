package com.kai.events.render

import com.kai.api.event.KaiEvent
import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * Posted every frame while the HUD is drawn. Draw overlays here, usually with
 * [com.kai.config.core.Position.renderStrings].
 */
class GuiRenderEvent(val context: GuiGraphicsExtractor) : KaiEvent()
