package com.kai.ui

import com.kai.api.event.HandleEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.module.KaiModule
import com.kai.utils.SimpleTimeMark
import net.minecraft.client.Minecraft
import kotlin.math.roundToInt

/**
 * On-screen titles in the middle of the screen, like Minecraft's /title: a big title and a smaller subtitle that fade in,
 * stay and fade out. Drawn by the mod itself, so it works the same in every version and needs no game API.
 * Only one shows at a time; a new one replaces the old.
 */
@KaiModule
object TitleDisplay {
    private var title = ""
    private var subtitle = ""
    private var start = SimpleTimeMark.farPast()
    private var fadeInMs = 0L
    private var stayMs = 0L
    private var fadeOutMs = 0L
    private var scale = 4f

    /**
     * @param title The big text, with § codes.
     * @param subtitle The text under it, or null.
     * @param fadeInTicks Ticks (1/20 s) to fade in.
     * @param stayTicks Ticks fully shown.
     * @param fadeOutTicks Ticks to fade out.
     * @param scale Size of the title; 4 is the normal one and the subtitle is half of it.
     */
    fun show(title: String, subtitle: String? = null, fadeInTicks: Int = 10, stayTicks: Int = 40, fadeOutTicks: Int = 10, scale: Float = 4f) {
        this.scale = scale
        this.title = title
        this.subtitle = subtitle.orEmpty()
        fadeInMs = fadeInTicks * 50L
        stayMs = stayTicks * 50L
        fadeOutMs = fadeOutTicks * 50L
        start = SimpleTimeMark.now()
    }

    fun clear() {
        title = ""
        subtitle = ""
        start = SimpleTimeMark.farPast()
    }

    @HandleEvent
    fun onRender(event: GuiRenderEvent) {
        if (title.isEmpty() || start.isFarPast()) return
        val elapsed = start.passedSince().inWholeMilliseconds
        val total = fadeInMs + stayMs + fadeOutMs
        if (elapsed > total) {
            clear()
            return
        }
        val alpha = when {
            elapsed < fadeInMs -> elapsed.toFloat() / fadeInMs.coerceAtLeast(1)
            elapsed < fadeInMs + stayMs -> 1f
            else -> 1f - (elapsed - fadeInMs - stayMs).toFloat() / fadeOutMs.coerceAtLeast(1)
        }.coerceIn(0f, 1f)
        // Text with an alpha under 4 is drawn solid by the game
        val argb = (((alpha * 255).roundToInt()).coerceAtLeast(5) shl 24) or 0xFFFFFF
        val context = event.context
        val font = Minecraft.getInstance().font
        val centerX = context.guiWidth() / 2f
        val centerY = context.guiHeight() / 2f

        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(centerX, centerY - 10f)
        pose.scale(scale, scale)
        context.text(font, title, -font.width(title) / 2, -10, argb, true)
        pose.popMatrix()

        if (subtitle.isNotEmpty()) {
            pose.pushMatrix()
            pose.translate(centerX, centerY - 10f)
            pose.scale(scale / 2, scale / 2)
            context.text(font, subtitle, -font.width(subtitle) / 2, 5, argb, true)
            pose.popMatrix()
        }
    }
}
