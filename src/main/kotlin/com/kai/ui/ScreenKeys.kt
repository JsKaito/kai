package com.kai.ui

import com.kai.Kai
import com.kai.utils.compat.McCompat
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The keyboard in menus, for text the mod types in its panels over them (like a price alert in the bazaar). Handlers
 * get every key press and typed letter first, before the menu, and say whether they used it.
 */
object ScreenKeys {
    interface Handler {
        /** A key went down (or repeats). True when it was used. */
        fun onKey(screen: Screen, event: KeyEvent): Boolean = false

        /** A letter was typed. True when it was used. */
        fun onChar(screen: Screen, event: CharacterEvent): Boolean = false
    }

    private val handlers = CopyOnWriteArrayList<Handler>()

    fun register(handler: Handler) {
        handlers += handler
    }

    /** Called by the keyboard mixin; true cancels the key. */
    @JvmStatic
    fun onKey(action: Int, event: KeyEvent): Boolean {
        if (action == 0) return false
        val screen = McCompat.currentScreen() ?: return false
        return handlers.any { safely { it.onKey(screen, event) } }
    }

    /** Called by the keyboard mixin; true cancels the letter. */
    @JvmStatic
    fun onChar(event: CharacterEvent): Boolean {
        val screen = McCompat.currentScreen() ?: return false
        return handlers.any { safely { it.onChar(screen, event) } }
    }

    private inline fun safely(block: () -> Boolean): Boolean = try {
        block()
    } catch (e: Throwable) {
        Kai.logger.error("Key handler failed", e)
        false
    }
}
