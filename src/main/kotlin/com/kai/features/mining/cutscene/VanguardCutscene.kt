package com.kai.features.mining.cutscene

import com.kai.utils.compat.McCompat
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.ServerDisconnectEvent
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.api.minecraft.RenderEvents
import com.kai.events.render.CutsceneRenderEvent
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import net.minecraft.client.gui.screens.ChatScreen

/**
 * Plays [VanguardScene] when a Vanguard Corpse is opened, one corpse after another if several are opened quickly.
 *
 * Whoever starts a cutscene passes what to do once the loot has been revealed (put the loot message back in chat,
 * count the profit). That always runs: when the cutscene ends, is stopped by a world change, or fails.
 */
@KaiModule
object VanguardCutscene {
    private val config get() = Kai.config.rngAnimations.animations.vanguardCorpse

    private class Request(val haul: CorpseHaul, val onFinish: () -> Unit)

    private val queue = ArrayDeque<Request>()
    private var current: Request? = null
    /** The cutscene playing now. While there is one, the HUD, chat and overlays are hidden. */
    private var scene: VanguardScene? = null
        set(value) {
            field = value
            RenderEvents.cutsceneActive = value != null
        }

    val isEnabled: Boolean get() = config.enabled

    init {
        // Escape during the cutscene skips it: the reveal (profit message, tracker) still happens right away
        RenderEvents.skipCutscene = {
            if (scene != null) finishCurrent()
        }
    }

    /** Plays the cutscene for [haul], after the ones already waiting. [onFinish] runs once the reveal is over. */
    fun play(haul: CorpseHaul, onFinish: () -> Unit = {}) {
        queue.addLast(Request(haul, onFinish))
        if (current == null) startNext()
    }

    private fun startNext() {
        val next = queue.removeFirstOrNull() ?: return
        current = next
        try {
            // A chat being typed would cover the cutscene: close it (it cannot be opened again until the end)
            if (McCompat.currentScreen() is ChatScreen) McCompat.setScreen(null)
            scene = VanguardScene(next.haul, config.speed.coerceIn(0.5f, 2f), sounds = true)
        } catch (e: Throwable) {
            // Never leave a request stuck as "playing": the loot message must still come back to chat
            Kai.logger.error("Vanguard cutscene could not start", e)
            ChatUtils.error("The Vanguard animation could not start and was skipped.")
            finishCurrent()
        }
    }

    private fun finishCurrent() {
        val request = current ?: return
        current = null
        scene = null
        // The chat was hidden from before the cutscene: everything comes back at once, as if nothing played
        RenderEvents.showChatNow()
        runCatching(request.onFinish).onFailure { Kai.logger.error("Vanguard cutscene finish failed", it) }
        startNext()
    }

    @HandleEvent(priority = HandleEvent.LOWEST)
    fun onRender(event: CutsceneRenderEvent) {
        val scene = scene ?: return
        try {
            scene.render(event.context)
        } catch (e: Throwable) {
            Kai.logger.error("Vanguard cutscene failed", e)
            ChatUtils.error("The Vanguard animation hit an error and was skipped.")
            finishCurrent()
            return
        }
        if (scene.finished) finishCurrent()
    }

    /** Also ends the cutscene when nothing draws it, for example with the HUD hidden (F1). */
    @HandleEvent
    fun onTick(event: TickEvent) {
        if (scene?.finished == true) finishCurrent()
    }

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) = finishAll()

    @HandleEvent
    fun onDisconnect(event: ServerDisconnectEvent) = finishAll()

    /** Ends every cutscene now, still running what each one does at its end. */
    fun finishAll() {
        val pending = listOfNotNull(current) + queue
        queue.clear()
        current = null
        scene = null
        RenderEvents.showChatNow()
        for (request in pending) {
            runCatching(request.onFinish).onFailure { Kai.logger.error("Vanguard cutscene finish failed", it) }
        }
    }
}
