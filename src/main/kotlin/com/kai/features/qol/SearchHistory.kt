package com.kai.features.qol

import com.kai.Kai
import com.kai.access.SignEditAccess
import com.kai.config.ConfigManager
import com.kai.data.ItemPriceApi
import com.kai.api.event.HandleEvent
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.features.trading.BazaarPanel
import com.kai.utils.ItemUtils.getCleanName
import com.kai.module.KaiModule
import com.kai.utils.SkyBlockUtils
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen

/**
 * Search history, like Skyblocker's search overlay: Hypixel's search signs (the ones that say "Enter query", opened by
 * the Search button of the Auction House, the Bazaar, the Museum or the pets menu) get a panel next to them with your recent searches
 * of that place and, while typing, item names that match. Click one to search it. Every search sent from those signs is remembered, the newest first.
 */
@KaiModule
object SearchHistory {
    private val config get() = Kai.config.qol.searchHistory

    enum class Place(val label: String) {
        AUCTION("Auction House"),
        BAZAAR("Bazaar"),
        MUSEUM("Museum"),
        PETS("Pets"),
        OTHER("Search"),
    }

    private val panel = BazaarPanel("search_history")

    /** The title of the last menu opened and when: the search sign opens right after it closes. */
    private var lastMenuTitle = ""
    private var lastMenuAt = 0L

    /** The search sign open now, and its place. */
    private var signScreen: AbstractSignEditScreen? = null
    private var place: Place? = null

    /** Lines of the sign that are part of the query (Hypixel's arrows and "Enter query" lines are not). */
    private var queryLines = listOf(0)

    /** Your pets, as seen in the pets menu, for the suggestions of its search. */
    private val petNames = linkedSetOf<String>()
    private val petName = Regex("""^(?:⭐ ?)?\[Lvl \d+] (.+)$""")

    @HandleEvent(onlyOnSkyblock = true)
    fun onPetsOpen(event: InventoryOpenEvent) = readPets(event)

    @HandleEvent(onlyOnSkyblock = true)
    fun onPetsUpdated(event: InventoryUpdatedEvent) = readPets(event)

    private fun readPets(event: InventoryEvent) {
        if (!event.cleanInventoryName.trim().startsWith("Pets")) return
        for (stack in event.items.values) {
            petName.find(stack.getCleanName().trim())?.let { petNames += it.groupValues[1].trim() }
        }
    }

    init {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen is AbstractContainerScreen<*>) {
                lastMenuTitle = screen.title.string
                lastMenuAt = System.currentTimeMillis()
                return@register
            }
            if (screen !is AbstractSignEditScreen || screen === signScreen) return@register
            val access = screen as? SignEditAccess ?: return@register
            val found = placeOf(access.`kai$lines`()) ?: return@register
            signScreen = screen
            place = found
            panel.clear()
            ScreenEvents.afterExtract(screen).register { _, context, mouseX, mouseY, _ ->
                if (!config.enabled) return@register
                val rows = rows(access)
                if (rows.isEmpty()) return@register
                val title = "§b⌕ ${found.label}"
                val width = panel.width(title, rows).coerceAtLeast(120)
                val height = panel.height(rows)
                val x = (screen.width / 2 - 70 - width).coerceAtLeast(2)
                val y = ((screen.height - height) / 2).coerceAtLeast(4)
                panel.draw(context, x, y, title, rows, mouseX, mouseY, width)
            }
            // The sign is sent to the server when the screen is removed (Done, Escape, Enter): remember the search
            ScreenEvents.remove(screen).register { _ ->
                if (signScreen === screen) signScreen = null
                if (config.enabled) remember(found, query(access))
            }
        }
    }

    /** The place of a search sign, or null when the sign is not a search. */
    private fun placeOf(lines: Array<String>): Place? {
        if (!SkyBlockUtils.inSkyBlock) return null
        if (lines.none { it.trim().equals("Enter query", ignoreCase = true) }) return null
        // Lines that are not Hypixel's hints can hold the query (it is split over two lines when long)
        queryLines = (0..1).filter { i -> lines.getOrNull(i)?.let { isQueryLine(it) } == true }.ifEmpty { listOf(0) }
        val title = if (System.currentTimeMillis() - lastMenuAt < 5_000) lastMenuTitle else ""
        return when {
            "Auction" in title || "Cosmetics" in title -> Place.AUCTION
            "Bazaar" in title -> Place.BAZAAR
            "Museum" in title -> Place.MUSEUM
            title.startsWith("Pets") -> Place.PETS
            else -> Place.OTHER
        }
    }

    private fun isQueryLine(line: String): Boolean {
        val text = line.trim()
        return !text.equals("Enter query", ignoreCase = true) && !(text.isNotEmpty() && text.all { it == '^' })
    }

    private fun query(sign: SignEditAccess): String {
        val lines = sign.`kai$lines`()
        return queryLines.mapNotNull { lines.getOrNull(it)?.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
    }

    // ---- History

    private fun history(place: Place): MutableList<String> = config.history.getOrPut(place.name) { mutableListOf() }

    private fun remember(place: Place, search: String) {
        if (search.isBlank()) return
        val list = history(place)
        list.removeAll { it.equals(search, ignoreCase = true) }
        list.add(0, search)
        val max = config.length.toInt().coerceIn(3, 25)
        while (list.size > max) list.removeAt(list.size - 1)
        ConfigManager.saveConfig()
    }

    // ---- Panel

    private fun rows(sign: SignEditAccess): List<BazaarPanel.Row> {
        val place = place ?: return emptyList()
        val typed = query(sign)
        val rows = mutableListOf<BazaarPanel.Row>()

        val recent = history(place).filter { typed.isEmpty() || it.contains(typed, ignoreCase = true) }
        if (recent.isNotEmpty()) {
            rows += BazaarPanel.Row("§7Recent searches")
            for (search in recent) {
                rows += BazaarPanel.Row("§f$search", tooltip = "§eClick: search it") { _ -> search(sign, search) }
            }
        }

        if (config.suggestions && typed.length >= 2) {
            val shown = recent.map { it.lowercase() }.toSet()
            val matches = suggestions(place, typed).filter { it.lowercase() !in shown }.take(SUGGESTIONS)
            if (matches.isNotEmpty()) {
                if (rows.isNotEmpty()) rows += BazaarPanel.Row.SEPARATOR
                rows += BazaarPanel.Row("§7Suggestions")
                for (name in matches) rows += BazaarPanel.Row("§b$name", tooltip = "§eClick: search it") { _ -> search(sign, name) }
            }
        }

        if (rows.isEmpty() && typed.isEmpty()) rows += BazaarPanel.Row("§8Your searches will show here")
        return rows
    }

    private const val SUGGESTIONS = 6

    private var suggestionsFor = ""
    private var suggestionsPlace: Place? = null
    private var suggestionsCache = listOf<String>()

    /**
     * Names containing [typed], names starting with it first, each place from its own things: the bazaar its products,
     * the auction house the items that are not on the bazaar, the pets menu your pets, the rest every item.
     */
    private fun suggestions(place: Place, typed: String): List<String> {
        if (typed == suggestionsFor && place == suggestionsPlace) return suggestionsCache
        val lower = typed.lowercase()
        val pool: Sequence<String> = when (place) {
            Place.PETS -> petNames.asSequence()
            else -> ItemPriceApi.itemNames().entries.asSequence()
                .filter { (id, _) ->
                    when (place) {
                        Place.BAZAAR -> ItemPriceApi.bazaarId(id) != null
                        Place.AUCTION -> ItemPriceApi.bazaarId(id) == null
                        else -> true
                    }
                }
                .map { it.value }
        }
        val names = pool
            .map { it.replace(Regex("§."), "").trim() }
            .filter { it.lowercase().contains(lower) }
            .distinct()
            .sortedWith(compareBy<String>({ !it.lowercase().startsWith(lower) }, { it.length }, { it }))
            .take(SUGGESTIONS * 2)
            .toList()
        suggestionsFor = typed
        suggestionsPlace = place
        suggestionsCache = names
        return names
    }

    /** Types [search] in the sign (over two lines when it is long and the sign has room) and sends it. */
    private fun search(sign: SignEditAccess, search: String) {
        val (first, second) = split(search)
        if (queryLines.size >= 2) {
            sign.`kai$setLine`(queryLines[1], second)
            sign.`kai$setLine`(queryLines[0], first)
        } else {
            sign.`kai$setLine`(queryLines[0], search)
        }
        sign.`kai$done`()
    }

    /** Splits a search over two sign lines of up to 15 characters without cutting a word, like Skyblocker. */
    private fun split(text: String): Pair<String, String> {
        if (text.length <= 15) return text to ""
        val index = text.lastIndexOf(' ', 15)
        if (index == -1) return text to ""
        return text.substring(0, index) to text.substring(index + 1).trim()
    }
}
