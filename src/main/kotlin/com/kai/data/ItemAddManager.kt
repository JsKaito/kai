package com.kai.data

import com.kai.utils.compat.McCompat
import com.kai.api.event.HandleEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.inventory.InventoryCloseEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.events.skyblock.ItemAddEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getFormattedName
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.SimpleTimeMark
import com.kai.utils.SimpleTimeMark.Companion.fromNow
import com.kai.utils.StringUtils.removeColor
import com.kai.utils.repopatterns.RepoPattern
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Detects items the player gains and posts [ItemAddEvent]:
 * - Inventory: compares the item counts every tick, only while no screen is open, so moving items from chests,
 *   shops or the bazaar is never counted.
 * - Sacks: reads the "[Sacks] +X items" chat message, whose hover lists every item.
 */
@KaiModule
object ItemAddManager {
    // REGEX-TEST: "  +12 Tarantula Web (Spider Sack)"
    private val sackChangePattern by RepoPattern.pattern(
        "data.sacks.change",
        " *(?<delta>[+-][\\d,]+) (?<item>.+) \\((?<sacks>.+)\\)",
    )

    private var lastCounts: Map<String, Int>? = null
    private val lastNames = mutableMapOf<String, String>()

    @HandleEvent
    fun onTick(event: TickEvent) {
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player
        // While a screen is open items move around; start counting again once it closes
        if (player == null || McCompat.currentScreen() != null) {
            lastCounts = null
            return
        }

        val counts = mutableMapOf<String, Int>()
        val inventory = player.inventory
        for (slot in 0 until MAIN_INVENTORY_SLOTS) {
            val stack = inventory.getItem(slot)
            if (stack.isEmpty) continue
            val id = stack.getInternalName() ?: continue
            counts[id] = (counts[id] ?: 0) + stack.count
            lastNames[id] = stack.getFormattedName()
        }

        val previous = lastCounts
        lastCounts = counts
        if (previous == null) return

        for ((id, count) in counts) {
            val gained = count - (previous[id] ?: 0)
            if (gained > 0) pending += PendingGain(id, lastNames[id] ?: id, gained, SimpleTimeMark.now())
        }
    }

    /**
     * A gain waits a moment before it is posted, so the chat message that explains it can arrive first (like
     * "Moved 10 Wheat from your Sacks to your inventory."): items taken out of a sack are not new items.
     */
    private class PendingGain(val id: String, val name: String, val amount: Int, val at: SimpleTimeMark)

    private class Ignore(val matches: (String) -> Boolean, val until: SimpleTimeMark)

    private val pending = mutableListOf<PendingGain>()
    private val ignores = mutableListOf<Ignore>()

    // REGEX-TEST: Moved 10 Wheat from your Sacks to your inventory.
    private val sackToInventoryPattern by RepoPattern.pattern(
        "data.sacks.to.inventory",
        "Moved [\\d,]* ?(?<name>.+) from your Sacks to your inventory\\.",
    )

    private var inSackInventory = false
    private var lastSackInventoryLeave = SimpleTimeMark.farPast()

    @HandleEvent
    fun onInventoryOpen(event: InventoryOpenEvent) {
        if (event.cleanInventoryName.contains("Sack")) inSackInventory = true
    }

    @HandleEvent
    fun onInventoryClose(event: InventoryCloseEvent) {
        if (inSackInventory) {
            inSackInventory = false
            lastSackInventoryLeave = SimpleTimeMark.now()
        }
    }

    @HandleEvent
    fun postPendingGains(event: TickEvent) {
        ignores.removeAll { it.until.isInPast() }
        val iterator = pending.iterator()
        while (iterator.hasNext()) {
            val gain = iterator.next()
            if (gain.at.passedSince() < GAIN_DELAY) continue
            iterator.remove()
            if (ignores.any { it.matches(gain.name.removeColor()) }) continue
            ItemAddEvent(gain.id, gain.name, gain.amount, ItemAddEvent.Source.INVENTORY).post()
        }
    }

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        lastCounts = null
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        sackToInventoryPattern.matchMatcher(event.cleanMessage.trim()) {
            val name = group("name").trim()
            ignores += Ignore({ it.contains(name, ignoreCase = true) }, 1.seconds.fromNow())
        }
        if (!event.cleanMessage.startsWith("[Sacks]")) return
        // Putting items into a sack, or the sack menu itself, is not a new item
        if (inSackInventory || lastSackInventoryLeave.passedSince() < 10.seconds) return
        val hoverText = findHoverTexts(event.chatComponent)
            .map { it.removeColor() }
            .firstOrNull { it.startsWith("Added") } ?: return

        for (line in hoverText.lines()) {
            val matcher = sackChangePattern.matcher(line)
            if (!matcher.matches()) continue
            val amount = matcher.group("delta").replace(",", "").toIntOrNull() ?: continue
            if (amount <= 0) continue
            val name = matcher.group("item").trim()
            ItemAddEvent(nameToId(name), "§f$name", amount, ItemAddEvent.Source.SACKS).post()
        }
    }

    /** All hover texts in a chat component and its children. */
    private fun findHoverTexts(component: Component): List<String> = buildList {
        (component.style.hoverEvent as? HoverEvent.ShowText)?.let { add(it.value().string) }
        component.siblings.forEach { addAll(findHoverTexts(it)) }
    }

    /**
     * Turns an item name into its SkyBlock id, like "Tarantula Web" -> "TARANTULA_WEB". It works for most
     * sack items; the repository can be used later for exceptions.
     */
    fun nameToId(name: String): String {
        val clean = name.removeColor().trim()
        // The official item list knows names that do not match their id, like "Emperor's Skull" (DIVER_FRAGMENT)
        ItemPriceApi.idOfName(clean)?.let { return it }
        return clean.uppercase().replace("'", "").replace(" ", "_")
    }

    private const val MAIN_INVENTORY_SLOTS = 36
    private val GAIN_DELAY = 300.milliseconds
}
