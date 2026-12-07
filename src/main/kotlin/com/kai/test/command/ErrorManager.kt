package com.kai.test.command

import com.kai.Kai
import com.kai.utils.ChatUtils
import com.kai.utils.SimpleTimeMark
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.TextColor
import kotlin.time.Duration.Companion.minutes

/**
 * Reports errors to the log and to the player's chat. Clicking the chat message copies the full error, so it can
 * be pasted into a bug report. The same message is only shown in chat once per minute.
 */
object ErrorManager {
    private val lastShown = mutableMapOf<String, SimpleTimeMark>()

    fun logError(throwable: Throwable, message: String, vararg extraData: Pair<String, Any?>) {
        Kai.logger.error(message, throwable)

        val last = lastShown[message]
        if (last != null && last.passedSince() < 1.minutes) return
        lastShown[message] = SimpleTimeMark.now()

        val report = buildString {
            appendLine("${Kai.MOD_NAME} error: $message")
            for ((key, value) in extraData) appendLine("$key: $value")
            appendLine()
            append(throwable.stackTraceToString())
        }

        val copyButton = Component.literal(" [Copy error]").withStyle {
            it.withColor(TextColor.fromRgb(0x9CA3AF))
                .withClickEvent(ClickEvent.CopyToClipboard(report))
                .withHoverEvent(HoverEvent.ShowText(Component.literal("§eClick to copy the full error")))
        }
        ChatUtils.chat(ChatUtils.errorComponent(message).append(copyButton))
    }

    /** Logs an error without an exception. */
    fun logErrorWithData(message: String, vararg extraData: Pair<String, Any?>) {
        logError(IllegalStateException(message), message, *extraData)
    }
}
