package com.kai.ui

import com.kai.ui.Render2D.drawText
import com.kai.ui.Render2D.isInside
import com.kai.ui.Render2D.roundedRect
import com.kai.utils.compat.McCompat
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent

/**
 * The search bar of the mod's screens, the same everywhere (config, icon picker…): a rounded field with a ⌕, a real
 * text cursor ([TextFieldState]: selection, Ctrl+A/C/V/X, words with Ctrl) and the window's text input turned on while
 * it is focused, so typing always reaches it.
 *
 * The screen calls [draw] every frame and passes its mouse and key events to [mouseClicked], [mouseDragged],
 * [mouseReleased], [keyPressed] and [charTyped], and [close] when it is removed. With [alwaysFocused] the bar takes
 * every key typed in the screen.
 */
class SearchBar(initial: String = "", private val alwaysFocused: Boolean = false) {
    val input = TextFieldState(initial)
    val text: String get() = input.text

    var focused: Boolean = alwaysFocused
        set(value) {
            field = value || alwaysFocused
        }

    /** Turns the window's text input on and off; off by itself when [owner] is null (the screen handles it). */
    private val textInput = McCompat.TextInput()
    private val hover = AnimatedFloat(0f, speed = 16f)
    private var box = IntArray(4)

    /** Draws the bar at [x], [y], [width] wide and [HEIGHT] tall. [owner] is the screen, for the text input. */
    fun draw(context: GuiGraphicsExtractor, x: Int, y: Int, width: Int, mouseX: Int, mouseY: Int, placeholder: String, owner: GuiEventListener?) {
        owner?.let { textInput.update(it, focused) }
        box = intArrayOf(x, y, width, HEIGHT)
        val over = isInside(mouseX.toDouble(), mouseY.toDouble(), x, y, width, HEIGHT)
        val t = hover.update(if (focused || over) 1f else 0f)
        context.roundedRect(x, y, width, HEIGHT, HEIGHT / 2, Theme.lerpColor(Theme.SURFACE, Theme.SURFACE_HOVER, t))
        context.drawText("⌕", x + 8, y + 5, Theme.TEXT_SUBTLE)
        input.draw(context, x + TEXT_X, y + 5, width - TEXT_X - 10, focused, Theme.TEXT, placeholder)
    }

    fun contains(mouseX: Double, mouseY: Double) = isInside(mouseX, mouseY, box[0], box[1], box[2], box[3])

    /** A click: on the bar it focuses it and puts the cursor there (true); anywhere else it unfocuses it (false). */
    fun mouseClicked(mouseX: Double, mouseY: Double): Boolean {
        if (!contains(mouseX, mouseY)) {
            focused = false
            return false
        }
        focused = true
        input.clickAt((mouseX - box[0] - TEXT_X).toInt())
        return true
    }

    fun mouseDragged(mouseX: Double) {
        if (focused) input.dragTo(mouseX)
    }

    fun mouseReleased() = input.release()

    /** Editing keys while focused (Escape and Enter unfocus it). True when the key was used. */
    fun keyPressed(event: KeyEvent): Boolean {
        if (!focused) return false
        if (!alwaysFocused && (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN)) {
            focused = false
            return true
        }
        return input.keyPressed(event.key(), event.modifiers())
    }

    /** A typed letter while focused. True when it was used. */
    fun charTyped(event: CharacterEvent): Boolean {
        if (!focused) return false
        if (event.isAllowedChatCharacter) input.insert(event.codepointAsString())
        return true
    }

    /** The screen was removed: the text input goes off. */
    fun close(owner: GuiEventListener) = textInput.update(owner, false)

    companion object {
        const val HEIGHT = 18
        private const val TEXT_X = 20
    }
}
