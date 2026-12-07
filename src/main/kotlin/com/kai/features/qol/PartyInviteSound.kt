package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.module.KaiModule
import com.kai.ui.anim.CutsceneSound
import com.kai.utils.DelayedRun
import com.kai.utils.RegexUtils.matches
import com.kai.utils.repopatterns.RepoPattern
import net.minecraft.sounds.SoundEvents
import kotlin.time.Duration.Companion.milliseconds

/**
 * A three-note chime when someone invites the player to a party, so it is not missed. Hypixel's message:
 * ```
 * -----------------------------------------------------
 * [MVP+] Someone has invited you to join their party!
 * You have 60 seconds to accept. Click here to join!
 * -----------------------------------------------------
 * ```
 * (or "... has invited you to join [VIP] Leader's party!" when someone else's party invites you).
 */
@KaiModule
object PartyInviteSound {
    private val config get() = Kai.config.party.inviteSound

    /**
     * REGEX-TEST: [MVP+] Someone has invited you to join their party!
     * REGEX-TEST: Someone has invited you to join [VIP] Leader's party!
     */
    private val invitePattern by RepoPattern.pattern(
        "qol.party.invite",
        "(?:\\[[^]]+] )?\\w{1,16} has invited you to join (?:their|(?:\\[[^]]+] )?\\w{1,16}'s) party!",
    )

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!config.enabled) return
        // The invite comes as one message with the separator lines around it
        if (event.cleanMessage.lines().any { invitePattern.matches(it.trim()) }) play()
    }

    /**
     * The chime: a rising F# major arpeggio (F#5, A#5, C#6) on bells with a chime on top, and the last note held
     * longer with a pling under it. No Minecraft or Hypixel sound is like it.
     */
    fun play() {
        val volume = config.volume.coerceIn(0.1f, 1f)
        NOTES.forEachIndexed { index, pitch ->
            DelayedRun.runDelayed((index * NOTE_GAP_MS).milliseconds) {
                CutsceneSound.play(SoundEvents.NOTE_BLOCK_BELL.value(), pitch, volume)
                CutsceneSound.play(SoundEvents.NOTE_BLOCK_CHIME.value(), pitch, volume * 0.6f)
                if (index == NOTES.lastIndex) CutsceneSound.play(SoundEvents.NOTE_BLOCK_PLING.value(), pitch, volume * 0.7f)
            }
        }
    }

    /** Note block pitches: 1.0 is F#, 1.26 A#, 1.498 C# (a major triad). */
    private val NOTES = listOf(1.0f, 1.26f, 1.498f)
    private const val NOTE_GAP_MS = 140L
}
