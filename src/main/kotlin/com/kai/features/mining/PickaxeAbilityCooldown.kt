package com.kai.features.mining

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.config.core.gui.GuiEditManager
import com.kai.data.TabListData
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.module.KaiModule
import com.kai.ui.anim.CutsceneSound
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.SimpleTimeMark
import com.kai.utils.SkyBlockUtils
import com.kai.utils.repopatterns.RepoPattern
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.sounds.SoundEvents
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Like SkyHanni's Pickaxe Cooldown tab widget display: a small overlay with the pickaxe ability and the time left,
 * and a "recharged" sound when it is ready again.
 *
 * Read from the tab list widget (shown where the ability works):
 * ```
 * Pickaxe Ability:
 *  Pickobulus: 45s
 * ```
 * and from the chat ("Pickobulus is now available!"), which is exact to the tick.
 */
@KaiModule
object PickaxeAbilityCooldown {
    private val config get() = Kai.config.mining.pickaxeAbility

    /**
     * REGEX-TEST:  Pickobulus: 45s
     * REGEX-TEST:  Mining Speed Boost: Available
     */
    private val tabAbilityPattern by RepoPattern.pattern(
        "mining.pickaxe.tab.ability",
        "\\s*(?<name>[A-Za-z' ]+): (?<time>.+)",
    )

    /**
     * REGEX-TEST: Pickobulus is now available!
     * REGEX-TEST: Mining Speed Boost is now available!
     */
    private val availablePattern by RepoPattern.pattern(
        "mining.pickaxe.chat.available",
        "(?<name>[A-Za-z' ]+) is now available!",
    )

    private var ability: String? = null
    private var readyAt = SimpleTimeMark.farPast()
    private var lastSeenInTab = SimpleTimeMark.farPast()

    /** Whether the sound was already played for the current cooldown. */
    private var notified = true

    private val durationPartPattern = Regex("(\\d+)\\s*([hms])")

    /** "1m 5s" -> millis, "Available" -> 0, null otherwise. */
    private fun parseTime(text: String): Long? {
        val clean = text.trim()
        if (clean.startsWith("Available", ignoreCase = true) || clean.startsWith("Ready", ignoreCase = true)) return 0
        val parts = durationPartPattern.findAll(clean).toList()
        if (parts.isEmpty()) return null
        return parts.sumOf { match ->
            match.groupValues[1].toLong() * when (match.groupValues[2]) {
                "h" -> 3_600_000L
                "m" -> 60_000L
                else -> 1_000L
            }
        }
    }

    @HandleEvent
    fun onSecondPassed(event: SecondPassedEvent) {
        if (!SkyBlockUtils.inSkyBlock) return
        readTabList()
        if (!notified && ability != null && readyAt.isInPast()) ready()
    }

    private fun readTabList() {
        val lines = TabListData.cleanLines
        val start = lines.indexOfFirst { it.trim() == "Pickaxe Ability:" }.takeIf { it >= 0 } ?: return
        val line = lines.getOrNull(start + 1) ?: return
        tabAbilityPattern.matchMatcher(line) {
            val left = parseTime(group("time")) ?: return@matchMatcher
            lastSeenInTab = SimpleTimeMark.now()
            ability = group("name").trim()
            val newReadyAt = SimpleTimeMark.now() + left.milliseconds
            // The tab list updates late and unevenly, so it is only used to start the countdown, which then runs on
            // its own, and to fix it when it is clearly off; small differences would make it jump back and forth.
            val diff = (newReadyAt - readyAt).inWholeMilliseconds
            if (left > 0) {
                val newCooldown = if (readyAt.isInFuture()) diff > 10_000 else left > 5_000
                if (newCooldown || (readyAt.isInFuture() && abs(diff) > 4_000)) {
                    readyAt = newReadyAt
                    notified = false
                }
            } else if (readyAt.isInFuture()) {
                readyAt = SimpleTimeMark.now()
            }
        }
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        availablePattern.matchMatcher(event.cleanMessage.trim()) {
            ability = group("name").trim()
            readyAt = SimpleTimeMark.now()
            if (!notified) ready()
        }
    }

    private fun ready() {
        notified = true
        if (config.sound) playSound()
    }

    /** One soft "recharged" ding, lower than and unlike the party invite chime. */
    private fun playSound() {
        CutsceneSound.play(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.55f, config.volume.coerceIn(0.1f, 1f))
    }

    @HandleEvent
    fun onRender(event: GuiRenderEvent) = render(event.context)

    @HandleEvent
    fun onInventoryRender(event: InventoryRenderEvent) = render(event.context)

    private fun render(context: GuiGraphicsExtractor) {
        if (!config.display || !SkyBlockUtils.inSkyBlock) return
        val name = ability
        // Only where the tab list shows the ability, which is where it can be used
        val line = if (name != null && lastSeenInTab.passedSince() < 3.seconds) {
            val left = readyAt.timeUntil()
            val time = if (left <= 0.seconds) "§aReady" else "§e${formatLeft(left.inWholeSeconds + 1)}"
            "§6$name§7: $time"
        } else if (GuiEditManager.isEditorOpen()) {
            "§6Pickobulus§7: §aReady"
        } else {
            return
        }
        config.position.renderStrings(context, listOf(line), "Pickaxe Ability")
    }

    private fun formatLeft(seconds: Long): String =
        if (seconds >= 60) "${seconds / 60}m ${seconds % 60}s" else "${seconds}s"
}
