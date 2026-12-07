package com.kai.data

import com.kai.api.event.HandleEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.module.KaiModule
import com.kai.utils.RegexUtils.matchMatcher
import net.minecraft.client.Minecraft
import java.util.regex.Pattern

/**
 * Who leads the player's party, from Hypixel's party messages (like SkyHanni's PartyApi). [leader] is null when
 * not in a party or when it is not known yet (the mod was started inside a party: /pl tells it).
 */
@KaiModule
object PartyApi {
    var leader: String? = null
        private set

    /** Called with the name of a player who left the party. */
    val leaveListeners = mutableListOf<(String) -> Unit>()

    /** Called with the new leader when the party is transferred. */
    val transferListeners = mutableListOf<(String) -> Unit>()

    val ownName: String get() = Minecraft.getInstance().user.name

    fun isLeader() = leader.equals(ownName, ignoreCase = true)

    private const val NAME = "(?:\\[[^]]+] )?(?<name>\\w{1,16})"

    // You have joined [MVP+] Someone's party!
    private val youJoinedPattern = Pattern.compile("You have joined $NAME's? party!")

    // [MVP+] Someone joined the party.
    private val otherJoinedPattern = Pattern.compile("$NAME joined the party\\.")

    // [MVP+] You invited [VIP] Someone to the party! They have 60 seconds to accept.
    private val youInvitedPattern = Pattern.compile("$NAME invited (?:\\[[^]]+] )?\\w{1,16} to the party! .*")

    // [MVP+] Someone has left the party. / has been removed from the party. / was removed from your party because...
    private val otherLeftPattern = Pattern.compile("$NAME (?:has left the party|has been removed from the party|was removed from your party because they disconnected)\\.")

    // Kicked [MVP+] Someone because they were offline.
    private val offlineKickedPattern = Pattern.compile("Kicked $NAME because they were offline\\.")

    // The party was transferred to [MVP+] New by [MVP+] Old / because [MVP+] Old left
    private val transferPattern = Pattern.compile("The party was transferred to $NAME (?:by|because) (?:\\[[^]]+] )?(?<old>\\w{1,16})(?: left)?")

    // [MVP+] Someone has promoted [VIP] Other to Party Leader
    private val promotedPattern = Pattern.compile(".* has promoted (?:\\[[^]]+] )?(?<name>\\w{1,16}) to Party Leader")

    // Party Leader: [MVP+] Someone ●
    private val listLeaderPattern = Pattern.compile("Party Leader: $NAME ●")

    private val leftMessages = setOf(
        "You left the party.",
        "The party was disbanded because all invites expired and the party was empty.",
        "You are not currently in a party.",
        "You are not in a party.",
        "The party was disbanded because the party leader disconnected.",
    )

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        // Party messages come with separator lines around them, in the same chat message
        for (rawLine in event.cleanMessage.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("-----")) continue
            handleLine(line)
        }
    }

    private fun handleLine(line: String) {
        if (line in leftMessages || line.endsWith("has disbanded the party!") || line.startsWith("You have been kicked from the party")) {
            leader = null
            return
        }
        youJoinedPattern.matchMatcher(line) { leader = group("name") }
        youInvitedPattern.matchMatcher(line) {
            if (leader == null && group("name").equals(ownName, ignoreCase = true)) leader = ownName
        }
        otherJoinedPattern.matchMatcher(line) { if (leader == null) leader = ownName }
        listLeaderPattern.matchMatcher(line) { leader = group("name") }
        transferPattern.matchMatcher(line) {
            val newLeader = group("name")
            leader = newLeader
            transferListeners.forEach { it(newLeader) }
        }
        promotedPattern.matchMatcher(line) {
            val newLeader = group("name")
            leader = newLeader
            transferListeners.forEach { it(newLeader) }
        }
        otherLeftPattern.matchMatcher(line) {
            val name = group("name")
            leaveListeners.forEach { it(name) }
        }
        offlineKickedPattern.matchMatcher(line) {
            val name = group("name")
            leaveListeners.forEach { it(name) }
        }
    }
}
