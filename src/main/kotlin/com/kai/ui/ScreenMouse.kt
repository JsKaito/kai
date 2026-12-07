package com.kai.ui

import com.kai.Kai
import com.kai.utils.compat.McCompat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The mouse in menus, for what the mod draws over them (inventory buttons, panels by the signs, its own screens).
 * Handlers get every press, release and wheel turn first, before the menu, and say whether they used it; a used press
 * keeps its release for the same handler, so the menu never sees half a click.
 */
object ScreenMouse {
    interface Handler {
        /** A button went down ([pressed]) or up at [x], [y] (GUI pixels). True when it was used. */
        fun onButton(screen: Screen, x: Double, y: Double, button: Int, pressed: Boolean): Boolean = false

        /** The wheel turned by [amount] (up is positive) at [x], [y]. True when it was used. */
        fun onScroll(screen: Screen, x: Double, y: Double, amount: Double): Boolean = false
    }

    private val handlers = CopyOnWriteArrayList<Handler>()

    /** Which handler used the press of each button, so it gets the release too. */
    private val owners = HashMap<Int, Handler>()

    fun register(handler: Handler) {
        handlers += handler
    }

    /** The mouse position in GUI pixels. */
    fun position(): Pair<Double, Double> {
        val minecraft = Minecraft.getInstance()
        val window = minecraft.window
        return minecraft.mouseHandler.getScaledXPos(window) to minecraft.mouseHandler.getScaledYPos(window)
    }

    @JvmStatic
    fun onButton(button: Int, action: Int): Boolean {
        val screen = McCompat.currentScreen()
        val pressed = action == 1
        if (screen == null) {
            owners.clear()
            return false
        }
        val (x, y) = position()
        if (!pressed) {
            val owner = owners.remove(button) ?: return false
            safely { owner.onButton(screen, x, y, button, false) }
            return true
        }
        for (handler in handlers) {
            if (safely { handler.onButton(screen, x, y, button, true) }) {
                owners[button] = handler
                return true
            }
        }
        return false
    }

    @JvmStatic
    fun onScroll(amount: Double): Boolean {
        val screen = McCompat.currentScreen() ?: return false
        val (x, y) = position()
        return handlers.any { safely { it.onScroll(screen, x, y, amount) } }
    }

    private inline fun safely(block: () -> Boolean): Boolean = try {
        block()
    } catch (e: Throwable) {
        Kai.logger.error("Mouse handler failed", e)
        false
    }
}
