package com.kai.features.experiments

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.module.KaiModule
import com.kai.ui.anim.CutsceneSound
import com.kai.utils.ChatUtils
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.StringUtils.removeColor
import net.minecraft.sounds.SoundEvents

/** Alerts when you reach the maximum extra Superpairs clicks from Chronomatron or Ultrasequencer (SkyHanni's SuperpairsClicksAlert). */
@KaiModule
object SuperpairsClicksAlert {
    private val config get() = Kai.config.experiments.addons

    private var roundsNeeded = -1
    private val roundsNeededRegex = Regex("""(?:Chain|Series) of (\d+):""")
    private val roundPattern = Regex("""Round: (\d+)""")
    private const val ROUND_SLOT = 4

    @HandleEvent
    fun onInventoryOpen(event: InventoryOpenEvent) {
        if (!config.maxSequenceAlert) return
        if (!event.cleanInventoryName.endsWith("Stakes")) return

        // player may have drank Metaphysical Serum which reduces clicks needed by up to 3, so need to parse it
        for (i in 24 downTo 20) {
            val lore = event.items[i]?.getCleanLore() ?: continue
            if (lore.any { it.contains("Practice mode has no rewards") }) {
                roundsNeeded = -1
                break
            }
            if (lore.any { it.contains("Enchanting level too low!") || it.contains("Not enough experience!") }) continue
            val match = lore.asReversed().firstNotNullOfOrNull { roundsNeededRegex.find(it) } ?: continue
            roundsNeeded = match.groups[1]!!.value.toInt()
            break
        }
    }

    @HandleEvent
    fun onInventoryUpdated(event: InventoryUpdatedEvent) {
        if (!config.maxSequenceAlert) return
        if (!ExperimentationTableApi.inAddon || roundsNeeded == -1) return

        // Done once the round at the top is the one after the last rewarded chain or series ("Chain of 9" -> Round 10).
        // The Stakes menu already counts the Metaphysical Serums drunk, so their rounds are taken off by Hypixel.
        // The "Round: N" item: on top, or anywhere else in the menu
        fun roundOf(stack: net.minecraft.world.item.ItemStack?) = stack?.hoverName?.string?.removeColor()?.trim()
            ?.let { roundPattern.matchEntire(it)?.groups?.get(1)?.value?.toIntOrNull() }
        val shownRound = roundOf(event.items[ROUND_SLOT]) ?: event.items.values.firstNotNullOfOrNull { roundOf(it) }
        val round = shownRound ?: when {
            ExperimentationTableApi.inChronomatron -> ExperimentsAddonsHelper.currentChronomatronRound
            else -> ExperimentsAddonsHelper.currentUltraSequencerRound
        }
        // In Ultrasequencer the counter is one behind the series: finishing round 6 is the series of 7, so the alert
        // comes as the counter goes from 6 to 7
        val done = if (ExperimentationTableApi.inUltrasequencer && shownRound != null) round >= roundsNeeded else round > roundsNeeded
        if (!done) return

        CutsceneSound.play(SoundEvents.NOTE_BLOCK_PLING.value(), 1.5f, 1f)
        ChatUtils.chat("You have reached the maximum extra Superpairs clicks from this add-on!")
        roundsNeeded = -1
    }
}
