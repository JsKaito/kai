package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.config.features.qol.ChatRepliesConfig.ChatReply
import com.kai.config.features.qol.ChatRepliesConfig.ChatType
import com.kai.config.features.qol.ChatRepliesConfig.ReplyChat
import com.kai.events.chat.ChatMessageEvent
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import com.kai.utils.SimpleTimeMark
import net.minecraft.client.Minecraft
import java.util.IdentityHashMap
import kotlin.time.Duration.Companion.seconds

/**
 * The player's chat replies: when someone says one of a reply's words in the chosen chat, its reply is sent (a
 * message in a chat, or a command). The player's own messages never trigger one, so a reply that repeats the word
 * can't loop.
 */
@KaiModule
object ChatReplies {
    private val replies get() = Kai.config.commands.chatReplies.replies

    private const val RANK = "(?:\\[[^]]+] )?"
    private const val PLAYER = "(?<player>\\w{1,16})"

    /** Formats of each chat, on the message without colors. */
    private val chatPatterns = mapOf(
        // Guild > [MVP+] Name [Officer]: message
        ChatType.GUILD to Regex("(?:Guild|Officer) > $RANK$PLAYER(?: \\[[^]]+])?: (?<msg>.*)"),
        // Party > [MVP+] Name: message
        ChatType.PARTY to Regex("Party > $RANK$PLAYER: (?<msg>.*)"),
        // From [MVP+] Name: message
        ChatType.PRIVATE to Regex("From $RANK$PLAYER: (?<msg>.*)"),
        // Co-op > [MVP+] Name: message
        ChatType.COOP to Regex("Co-op > $RANK$PLAYER: (?<msg>.*)"),
        // [285] ♲ [MVP+] Name: message
        ChatType.PUBLIC to Regex("\\[\\d+] (?:\\S+ )?$RANK$PLAYER: (?<msg>.*)"),
    )

    /** The chat command for answering in the chat a message came from. */
    private val sameChat = mapOf(
        ChatType.GUILD to ReplyChat.GUILD,
        ChatType.PARTY to ReplyChat.PARTY,
        ChatType.PRIVATE to ReplyChat.PRIVATE,
        ChatType.COOP to ReplyChat.COOP,
        ChatType.PUBLIC to ReplyChat.PUBLIC,
    )

    private val lastReply = IdentityHashMap<ChatReply, SimpleTimeMark>()

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        val active = replies.filter { it.enabled && it.reply.isNotBlank() && it.words.isNotBlank() }
        if (active.isEmpty()) return
        val message = event.cleanMessage
        val (type, match) = chatPatterns.firstNotNullOfOrNull { (type, regex) ->
            regex.matchEntire(message)?.let { type to it }
        } ?: return
        val player = match.groups["player"]!!.value
        if (player.equals(Minecraft.getInstance().user.name, ignoreCase = true)) return
        val text = match.groups["msg"]!!.value

        for (reply in active) {
            if (reply.chat != ChatType.ANY && reply.chat != type) continue
            if (!reply.words.split(",").map(String::trim).filter(String::isNotEmpty).any { containsWord(text, it) }) continue
            if ((lastReply[reply] ?: SimpleTimeMark.farPast()).passedSince() < reply.cooldown.seconds) continue
            lastReply[reply] = SimpleTimeMark.now()
            val toSend = build(reply, type, player)
            Minecraft.getInstance().execute { ChatUtils.sendMessageToServer(toSend) }
        }
    }

    /** "/gc on my way", "/msg Someone hi", or the reply as it is when it is a command. */
    private fun build(reply: ChatReply, type: ChatType, player: String): String {
        val text = reply.reply.trim().replace("{player}", player)
        if (text.startsWith("/")) return text
        val chat = sameChat[type]
        val command = chat?.command?.replace("{player}", player) ?: return text
        return "$command $text"
    }

    /** The word on its own, not inside another word. */
    private fun containsWord(text: String, word: String) =
        Regex("(?<!\\w)${Regex.escape(word)}(?!\\w)", RegexOption.IGNORE_CASE).containsMatchIn(text)
}
