package com.kai.utils

import com.kai.utils.compat.McCompat
import com.kai.Kai
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent

/**
 * Sends client-side messages to the player's chat. Every message of the mod starts with the same prefix,
 * "§bKai §8» ", followed by the message in the color of its importance:
 * - [chat]: §e normal messages (they can color parts themselves with § codes),
 * - [error]: §c something went wrong.
 */
object ChatUtils {
    private const val INFO = "§e"
    private const val ERROR = "§c"

    /** A message with the prefix. Without [prefix], a plain line (to continue a message over several lines). */
    fun chat(message: String, prefix: Boolean = true) {
        val text = Component.literal(INFO + Lang.tr(message))
        chat(text, prefix)
    }

    fun error(message: String) = chat(errorComponent(message))

    /** An error message (without the prefix, which [chat] adds), for adding click or hover events. */
    fun errorComponent(message: String): MutableComponent = Component.literal(ERROR + Lang.tr(message))

    /** The "Kai »" prefix: Kai in cyan, the arrow in dark gray. */
    fun prefix(): MutableComponent = Component.empty()
        .append(Component.literal("Kai").withStyle(ChatFormatting.AQUA))
        .append(Component.literal(" » ").withStyle(ChatFormatting.DARK_GRAY))

    /** Sends [component] to the chat, after the prefix unless [prefix] is false. */
    fun chat(component: Component, prefix: Boolean = true) {
        val line = if (prefix) prefix().append(component) else component
        val minecraft = Minecraft.getInstance()
        minecraft.execute {
            if (minecraft.player == null) {
                Kai.logger.info(line.string)
            } else {
                // Straight into the chat box: sendSystemMessage would go through the chat events again, and the mod
                // would read its own lines (or a loot message it put back) as new messages from the server
                McCompat.chat().addClientSystemMessage(line)
            }
        }
    }

    /** Sends a chat message or command (starting with /) to the server, as if the player typed it. */
    fun sendMessageToServer(message: String) {
        val connection = Minecraft.getInstance().player?.connection ?: return
        if (message.startsWith("/")) connection.sendCommand(message.removePrefix("/")) else connection.sendChat(message)
    }
}
