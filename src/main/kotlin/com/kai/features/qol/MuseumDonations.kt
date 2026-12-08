package com.kai.features.qol

import com.google.gson.JsonObject
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.ItemPriceApi
import com.kai.data.ProfileStorageData
import com.kai.events.inventory.InventoryCloseEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.inventory.SlotClickEvent
import com.kai.events.inventory.ToolTipEvent
import com.kai.module.KaiModule
import com.kai.utils.ApiUtils
import com.kai.utils.ItemUtils.getExtraAttributes
import com.kai.utils.ItemUtils.getSkyBlockId
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.removeColor
import net.minecraft.world.item.ItemStack

/**
 * Like NEU's museum tooltips: items that can be donated to the museum say in their tooltip whether they are already in
 * yours. What can be donated comes from the NEU repository (constants/museum.json); what is donated is learned, per
 * profile, when the museum menus are opened ("Museum ➜ ..."): a real item or a lime dye is donated, a gray dye is not.
 * Donations confirmed in "Confirm Donation" and items with Hypixel's "donated_museum" mark count too. Donating an item
 * also counts its lower tiers (Diver Armor once Abyssal is donated), as the museum does.
 */
@KaiModule
object MuseumDonations {
    private const val MUSEUM_URL = "https://raw.githubusercontent.com/NotEnoughUpdates/NotEnoughUpdates-REPO/master/constants/museum.json"
    private const val REFRESH_MILLIS = 3L * 60 * 60 * 1000

    /** The confirm button of "Confirm Donation". */
    private const val CONFIRM_SLOT = 20

    private val museumTitle = Regex("^Museum ?[➜→>:-] ?\\S.*")

    private class Data(
        /** Museum id (item or armor set) -> its category ("combat", "special"...). */
        val categories: Map<String, String>,
        /** Armor piece -> its set id. */
        val pieceToSet: Map<String, String>,
        /** Armor set id -> its pieces. */
        val setPieces: Map<String, List<String>>,
        /** Other ids of the same item (starred, celebration...) -> the museum id. */
        val mapped: Map<String, String>,
        /** Item -> the lower tier counted with it. */
        val lowerTier: Map<String, String>,
        /** Armor set names that do not match their id -> the set id. */
        val setExceptions: Map<String, String>,
    )

    @Volatile
    private var data: Data? = null

    private var openTitle: String? = null
    private var confirmItems: List<ItemStack> = emptyList()

    init {
        Thread({
            while (true) {
                runCatching { download() }.onFailure { Kai.logger.warn("Could not download the museum items", it) }
                Thread.sleep(REFRESH_MILLIS)
            }
        }, "Kai-museum").apply { isDaemon = true }.start()
    }

    private fun download() {
        val json = ApiUtils.getJson(MUSEUM_URL)?.asJsonObject ?: return
        val categories = HashMap<String, String>()
        json.getAsJsonObject("items")?.entrySet()?.forEach { (category, items) ->
            items.asJsonArray.forEach { categories[it.asString] = category }
        }
        val setPieces = json.getAsJsonObject("sets_to_items")?.entrySet()?.associate { (set, pieces) ->
            set to pieces.asJsonArray.map { it.asString }
        }.orEmpty()
        val pieceToSet = HashMap<String, String>()
        for ((set, pieces) in setPieces) pieces.forEach { pieceToSet.putIfAbsent(it, set) }
        data = Data(
            categories,
            pieceToSet,
            setPieces,
            json.strings("mapped_ids"),
            json.strings("children"),
            json.strings("set_exceptions"),
        )
    }

    private fun JsonObject.strings(key: String): Map<String, String> =
        getAsJsonObject(key)?.entrySet()?.associate { it.key to it.value.asString }.orEmpty()

    /** The museum id (item or armor set) of a SkyBlock item id, or null when it cannot be donated. */
    private fun museumId(data: Data, itemId: String): String? {
        val id = data.mapped[itemId] ?: itemId.removePrefix("STARRED_")
        if (id in data.categories) return id
        return data.pieceToSet[id]?.takeIf { it in data.categories }
    }

    private fun isDonated(museumId: String): Boolean =
        ProfileStorageData.profileSpecific?.museumDonated?.contains(museumId) == true

    @HandleEvent
    fun onToolTip(event: ToolTipEvent) {
        if (!SkyBlockUtils.inSkyBlock || !Kai.config.inventory.tooltips.museumDonations) return
        val data = data ?: return
        val itemId = event.itemStack.getSkyBlockId() ?: return
        val museumId = museumId(data, itemId) ?: return
        // Not in the museum menus themselves, which already say it
        if (openTitle?.let { museumTitle.matches(it) } == true) return
        val storage = ProfileStorageData.profileSpecific ?: return
        val donated = isDonated(museumId) || event.itemStack.getExtraAttributes().getBooleanOr("donated_museum", false)
        when {
            donated -> event.addLine("§dMuseum: §a✔ Donated")
            // Unknown until the museum was opened once on this profile; special items are never "missing"
            storage.museumVisited && data.categories[museumId] != "special" -> event.addLine("§dMuseum: §c✖ Not Donated")
        }
    }

    @HandleEvent
    fun onInventoryOpen(event: InventoryOpenEvent) = read(event.cleanInventoryName, event.items)

    @HandleEvent
    fun onInventoryUpdated(event: InventoryUpdatedEvent) = read(event.cleanInventoryName, event.items)

    @HandleEvent
    fun onInventoryClose(event: InventoryCloseEvent) {
        openTitle = null
        confirmItems = emptyList()
    }

    @HandleEvent
    fun onSlotClick(event: SlotClickEvent) {
        if (openTitle != "Confirm Donation" || event.slotId != CONFIRM_SLOT) return
        val data = data ?: return
        val ids = confirmItems.mapNotNull { stack -> stack.getSkyBlockId()?.let { museumId(data, it) } }
        if (ids.isNotEmpty()) add(data, ids, emptyList())
    }

    private fun read(title: String, items: Map<Int, ItemStack>) {
        openTitle = title
        if (!SkyBlockUtils.inSkyBlock) return
        val data = data ?: return
        if (title == "Confirm Donation") {
            confirmItems = items.filterKeys { it < 18 }.values.toList()
            return
        }
        if (!museumTitle.matches(title)) return
        val armorPage = title.contains("Armor", ignoreCase = true)
        val donated = mutableListOf<String>()
        val missing = mutableListOf<String>()
        for ((slot, stack) in items) {
            // The items of a page; the rest are buttons
            if (slot % 9 !in 1..7 || slot !in 9..44) continue
            when (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.item).path) {
                "lime_dye" -> idOfName(data, stack, armorPage)?.let { donated += it }
                "gray_dye" -> idOfName(data, stack, armorPage)?.let { missing += it }
                else -> stack.getSkyBlockId()?.let { museumId(data, it) }?.let { donated += it }
            }
        }
        add(data, donated, missing, visited = true)
    }

    /** The museum id of a dye placeholder, from its name ("Abyssal Armor", "Aspect of the Jerry"). */
    private fun idOfName(data: Data, stack: ItemStack, armorPage: Boolean): String? {
        val name = stack.hoverName.string.removeColor().trim()
        val set = name.replace("'s", "").replace("- ", "").lowercase().trim()
            .removeSuffix(" armor").removeSuffix(" equipment").removeSuffix(" set").trim()
            .replace(' ', '_').uppercase()
        val asSet = (data.setExceptions[set] ?: set).let { if (it in data.setPieces) it else "${it}_ARMOR".takeIf { a -> a in data.setPieces } }
        if (asSet != null && asSet in data.categories) return asSet
        if (armorPage) return null
        return ItemPriceApi.idOfName(name)?.let { museumId(data, it) }
    }

    private fun add(data: Data, donated: List<String>, missing: List<String>, visited: Boolean = false) {
        val storage = ProfileStorageData.profileSpecific ?: return
        if (visited) storage.museumVisited = true
        for (id in donated) {
            var current: String? = id
            val seen = HashSet<String>()
            // The lower tiers count once the better one is donated
            while (current != null && seen.add(current)) {
                storage.museumDonated += current
                current = data.lowerTier[current]
            }
        }
        // A gray dye means it is not (or no longer) there; never undo a lower tier counted from a better one
        for (id in missing) if (data.lowerTier.none { (better, lower) -> lower == id && better in storage.museumDonated }) {
            storage.museumDonated -= id
        }
    }
}
