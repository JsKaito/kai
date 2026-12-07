package com.kai.api.minecraft

import com.kai.utils.compat.McCompat
import com.kai.Kai
import com.kai.events.render.CutsceneRenderEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.module.KaiModule
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import com.kai.events.render.WorldRenderEvent
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import com.kai.events.render.ContainerRenderEvent
import net.minecraft.resources.Identifier

/**
 * Adds a HUD layer that posts [GuiRenderEvent] every frame, and posts [InventoryRenderEvent] while the
 * player's own inventory is open.
 *
 * While [cutsceneActive] is true the whole vanilla HUD is hidden (hotbar, health, action bar, chat, scoreboard,
 * titles, boss bars...) and so are the mod's own overlays: only [CutsceneRenderEvent] is posted. That keeps the
 * cutscene readable and stops the chat or the action bar from giving its outcome away.
 */
@KaiModule
object RenderEvents {
    @Volatile
    var cutsceneActive: Boolean = false

    /** The chat is also hidden until this time (System.currentTimeMillis), from before a cutscene starts. */
    @Volatile
    private var chatHiddenUntil = 0L

    /** Hides the chat for the next [millis], for example while a loot message arrives before its cutscene. */
    fun hideChatFor(millis: Long) {
        chatHiddenUntil = System.currentTimeMillis() + millis
    }

    /** Shows the chat again right away, when a cutscene ends or is skipped. */
    fun showChatNow() {
        chatHiddenUntil = 0L
    }

    /** Whether the chat cannot be seen or opened right now: during a cutscene, or just before one. */
    fun isChatBlocked(): Boolean = cutsceneActive || System.currentTimeMillis() < chatHiddenUntil

    private fun hidden(id: Identifier): Boolean =
        cutsceneActive || (id == VanillaHudElements.CHAT && System.currentTimeMillis() < chatHiddenUntil)

    private val hiddenDuringCutscene = listOf(
        VanillaHudElements.CROSSHAIR,
        VanillaHudElements.SPECTATOR_MENU,
        VanillaHudElements.HOTBAR,
        VanillaHudElements.ARMOR_BAR,
        VanillaHudElements.HEALTH_BAR,
        VanillaHudElements.FOOD_BAR,
        VanillaHudElements.AIR_BAR,
        VanillaHudElements.MOUNT_HEALTH,
        VanillaHudElements.INFO_BAR,
        VanillaHudElements.EXPERIENCE_LEVEL,
        VanillaHudElements.HELD_ITEM_TOOLTIP,
        VanillaHudElements.SPECTATOR_TOOLTIP,
        VanillaHudElements.MOB_EFFECTS,
        VanillaHudElements.BOSS_BAR,
        VanillaHudElements.DEMO_TIMER,
        VanillaHudElements.SCOREBOARD,
        VanillaHudElements.OVERLAY_MESSAGE,
        VanillaHudElements.TITLE_AND_SUBTITLE,
        VanillaHudElements.CHAT,
        VanillaHudElements.PLAYER_LIST,
        VanillaHudElements.SUBTITLES,
    )

    init {
        LevelRenderEvents.COLLECT_SUBMITS.register { context ->
            val camera = McCompat.camera()
            com.kai.utils.render.WorldProjection.update(
                camera.position(),
                camera.rotation(),
                context.levelState().cameraRenderState.projectionMatrix,
            )
            WorldRenderEvent(
                context.poseStack(),
                context.submitNodeCollector(),
                camera.position(),
                camera.rotation(),
                Minecraft.getInstance().deltaTracker.getGameTimeDeltaPartialTick(true),
            ).post()
        }
        HudElementRegistry.attachElementBefore(
            VanillaHudElements.SLEEP,
            Identifier.fromNamespaceAndPath(Kai.MOD_ID, "gui_render_layer"),
            RenderEvents::renderHud,
        )
        for (id in hiddenDuringCutscene) {
            HudElementRegistry.replaceElement(id) { original ->
                HudElement { context, tickCounter -> if (!hidden(id)) original.extractRenderState(context, tickCounter) }
            }
        }
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen is AbstractContainerScreen<*> && screen !is InventoryScreen) {
                ScreenEvents.afterExtract(screen).register { _, context, _, _, _ ->
                    ContainerRenderEvent(screen, context).post()
                }
            }
            if (screen !is InventoryScreen) return@register
            ScreenEvents.afterExtract(screen).register { _, context, _, _, _ ->
                InventoryRenderEvent(context).post()
            }
        }
    }

    /**
     * Draws only the cutscene, called by the mod's GuiRenderMixin instead of the whole HUD while [cutsceneActive].
     * Drawn even with the HUD hidden (F1), so a cutscene always plays out.
     */
    fun renderCutscene(context: GuiGraphicsExtractor) {
        CutsceneRenderEvent(context).post()
    }

    /** What to do when the player asks to skip the cutscene (Escape). Set by the cutscene that is playing. */
    @Volatile
    var skipCutscene: (() -> Unit)? = null

    /** Called when Escape is pressed during a cutscene, instead of opening the pause menu. */
    fun requestSkip() {
        skipCutscene?.invoke()
    }

    private fun renderHud(context: GuiGraphicsExtractor, tickCounter: DeltaTracker) {
        if (McCompat.isHudHidden()) return
        if (cutsceneActive) CutsceneRenderEvent(context).post() else GuiRenderEvent(context).post()
    }
}
