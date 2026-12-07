package com.kai.ui

import com.kai.ui.Render2D.font
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * The text, cursor and selection of a one-line text field, for the mod's own screens (config search, text options,
 * icon picker search). Behaves like a normal search bar:
 * - ← → move the cursor (with Ctrl, a word at a time), Home / End jump to the start / end; with Shift they select
 * - a click puts the cursor at that letter; Shift+click selects up to it, a double click selects the word,
 *   dragging the mouse selects
 * - typing, Backspace, Delete and Ctrl+V work at the cursor, replacing the selection; Ctrl+Backspace / Ctrl+Delete
 *   remove a word
 * - Ctrl+A selects everything, Ctrl+C copies and Ctrl+X cuts the selection
 * Long text scrolls sideways so the cursor is always visible.
 */
class TextFieldState(initial: String = "") {
    var text: String = initial
        private set
    var cursor: Int = initial.length
        private set

    /** The other end of the selection; equal to [cursor] when nothing is selected. */
    private var anchor: Int = cursor

    val hasSelection: Boolean get() = anchor != cursor
    private val selectionStart: Int get() = minOf(anchor, cursor)
    private val selectionEnd: Int get() = maxOf(anchor, cursor)

    /** First letter shown, when the text is wider than the field. */
    private var scroll = 0

    /** Where the text was last drawn, to turn mouse positions into letters while dragging. */
    private var drawnX = 0
    private var mouseSelecting = false
    private var lastClickTime = 0L
    private var lastClickIndex = -1

    /** Called after every change of the text. */
    var onChange: (String) -> Unit = {}

    fun set(value: String) {
        if (value == text) return
        text = value
        cursor = cursor.coerceIn(0, text.length)
        anchor = cursor
        scroll = scroll.coerceIn(0, text.length)
    }

    private fun change(value: String, newCursor: Int) {
        text = value
        cursor = newCursor.coerceIn(0, value.length)
        anchor = cursor
        onChange(value)
    }

    /** Removes the selection, if any. True when something was removed. */
    private fun deleteSelection(): Boolean {
        if (!hasSelection) return false
        val start = selectionStart
        change(text.removeRange(start, selectionEnd), start)
        return true
    }

    fun insert(value: String) {
        val clean = value.filter { it >= ' ' && it != '\u007f' }
        if (clean.isEmpty()) return
        val start = selectionStart
        val withoutSelection = text.removeRange(start, selectionEnd)
        change(withoutSelection.substring(0, start) + clean + withoutSelection.substring(start), start + clean.length)
    }

    /** Handles editing and moving keys. True when the key was used. */
    fun keyPressed(key: Int, modifiers: Int): Boolean {
        val ctrl = modifiers and InputConstants.MOD_CONTROL != 0
        val shift = modifiers and InputConstants.MOD_SHIFT != 0
        when (key) {
            InputConstants.KEY_LEFT -> when {
                hasSelection && !shift && !ctrl -> move(selectionStart, false)
                else -> move(if (ctrl) wordStart(cursor) else cursor - 1, shift)
            }
            InputConstants.KEY_RIGHT -> when {
                hasSelection && !shift && !ctrl -> move(selectionEnd, false)
                else -> move(if (ctrl) wordEnd(cursor) else cursor + 1, shift)
            }
            InputConstants.KEY_HOME -> move(0, shift)
            InputConstants.KEY_END -> move(text.length, shift)
            InputConstants.KEY_BACKSPACE -> if (!deleteSelection() && cursor > 0) {
                val from = if (ctrl) wordStart(cursor) else cursor - 1
                change(text.removeRange(from, cursor), from)
            }
            InputConstants.KEY_DELETE -> if (!deleteSelection() && cursor < text.length) {
                change(text.removeRange(cursor, if (ctrl) wordEnd(cursor) else cursor + 1), cursor)
            }
            InputConstants.KEY_A -> if (ctrl) selectAll() else return false
            InputConstants.KEY_V -> if (ctrl) insert(Minecraft.getInstance().keyboardHandler.clipboard) else return false
            InputConstants.KEY_C -> if (ctrl) copySelection() else return false
            InputConstants.KEY_X -> if (ctrl) {
                copySelection()
                deleteSelection()
            } else {
                return false
            }
            else -> return false
        }
        return true
    }

    fun selectAll() {
        anchor = 0
        cursor = text.length
    }

    private fun copySelection() {
        if (hasSelection) Minecraft.getInstance().keyboardHandler.clipboard = text.substring(selectionStart, selectionEnd)
    }

    /** Moves the cursor; with [select] the selection grows or shrinks, otherwise it is cleared. */
    private fun move(position: Int, select: Boolean) {
        cursor = position.coerceIn(0, text.length)
        if (!select) anchor = cursor
    }

    private fun wordStart(from: Int): Int {
        var i = from
        while (i > 0 && text[i - 1] == ' ') i--
        while (i > 0 && text[i - 1] != ' ') i--
        return i
    }

    private fun wordEnd(from: Int): Int {
        var i = from
        while (i < text.length && text[i] == ' ') i++
        while (i < text.length && text[i] != ' ') i++
        return i
    }

    /** The letter closest to [relativeX] pixels after the start of the drawn text. */
    private fun indexAt(relativeX: Int): Int {
        var x = 0
        for (i in scroll until text.length) {
            val w = font.width(text[i].toString())
            if (relativeX < x + w / 2) return i
            x += w
        }
        return text.length
    }

    /**
     * A click [relativeX] pixels after the start of the drawn text: the cursor goes to the closest letter, Shift
     * selects up to it, and a second click on the same letter soon after selects the word. Dragging after it selects
     * ([dragTo]).
     */
    fun clickAt(relativeX: Int) {
        val index = indexAt(relativeX)
        val now = System.currentTimeMillis()
        val shift = Minecraft.getInstance().hasShiftDown()
        if (!shift && index == lastClickIndex && now - lastClickTime < DOUBLE_CLICK_MS) {
            // The word around the letter clicked
            var start = index
            while (start > 0 && text[start - 1] != ' ') start--
            var end = index
            while (end < text.length && text[end] != ' ') end++
            anchor = start
            cursor = end
            lastClickTime = 0
            mouseSelecting = false
            return
        }
        lastClickTime = now
        lastClickIndex = index
        move(index, shift)
        mouseSelecting = true
    }

    /** The mouse moved to [mouseX] (screen pixels) while held after [clickAt]: selects from the click to there. */
    fun dragTo(mouseX: Double) {
        if (!mouseSelecting) return
        cursor = indexAt((mouseX - drawnX).toInt())
    }

    /** The mouse button was released: dragging no longer selects. */
    fun release() {
        mouseSelecting = false
    }

    /**
     * Draws the text from [x], at most [width] pixels wide, with the selection and the cursor when [focused]
     * (blinking), or the [placeholder] in grey when empty.
     */
    fun draw(context: GuiGraphicsExtractor, x: Int, y: Int, width: Int, focused: Boolean, color: Int, placeholder: String = "") {
        drawnX = x
        if (text.isEmpty()) {
            if (!focused && placeholder.isNotEmpty()) context.text(font, "§8$placeholder", x, y, color, false)
            if (focused && blink()) context.fill(x, y - 1, x + 1, y + 9, Theme.accent)
            scroll = 0
            return
        }
        // Keep the cursor inside the field
        if (cursor < scroll) scroll = cursor
        while (scroll < cursor && font.width(text.substring(scroll, cursor)) > width - 2) scroll++
        val visible = font.plainSubstrByWidth(text.substring(scroll), width)
        val visibleEnd = scroll + visible.length
        if (focused && hasSelection) {
            val from = selectionStart.coerceIn(scroll, visibleEnd)
            val to = selectionEnd.coerceIn(scroll, visibleEnd)
            if (to > from) {
                val left = x + font.width(text.substring(scroll, from))
                val right = x + font.width(text.substring(scroll, to))
                context.fill(left, y - 1, right, y + 9, Theme.withAlpha(Theme.accent, 110))
            }
        }
        context.text(font, visible, x, y, color, false)
        if (focused && blink() && !hasSelection) {
            val caretX = x + font.width(text.substring(scroll, cursor.coerceAtMost(visibleEnd)))
            context.fill(caretX, y - 1, caretX + 1, y + 9, Theme.accent)
        }
    }

    private fun blink(): Boolean = (System.currentTimeMillis() / 500) % 2 == 0L

    private companion object {
        const val DOUBLE_CLICK_MS = 350L
    }
}
