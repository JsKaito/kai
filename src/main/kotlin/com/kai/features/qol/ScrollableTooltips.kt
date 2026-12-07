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
import org.joml.Vector2i
import org.joml.Vector2ic

/**
 * Holding Alt over an item, the mouse wheel moves its tooltip up and down, so a description taller than the screen can
 * be read to the end. It starts again from the top for each item.
 */
@KaiModule
object ScrollableTooltips {
    private val enabled get() = Kai.config.qol.misc.scrollableTooltips

    private var offset = 0
    private var lastSlot: Slot? = null
    private var lastHeight = -1

    init {
        ScreenMouse.register(object : ScreenMouse.Handler {
            override fun onScroll(screen: Screen, x: Double, y: Double, amount: Double): Boolean {
                if (!enabled || !Minecraft.getInstance().hasAltDown()) return false
                if (screen !is AbstractContainerScreen<*>) return false
                val hovered = (screen as AbstractContainerScreenAccessor).`kai$getHoveredSlot`() ?: return false
                if (!hovered.hasItem()) return false
                // Wheel up shows what is above (the tooltip goes down), wheel down what is below
                offset += (amount * STEP).toInt()
                return true
            }
        })
    }

    /** The tooltip's place [position], moved by the scroll when it is taller than the screen. */
    @JvmStatic
    fun adjust(position: Vector2ic, screenHeight: Int, tooltipWidth: Int, tooltipHeight: Int): Vector2ic {
        if (!enabled) return position
        val screen = McCompat.currentScreen() as? AbstractContainerScreen<*>
        val slot = screen?.let { (it as AbstractContainerScreenAccessor).`kai$getHoveredSlot`() }
        if (slot !== lastSlot || tooltipHeight != lastHeight) {
            lastSlot = slot
            lastHeight = tooltipHeight
            offset = 0
        }
        if (offset == 0 || tooltipHeight <= screenHeight - 2 * MARGIN) return position
        // From the top of the tooltip at the top of the screen to its bottom at the bottom of the screen
        val top = MARGIN
        val bottom = screenHeight - tooltipHeight - MARGIN
        val y = (position.y() + offset).coerceIn(bottom, top)
        offset = y - position.y()
        return Vector2i(position.x(), y)
    }

    private const val STEP = 12
    private const val MARGIN = 4
}
