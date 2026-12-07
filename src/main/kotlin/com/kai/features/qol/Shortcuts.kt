package com.kai.features.qol

import com.kai.Kai
import com.kai.module.KaiModule
import com.kai.utils.compat.McCompat
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.Minecraft

/**
 * Aliases: a command the player types that runs another one, keeping what is typed after it.
 * Shortcuts: a key that runs a command while no menu or chat is open.
 */
@KaiModule
object Shortcuts {
    private val config get() = Kai.config.commands.shortcuts

    /** While an alias sends its command, so an alias of an alias can't loop forever. */
    private var depth = 0

    init {
        ClientSendMessageEvents.ALLOW_COMMAND.register { command -> !runAlias(command) }
    }

    /** True when [typed] (without "/") was an alias and its command was sent instead. */
    private fun runAlias(typed: String): Boolean {
        if (depth > 3) return false
        val name = typed.substringBefore(' ')
        val rest = typed.substringAfter(' ', "")
        val alias = config.aliases.firstOrNull {
            it.enabled && it.command.isNotBlank() && it.alias.trim().removePrefix("/").equals(name, ignoreCase = true)
        } ?: return false
        val target = alias.command.trim().removePrefix("/")
        val full = if (rest.isBlank()) target else "$target $rest"
        val connection = Minecraft.getInstance().player?.connection ?: return false
        depth++
        try {
            connection.sendCommand(full)
        } finally {
            depth--
        }
        return true
    }

    private const val PRESS = 1

    /**
     * Called by the keyboard mixin the moment a key goes down, before the game handles it. A shortcut runs right
     * then, and only if no menu or chat is open at that moment: a key pressed while typing in the chat never runs
     * it later, even if it is still held when the chat closes. Holding the key does not repeat it.
     */
    @JvmStatic
    fun onKeyPress(action: Int, key: Int) {
        if (action != PRESS || key <= 0) return
        if (McCompat.currentScreen() != null) return
        val player = Minecraft.getInstance().player ?: return
        for (shortcut in config.shortcuts) {
            if (shortcut.key != key || !shortcut.enabled || shortcut.command.isBlank()) continue
            // Through the normal path, so aliases and the mod's own commands work too
            player.connection.sendCommand(shortcut.command.trim().removePrefix("/"))
        }
    }
}
