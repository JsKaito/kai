package com.kai.data

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.module.KaiModule
import com.kai.utils.ApiUtils
import java.util.concurrent.CompletableFuture

/**
 * Item prices by SkyBlock id, refreshed every 10 minutes:
 * - Bazaar items from the official Hypixel API
 * - Auction items from the lowest BIN list SkyHanni uses (Elite API)
 * - NPC sell prices from the official Hypixel item list, for Ironman
 *
 * Which price is used is chosen once for the whole mod in General: Ironman Mode (NPC prices), otherwise the Price
 * Source. See [getPrice].
 */
@KaiModule
object ItemPriceApi {
    enum class PriceSource(private val displayName: String) {
        INSTANT_SELL("Instant Sell"),
        SELL_OFFER("Sell Offer"),

        /** What an NPC pays. */
        NPC("NPC"),

        /** The best of the bazaar (either way), the lowest BIN and the NPC price. */
        HIGHEST("Highest"),
        ;

        override fun toString() = displayName
    }

    private const val BAZAAR_URL = "https://api.hypixel.net/v2/skyblock/bazaar"
    // Same auction price source SkyHanni uses
    private const val LOWEST_BIN_URL = "https://api.eliteskyblock.com/resources/auctions/neu?mode=smooth"
    // NEU table "bazaar id -> item id", the same SkyHanni uses. Needed for attribute shards: the item
    // ATTRIBUTE_SHARD_ATTACK_SPEED;1 (Inferno Demonlord Shard) is sold on the bazaar as SHARD_BURNINGSOUL.
    private const val BAZAAR_STOCKS_URL =
        "https://raw.githubusercontent.com/NotEnoughUpdates/NotEnoughUpdates-REPO/master/constants/bazaarstocks.json"
    // The official item list, with the NPC sell price of every item that has one
    private const val ITEMS_URL = "https://api.hypixel.net/v2/resources/skyblock/items"
    private const val REFRESH_SECONDS = 600

    /** The bazaar price chosen in General > Price Source. */
    val source: PriceSource get() = Kai.config.general.priceSource

    /** General > Ironman Mode: every price is what an NPC pays. */
    val ironman: Boolean get() = Kai.config.general.ironmanMode

    /** Item id -> bazaar id, for items whose bazaar id differs from their item id. */
    private var itemToBazaarId = mapOf<String, String>()

    /** Price when selling instantly to buy orders. */
    private var bazaarInstantSell = mapOf<String, Double>()

    /** Price when creating a sell offer (the lowest current sell order). */
    private var bazaarSellOffer = mapOf<String, Double>()

    private var lowestBin = mapOf<String, Double>()

    /** What an NPC pays for one item. */
    private var npcPrices = mapOf<String, Double>()

    /** Item name in lower case -> SkyBlock id, from the official item list ("Emperor's Skull" -> DIVER_FRAGMENT). */
    private var namesToIds = mapOf<String, String>()

    /** The id of an item by its display name, or null if the item list does not know it. */
    fun idOfName(name: String): String? = namesToIds[name.lowercase()]

    /** The raw official item list (material, skin, tier...), for the icon picker. Null until loaded. */
    @Volatile
    var skyblockItems: com.google.gson.JsonArray? = null
        private set

    private var idsToNames = mapOf<String, String>()

    /** The display name of an item by its id, or null if the item list does not know it. */
    fun nameOfId(id: String): String? = idsToNames[id]

    /** Every item of the official item list: id -> display name. Empty until loaded. */
    fun itemNames(): Map<String, String> = idsToNames

    init {
        refresh()
    }

    @HandleEvent
    fun onSecondPassed(event: SecondPassedEvent) {
        if (event.repeatSeconds(REFRESH_SECONDS)) refresh()
    }

    fun refresh() {
        CompletableFuture.runAsync {
            ApiUtils.getJson(BAZAAR_STOCKS_URL)?.asJsonArray?.let { stocks ->
                itemToBazaarId = stocks.mapNotNull { entry ->
                    val obj = entry.asJsonObject
                    val stock = obj.get("stock")?.asString ?: return@mapNotNull null
                    val id = obj.get("id")?.asString ?: return@mapNotNull null
                    id to stock
                }.toMap()
            }
            ApiUtils.getJson(BAZAAR_URL)?.asJsonObject?.getAsJsonObject("products")?.let { products ->
                val instant = mutableMapOf<String, Double>()
                val offer = mutableMapOf<String, Double>()
                for ((id, product) in products.entrySet()) {
                    val status = product.asJsonObject.getAsJsonObject("quick_status") ?: continue
                    instant[id] = status.get("sellPrice").asDouble
                    offer[id] = status.get("buyPrice").asDouble
                }
                bazaarInstantSell = instant
                bazaarSellOffer = offer
            }
            ApiUtils.getJson(ITEMS_URL)?.asJsonObject?.getAsJsonArray("items")?.let { items ->
                skyblockItems = items
                val names = mutableMapOf<String, String>()
                val idNames = mutableMapOf<String, String>()
                for (entry in items) {
                    val item = entry.asJsonObject
                    val name = item.get("name")?.asString ?: continue
                    val id = item.get("id")?.asString ?: continue
                    names.putIfAbsent(name.lowercase(), id)
                    idNames[id] = name
                }
                namesToIds = names
                idsToNames = idNames
                npcPrices = items.mapNotNull { entry ->
                    val item = entry.asJsonObject
                    val price = item.get("npc_sell_price")?.asDouble ?: return@mapNotNull null
                    val id = item.get("id")?.asString ?: return@mapNotNull null
                    id to price
                }.toMap()
            }
            ApiUtils.getJson(LOWEST_BIN_URL)?.asJsonObject?.let { json ->
                lowestBin = json.entrySet().associate { (id, price) -> id to price.asDouble }
            }
            Kai.logger.info(
                "Loaded ${bazaarInstantSell.size} bazaar, ${lowestBin.size} auction and ${npcPrices.size} NPC prices, and ${itemToBazaarId.size} bazaar ids",
            )
            if (Kai.isDevEnvironment) {
                val shard = "ATTRIBUTE_SHARD_ATTACK_SPEED;1"
                Kai.logger.info("Price check: $shard (bazaar ${itemToBazaarId[shard]}) = ${getPrice(shard)}")
            }
        }
    }

    /** Every bazaar product id, and the item id of the products whose bazaar id differs from it. */
    val bazaarProducts: Set<String> get() = bazaarSellOffer.keys
    val bazaarProductToItem: Map<String, String> get() = itemToBazaarId.entries.associate { (item, bazaar) -> bazaar to item }

    /** Every item id with a lowest BIN price. */
    val lowestBinIds: Set<String> get() = lowestBin.keys

    /** The bazaar product id of an item id, or null if the item is not sold on the bazaar. */
    fun bazaarId(id: String): String? {
        itemToBazaarId[id]?.let { return it }
        if (id in bazaarSellOffer || id in bazaarInstantSell) return id
        return "ENCHANTMENT_${id.replace(';', '_')}".takeIf { it in bazaarSellOffer || it in bazaarInstantSell }
    }

    /** The highest buy order of a bazaar item: what you get selling instantly. Null when nobody is buying. */
    fun bazaarBuyOrder(id: String): Double? = bazaarId(id)?.let { bazaarInstantSell[it] }?.takeIf { it > 0 }

    /** The lowest sell offer of a bazaar item: what you pay buying instantly. Null when nobody is selling. */
    fun bazaarSellOffer(id: String): Double? = bazaarId(id)?.let { bazaarSellOffer[it] }?.takeIf { it > 0 }

    /** The cheapest Buy It Now auction of an item, or null if none is listed. */
    fun lowestBin(id: String): Double? = lowestBin[id]?.takeIf { it > 0 }

    /** What an NPC pays for one item, or null. */
    fun npcPrice(id: String): Double? = npcPrices[id]?.takeIf { it > 0 }

    /** Whether any price was loaded yet. */
    val loaded: Boolean get() = bazaarSellOffer.isNotEmpty() || lowestBin.isNotEmpty()

    /**
     * Price of one item by its NEU id, or null if it has no known price. In Ironman Mode it is what an NPC pays;
     * otherwise the bazaar price of [source], or the lowest BIN for items not on the bazaar.
     * - Attribute shards like "ATTRIBUTE_SHARD_ATTACK_SPEED;1" use their bazaar id from the NEU table ("SHARD_BURNINGSOUL")
     * - Enchanted books like "BANE_OF_ARTHROPODS;6" are looked up on the bazaar as "ENCHANTMENT_BANE_OF_ARTHROPODS_6"
     */
    fun getPrice(id: String, source: PriceSource = this.source): Double? {
        if (ironman || source == PriceSource.NPC) return npcPrices[id]?.takeIf { it > 0 }
        if (source == PriceSource.HIGHEST) {
            return listOfNotNull(
                getPrice(id, PriceSource.INSTANT_SELL),
                getPrice(id, PriceSource.SELL_OFFER),
                npcPrices[id]?.takeIf { it > 0 },
            ).maxOrNull()
        }
        val prices = when (source) {
            PriceSource.INSTANT_SELL -> bazaarInstantSell
            else -> bazaarSellOffer
        }
        val bazaarId = itemToBazaarId[id] ?: if (id in prices) id else "ENCHANTMENT_${id.replace(';', '_')}"
        return prices[bazaarId]?.takeIf { it > 0 } ?: lowestBin[id]
    }
}
