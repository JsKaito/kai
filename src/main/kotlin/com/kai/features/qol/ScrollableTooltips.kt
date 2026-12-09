package com.kai.features.qol

import com.kai.Kai
import com.kai.mixin.AbstractContainerScreenAccessor
import com.kai.module.KaiModule
import com.kai.ui.ScreenMouse
import com.kai.utils.compat.McCompat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.inventory.Slot
import org.joml.Vector2ic

/**
 * Holding the Scroll Key (Alt by default) over an item, the mouse wheel moves its tooltip up and down, so a description taller than the screen can
 * be read to the end (and any other one moved out of the way, even off the screen). It starts again from the top for each item.
 */
@KaiModule
object ScrollableTooltips {
    private val enabled get() = Kai.config.inventory.tooltips.scrollableTooltips

    /** Where the tooltip is scrolled to, and where it is shown (it glides there). */
    private var offset = 0
    private var shown = 0.0
    private var lastFrame = 0L
    private var lastSlot: Slot? = null
    private var lastHeight = -1

    init {
        ScreenMouse.register(object : ScreenMouse.Handler {
            override fun onScroll(screen: Screen, x: Double, y: Double, amount: Double): Boolean {
                if (!enabled || !McCompat.isKeyDown(Kai.config.inventory.tooltips.scrollKey)) return false
                if (screen !is AbstractContainerScreen<*>) return false
                val hovered = (screen as AbstractContainerScreenAccessor).`kai$getHoveredSlot`() ?: return false
                if (!hovered.hasItem()) return false
                // Wheel up shows what is above (the tooltip goes down), wheel down what is below
                offset += (amount * STEP).toInt()
                return true
            }
        })
    }

    /**
     * How far down the tooltip is drawn now (negative: up). It is applied to the whole drawing of the tooltip (see
     * GuiGraphicsExtractorTooltipMixin) and not to its position, because mods like Stfu clamp the position to the screen.
     */
    @JvmStatic
    fun shift(): Float {
        if (!enabled || shown == 0.0) return 0f
        val screen = McCompat.currentScreen() as? AbstractContainerScreen<*> ?: return 0f
        val slot = (screen as AbstractContainerScreenAccessor).`kai$getHoveredSlot`()
        return if (slot != null && slot === lastSlot) shown.toFloat() else 0f
    }

    /** Keeps the scroll up to date each frame a tooltip is placed; the tooltip itself is moved by [shift]. */
    @JvmStatic
    fun adjust(position: Vector2ic, screenHeight: Int, tooltipWidth: Int, tooltipHeight: Int): Vector2ic {
        if (!enabled) return position
        val screen = McCompat.currentScreen() as? AbstractContainerScreen<*>
        val slot = screen?.let { (it as AbstractContainerScreenAccessor).`kai$getHoveredSlot`() }
        if (slot !== lastSlot || tooltipHeight != lastHeight) {
            lastSlot = slot
            lastHeight = tooltipHeight
            offset = 0
            shown = 0.0
        }
        val now = System.nanoTime()
        val dt = if (lastFrame == 0L) 0.0 else ((now - lastFrame) / 1e9).coerceAtMost(0.1)
        lastFrame = now
        if (offset == 0 && shown == 0.0) return position
        // It moves freely past the edges of the screen, up or down; the limit is only far enough off that a few turns
        // of the wheel still bring it back
        val limit = screenHeight + tooltipHeight
        offset = offset.coerceIn(-limit, limit)
        shown += (offset - shown) * (1 - kotlin.math.exp(-dt * 18))
        if (kotlin.math.abs(offset - shown) < 0.5) shown = offset.toDouble()
        return position
    }

    private const val STEP = 18
}
