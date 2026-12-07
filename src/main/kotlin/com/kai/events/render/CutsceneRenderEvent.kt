package com.kai.events.render

import com.kai.api.event.KaiEvent
import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * Posted every frame instead of [GuiRenderEvent] while a cutscene owns the screen
 * ([com.kai.api.minecraft.RenderEvents.cutsceneActive]): the vanilla HUD and the mod's overlays are hidden then.
 */
class CutsceneRenderEvent(val context: GuiGraphicsExtractor) : KaiEvent()
