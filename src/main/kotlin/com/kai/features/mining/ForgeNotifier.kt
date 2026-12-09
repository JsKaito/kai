package com.kai.features.mining

import com.google.gson.annotations.Expose
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.InventoryData
import com.kai.data.ProfileStorageData
import com.kai.data.TabListData
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.inventory.SlotClickEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.module.KaiModule
import com.kai.ui.OverlayCell
import com.kai.ui.OverlayLine
import com.kai.utils.ChatUtils
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.removeColor
import com.kai.utils.repopatterns.RepoPattern
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import kotlin.math.abs

/**
 * Says in chat when something in the Forge is done: "Kai » 7x Gemstone Mixture finished forging [Warp to forge]".
 *
 * The time left of every forge slot is read from two places, and saved per profile so it also works after a
 * restart or away from them:
 * - the "Forges:" widget of the tab list (` 1) Pendant of Divan: 3h 12m`, `Ready!` when done, `EMPTY`, `LOCKED`)
 * - the Forge menu, whose items show `Time Remaining: 3h 12m` until they can be claimed.
 * Both show every slot, so each read is the whole Forge: what it no longer has was claimed. The same item in several
 * slots stays one slot each. The message comes once per item, when its time is up, the same items together.
 *
 * The same slots fill the Forge HUD, where the same item finishing within 5 minutes is one line ("7x Gemstone
 * Mixture", with the time of the last one). Clicks in the Forge menus go as middle clicks, like in the experiments,
 * so nothing sticks to the cursor.
 */
@KaiModule
object ForgeNotifier {
    private val notify get() = Kai.config.mining.forgeHud.finishedMessage
    private val hud get() = Kai.config.mining.forgeHud

    /** The slots are read for the message or for the HUD. */
    private val enabled get() = notify || hud.enabled

    class Slot {
        @Expose var item: String = ""

        /** When it finishes, in epoch millis. */
        @Expose var endsAt: Long = 0

        @Expose var notified: Boolean = false

        /** The end time was read from the Forge menu (to the second): the tab list never moves it. */
        @Expose var fromMenu: Boolean = false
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
     * Matches a whole read of the Forge ([seen]: item and time left of every busy slot) with the saved slots. Each saved
     * slot is matched once, by item and end time (a done one by item only), so 7 of the same item stay 7. Saved slots
     * that were not seen were claimed.
     *
     * The Forge menu shows the real time left, the tab list can be well off: a read of the tab list ([fromMenu] false)
     * matches by item whatever the time, and never moves an end time that came from the menu.
     */
    private fun sync(seen: List<Pair<String, Long>>, fromMenu: Boolean) {
        val slots = slots ?: return
        val now = System.currentTimeMillis()
        val left = slots.entries.toMutableList()
        val matched = mutableListOf<Slot>()
        // Done ones first, so they take the saved slots that are done too
        for ((item, millis) in seen.sortedBy { it.second }) {
            val endsAt = now + millis
            val entry = left.filter { it.value.item == item }.minByOrNull { (_, slot) ->
                if (millis == 0L && slot.endsAt <= now + MATCH_MILLIS) 0L else abs(slot.endsAt - endsAt)
            }?.takeIf { (_, slot) ->
                !fromMenu || (millis == 0L && slot.endsAt <= now + MATCH_MILLIS) || abs(slot.endsAt - endsAt) < MATCH_MILLIS
            }
            if (entry == null) {
                matched += Slot().also {
                    it.item = item
                    it.endsAt = endsAt
                    it.fromMenu = fromMenu
                }
                continue
            }
            left -= entry
            val slot = entry.value
            when {
                fromMenu -> {
                    // The menu is exact: its time wins (a done one keeps the time it finished)
                    if (millis > 0) slot.endsAt = endsAt
                    slot.fromMenu = true
                }
                // The tab list is rounded: only move the end when it is clearly off, and never one read in the menu
                !slot.fromMenu && millis > 0 && abs(slot.endsAt - endsAt) > 90_000 -> slot.endsAt = endsAt
            }
            matched += slot
        }
        slots.clear()
        matched.forEachIndexed { index, slot -> slots["slot$index"] = slot }
    }

    @HandleEvent
    fun onSecondPassed(event: SecondPassedEvent) {
        if (!enabled || !SkyBlockUtils.inSkyBlock) return
        readTabList()
        val slots = slots ?: return
        val now = System.currentTimeMillis()
        val finished = slots.values.filter { !it.notified && it.endsAt <= now }
        finished.forEach { it.notified = true }
        if (notify) finished.groupingBy { it.item }.eachCount().forEach { (item, count) -> sendFinished(item, count) }
        // Finished long ago: it was surely claimed
        slots.values.removeIf { it.notified && now - it.endsAt > 86_400_000L }
    }

    private fun readTabList() {
        val lines = TabListData.cleanLines
        val start = lines.indexOfFirst { it.trim() == "Forges:" }.takeIf { it >= 0 } ?: return
        val seen = mutableListOf<Pair<String, Long>>()
        var any = false
        for (line in lines.drop(start + 1)) {
            if (tabEmptyPattern.matcher(line).matches()) {
                any = true
                continue
            }
            val slot = tabSlotPattern.matcher(line)
            if (!slot.matches()) break
            val left = parseTime(slot.group("time")) ?: break
            seen += slot.group("item").trim() to left
            any = true
        }
        if (any) sync(seen, fromMenu = false)
    }

    @HandleEvent
    fun onInventoryOpen(event: InventoryOpenEvent) {
        // The pages of the Forge (Refine Ore, Item Casting…) have their own titles: a menu opened right after a Forge
        // menu, without closing the menus between them, is one too
        val chained = InventoryData.lastClosed.passedSince().inWholeMilliseconds < CHAIN_MILLIS
        forgeFlow = isForgeMenu(event.cleanInventoryName) || (forgeFlow && chained)
        readMenu(event)
    }

    /** Whether the open menu is one of the Forge (see [onInventoryOpen]). */
    private var forgeFlow = false
    private const val CHAIN_MILLIS = 1500L

    @HandleEvent
    fun onInventoryUpdated(event: InventoryUpdatedEvent) = readMenu(event)

    /** In the Forge menu, every item being forged shows its time left, or that it can be claimed. */
    private fun readMenu(event: InventoryEvent) {
        if (!enabled || event.cleanInventoryName != "The Forge") return
        // Only once the whole menu is there: while it loads it has some items but not the Close button yet, and a read
        // of half a Forge would take the slots it does not show for claimed ones
        if (event.items.values.none { it.hoverName.string.removeColor().trim() == "Close" }) return
        val seen = mutableListOf<Pair<String, Long>>()
        for ((_, stack) in event.items.entries.sortedBy { it.key }) {
            val name = stack.hoverName.string.removeColor().trim()
            // The buttons ("Claim All"...) are not forged items
            if (name.startsWith("Claim", ignoreCase = true) || name == "Close") continue
            val lore = stack.getCleanLore().map { it.trim() }
            val left = lore.firstNotNullOfOrNull { line -> menuTimePattern.matchMatcher(line) { parseTime(group("time")) } }
                ?: if (lore.any { it.startsWith("Click to claim", ignoreCase = true) }) 0L else continue
            seen += name to left
        }
        sync(seen, fromMenu = true)
    }

    /** Clicks in the Forge menus go as middle clicks, like in the experiments: nothing sticks to the cursor. */
    @HandleEvent(onlyOnSkyblock = true)
    fun onSlotClick(event: SlotClickEvent) {
        val name = InventoryData.openInventoryName?.removeColor()?.trim() ?: return
        if (!isForgeMenu(name)) {
            // A Forge page opened from a Forge menu, never the storage menus
            if (!forgeFlow || com.kai.utils.StorageMenus.isStorage(com.kai.utils.compat.McCompat.currentScreen())) return
        }
        if (event.slot?.container is net.minecraft.world.entity.player.Inventory) return
        val input = event.input
        if (input == net.minecraft.world.inventory.ContainerInput.PICKUP || input == net.minecraft.world.inventory.ContainerInput.QUICK_MOVE) {
            event.makePickblock()
        }
    }

    private fun isForgeMenu(name: String) =
        name == "The Forge" || name.startsWith("Select Process") || name.startsWith("Confirm Process") || name == "Forge"

    @HandleEvent
    fun onRender(event: GuiRenderEvent) = render(event.context)

    @HandleEvent
    fun onInventoryRender(event: InventoryRenderEvent) {
        if (hud.inMenus) render(event.context)
    }

    private fun render(context: GuiGraphicsExtractor) {
        if (!hud.enabled || !SkyBlockUtils.inSkyBlock) return
        val slots = slots?.values?.sortedBy { it.endsAt } ?: return
        if (slots.isEmpty()) return
        val now = System.currentTimeMillis()
        val lines = groups(slots).map { (item, count, endsAt) ->
            val left = endsAt - now
            val name = if (count > 1) "§7${count}x §f$item" else "§f$item"
            OverlayLine(name, cells = listOf(OverlayCell(if (left <= 0) "§a§lReady" else "§e${duration(left)}")))
        }
        hud.position.renderLines(context, lines, "Forge", title = "§lForge")
    }

    /**
     * The same item finishing within [GROUP_MILLIS] of the first of them is one line: item, how many, and when the last
     * one finishes. [slots] are sorted by end time.
     */
    private fun groups(slots: List<Slot>): List<Triple<String, Int, Long>> {
        val result = mutableListOf<Triple<String, Int, Long>>()
        val open = HashMap<String, Int>()
        val firstEnd = HashMap<Int, Long>()
        for (slot in slots) {
            val index = open[slot.item]?.takeIf { slot.endsAt - firstEnd.getValue(it) <= GROUP_MILLIS }
            if (index == null) {
                open[slot.item] = result.size
                firstEnd[result.size] = slot.endsAt
                result += Triple(slot.item, 1, slot.endsAt)
            } else {
                val group = result[index]
                result[index] = Triple(group.first, group.second + 1, maxOf(group.third, slot.endsAt))
            }
        }
        return result
    }

    /** "3h 12m", "12m 5s", "1d 3h". */
    private fun duration(millis: Long): String {
        val seconds = millis / 1000
        val d = seconds / 86_400
        val h = seconds % 86_400 / 3600
        val m = seconds % 3600 / 60
        val s = seconds % 60
        return when {
            d > 0 -> "${d}d ${h}h"
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m ${s}s"
            else -> "${s}s"
        }
    }

    private const val MATCH_MILLIS = 10 * 60_000L
    private const val GROUP_MILLIS = 5 * 60_000L

    private fun sendFinished(item: String, count: Int) {
        val warp = Component.literal("§e[Warp to forge]").withStyle {
            it.withClickEvent(ClickEvent.RunCommand("/warp forge"))
                .withHoverEvent(HoverEvent.ShowText(Component.literal("§eClick to warp to the Forge")))
        }
        val amount = if (count > 1) "§7${count}x " else ""
        ChatUtils.chat(Component.literal("$amount§e$item §afinished forging ").append(warp))
    }
}
