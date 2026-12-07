package com.kai.data

import com.kai.api.event.HandleEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.module.KaiModule
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.SimpleTimeMark
import com.kai.utils.repopatterns.RepoPattern
import kotlin.time.Duration

/**
 * Who invited the player to a party, and when. Hypixel's message (one chat message with separator lines):
 * ```
 * [MVP+] Someone has invited you to join their party!
 * ```
 * or "Someone has invited you to join [VIP] Leader's party!", where Someone is still the one who invited.
 */
@KaiModule
object PartyInvites {
    /**
     * REGEX-TEST: [MVP+] Someone has invited you to join their party!
     * REGEX-TEST: Someone has invited you to join [VIP] Leader's party!
     */
    val invitePattern by RepoPattern.pattern(
        "party.invite",
        "(?:\\[[^]]+] )?(?<name>\\w{1,16}) has invited you to join (?:their|(?:\\[[^]]+] )?\\w{1,16}'s) party!",
    )

    /** Lowercase player name -> when they last invited the player. */
    private val lastInvite = mutableMapOf<String, SimpleTimeMark>()

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        for (line in event.cleanMessage.lines()) {
            invitePattern.matchMatcher(line.trim()) {
                lastInvite[group("name").lowercase()] = SimpleTimeMark.now()
            }
        }
    }

    /** Whether [name] invited the player to a party within [within]. */
    fun invitedBy(name: String, within: Duration): Boolean =
        lastInvite[name.lowercase()]?.let { it.passedSince() <= within } == true
}
