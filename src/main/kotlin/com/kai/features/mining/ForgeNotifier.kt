package com.kai.features.mining

import com.google.gson.annotations.Expose
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.ProfileStorageData
import com.kai.data.TabListData
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.removeColor
import com.kai.utils.repopatterns.RepoPattern
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent

/**
 * Says in chat when something in the Forge is done: "Kai » Pendant of Divan finished forging [Warp to forge]".
 *
 * The time left of every forge slot is read from two places, and saved per profile so it also works after a
 * restart or away from them:
 * - the "Forges:" widget of the tab list (` 1) Pendant of Divan: 3h 12m`, `Ready!` when done, `EMPTY`, `LOCKED`)
 * - the Forge menu, whose items show `Time Remaining: 3h 12m` until they can be claimed.
 * The message comes once per item, when its time is up.
 */
@KaiModule
object ForgeNotifier {
    private val enabled get() = Kai.config.mining.misc.forgeNotification

    class Slot {
        @Expose var item: String = ""

        /** When it finishes, in epoch millis. */
        @Expose var endsAt: Long = 0

        @Expose var notified: Boolean = false
    }

    private val slots get() = ProfileStorageData.profileSpecific?.forgeSlots

    /**
     * REGEX-TEST:  1) Pendant of Divan: 3h 12m
     * REGEX-TEST:  2) Refined Diamond: Ready!
     */
    private val tabSlotPattern by RepoPattern.pattern(
        "mining.forge.tab.slot",
        "\\s*(?<slot>\\d+)\\) (?<item>.+?): (?<time>.+)",
    )

    /**
     * REGEX-TEST:  3) EMPTY
     * REGEX-TEST:  4) LOCKED
     */
    private val tabEmptyPattern by RepoPattern.pattern("mining.forge.tab.empty", "\\s*(?<slot>\\d+)\\) (?:EMPTY|LOCKED)")

    /**
     * REGEX-TEST: Time Remaining: 1d 3h 12m
     */
    private val menuTimePattern by RepoPattern.pattern("mining.forge.menu.time", "Time Remaining: (?<time>.+)")

    private val durationPartPattern = Regex("(\\d+)\\s*([dhms])")

    /** "1d 3h 12m 5s" -> millis; "Ready!" or "Completed" -> 0; null if it is not a time. */
    private fun parseTime(text: String): Long? {
        val clean = text.trim()
        if (clean.startsWith("Ready", ignoreCase = true) || clean.startsWith("Complete", ignoreCase = true)) return 0
        val parts = durationPartPattern.findAll(clean).toList()
        if (parts.isEmpty()) return null
        return parts.sumOf { match ->
            val amount = match.groupValues[1].toLong()
            amount * when (match.groupValues[2]) {
                "d" -> 86_400_000L
                "h" -> 3_600_000L
                "m" -> 60_000L
                else -> 1_000L
            }
        }
    }

    /**
     * Saves an item being forged and when it finishes. The same item seen again (in the tab list and in the menu, or
     * a minute later) is matched by name and end time, so it is never counted twice; it only gets a better time.
     */
    private fun update(key: String, item: String, left: Long) {
        val slots = slots ?: return
        val endsAt = System.currentTimeMillis() + left
        val same = slots[key]?.takeIf { it.item == item }
            ?: slots.values.firstOrNull { it.item == item && kotlin.math.abs(it.endsAt - endsAt) < MATCH_MILLIS }
        if (same == null) {
            slots[key] = Slot().also {
                it.item = item
                it.endsAt = endsAt
            }
            return
        }
        // Done and claimed, and the same item started again in that slot: a new one
        if (same.notified && endsAt - same.endsAt > MATCH_MILLIS) {
            same.endsAt = endsAt
            same.notified = false
            return
        }
        // Tab and menu times are rounded: only move the end when it is clearly off
        if (kotlin.math.abs(same.endsAt - endsAt) > 90_000) same.endsAt = endsAt
    }

    @HandleEvent
    fun onSecondPassed(event: SecondPassedEvent) {
        if (!enabled || !SkyBlockUtils.inSkyBlock) return
        readTabList()
        val slots = slots ?: return
        val now = System.currentTimeMillis()
        for (slot in slots.values) {
            if (slot.notified || slot.endsAt > now) continue
            slot.notified = true
            sendFinished(slot.item)
        }
        // Finished long ago: it was surely claimed
        slots.values.removeIf { it.notified && now - it.endsAt > 86_400_000L }
    }

    private fun readTabList() {
        val lines = TabListData.cleanLines
        val start = lines.indexOfFirst { it.trim() == "Forges:" }.takeIf { it >= 0 } ?: return
        for (line in lines.drop(start + 1)) {
            val empty = tabEmptyPattern.matcher(line)
            if (empty.matches()) {
                slots?.remove("tab" + empty.group("slot"))
                continue
            }
            val slot = tabSlotPattern.matcher(line)
            if (!slot.matches()) break
            val left = parseTime(slot.group("time")) ?: break
            update("tab" + slot.group("slot"), slot.group("item").trim(), left)
        }
    }

    @HandleEvent
    fun onInventoryOpen(event: InventoryOpenEvent) = readMenu(event)

    @HandleEvent
    fun onInventoryUpdated(event: InventoryUpdatedEvent) = readMenu(event)

    /** In the Forge menu, every item being forged shows its time left. */
    private fun readMenu(event: InventoryEvent) {
        if (!enabled || event.cleanInventoryName != "The Forge") return
        for ((menuSlot, stack) in event.items) {
            val left = stack.getCleanLore().firstNotNullOfOrNull { line ->
                menuTimePattern.matchMatcher(line.trim()) { parseTime(group("time")) }
            } ?: continue
            update("menu$menuSlot", stack.hoverName.string.removeColor().trim(), left)
        }
    }

    private const val MATCH_MILLIS = 10 * 60_000L

    private fun sendFinished(item: String) {
        val warp = Component.literal("§e[Warp to forge]").withStyle {
            it.withClickEvent(ClickEvent.RunCommand("/warp forge"))
                .withHoverEvent(HoverEvent.ShowText(Component.literal("§eClick to warp to the Forge")))
        }
        ChatUtils.chat(Component.literal("§e$item §afinished forging ").append(warp))
    }
}
