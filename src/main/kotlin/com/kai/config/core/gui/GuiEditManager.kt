package com.kai.config.core.gui

import com.kai.Kai
import com.kai.utils.compat.McCompat
import com.kai.config.ConfigManager
import com.kai.config.core.Position
import com.kai.ui.OverlayLine
import com.kai.ui.OverlayRenderer
import com.kai.ui.toOverlayLine
import io.github.notenoughupdates.moulconfig.annotations.Category
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption
import com.kai.utils.ChatUtils
import com.kai.utils.DelayedRun
import com.kai.utils.SimpleTimeMark
import kotlin.time.Duration.Companion.seconds

/**
 * Remembers which overlays were drawn recently, so the position editor can show and move them.
 */
object GuiEditManager {
    class Entry(
        val position: Position,
        val label: String,
        var title: String?,
        var lines: List<OverlayLine>,
        var width: Int,
        var height: Int,
        var lastRendered: SimpleTimeMark,
    ) {
        val scaledWidth: Int get() = (width * position.scale).toInt()
        val scaledHeight: Int get() = (height * position.scale).toInt()

        fun contains(mouseX: Double, mouseY: Double): Boolean =
            mouseX >= position.x && mouseX <= position.x + scaledWidth &&
                mouseY >= position.y && mouseY <= position.y + scaledHeight
    }

    private val entries = LinkedHashMap<Position, Entry>()

    fun add(position: Position, label: String, title: String?, lines: List<OverlayLine>, width: Int, height: Int) {
        val entry = entries[position]
        if (entry == null) {
            entries[position] = Entry(position, label, title, lines, width, height, SimpleTimeMark.now())
        } else {
            entry.title = title
            entry.lines = lines
            entry.width = width
            entry.height = height
            entry.lastRendered = SimpleTimeMark.now()
        }
    }

    /** The overlays that were visible when the editor opened: they stay while it is open, even if their menu closes. */
    private var frozen: List<Entry>? = null

    /**
     * Show All in the editor: every overlay of the mod, not only the ones on screen. Overlays drawn earlier keep what
     * they last showed; the others show their name. Off again when the editor closes.
     */
    var showAll = false

    /** Overlays drawn in the last second, or those the editor opened with while it is open (every one with Show All). */
    fun visibleEntries(): List<Entry> {
        val shown = frozen ?: entries.values.filter { it.lastRendered.passedSince() < 1.seconds }
        if (!showAll) return shown
        val all = shown.toMutableList()
        for ((position, label) in allPositions()) {
            if (all.any { it.position === position }) continue
            val entry = entries[position] ?: placeholders.getOrPut(position) {
                val lines = listOf("§7Not shown right now".toOverlayLine())
                val size = OverlayRenderer.measure("§e$label", lines)
                Entry(position, label, "§e$label", lines, size.width, size.height, SimpleTimeMark.now())
            }
            all += entry
        }
        return all
    }

    private val placeholders = HashMap<Position, Entry>()

    /** Every overlay position in the config, with the name of the setting it belongs to. */
    private fun allPositions(): List<Pair<Position, String>> {
        val found = mutableListOf<Pair<Position, String>>()
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
        fun nameOf(field: java.lang.reflect.Field): String? =
            field.getAnnotation(ConfigOption::class.java)?.name ?: field.getAnnotation(Category::class.java)?.name
        fun walk(obj: Any, parentName: String) {
            if (!seen.add(obj)) return
            var type: Class<*>? = obj.javaClass
            while (type != null && type.name.startsWith("com.kai.config")) {
                for (field in type.declaredFields) {
                    if (java.lang.reflect.Modifier.isStatic(field.modifiers)) continue
                    val value = runCatching { field.isAccessible = true; field.get(obj) }.getOrNull() ?: continue
                    when {
                        value is Position -> {
                            val own = nameOf(field)
                            val label = when {
                                own != null -> "$parentName - $own"
                                field.name == "position" -> parentName
                                else -> "$parentName - ${field.name}"
                            }
                            found += value to label
                        }
                        value.javaClass.name.startsWith("com.kai.config") && !value.javaClass.isEnum ->
                            walk(value, nameOf(field) ?: parentName)
                    }
                }
                type = type.superclass
            }
        }
        walk(Kai.config, "Kai")
        return found.distinctBy { System.identityHashCode(it.first) }
    }

    fun isEditorOpen(): Boolean = McCompat.currentScreen() is GuiPositionEditor

    fun openEditor() {
        DelayedRun.runNextTick {
            val visible = visibleEntries()
            if (visible.isEmpty()) {
                ChatUtils.chat("§eNo overlays are visible right now. Click §fShow All §eat the top to see every one.")
            }
            frozen = visible
            McCompat.setScreen(GuiPositionEditor())
        }
    }

    fun onEditorClosed() {
        frozen = null
        showAll = false
        placeholders.clear()
        ConfigManager.saveConfig()
    }
}
