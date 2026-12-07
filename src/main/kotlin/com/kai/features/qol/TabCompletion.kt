package com.kai.features.qol

import com.kai.Kai
import com.kai.data.EnchantData
import com.kai.data.ItemPriceApi
import com.kai.module.KaiModule
import com.kai.utils.ApiUtils
import com.kai.utils.SkyBlockUtils
import com.mojang.brigadier.suggestion.SuggestionsBuilder

/**
 * TAB completion for Hypixel's own commands, the way Skyblocker and SkyHanni do it:
 * - /ahs, /ahsearch: every item sold on the auction house (names of the items with a lowest BIN)
 * - /bz, /baz, /bazaar: every bazaar product (enchanted books by their enchantment name)
 * - /call: every Abiphone contact, with the call names Hypixel accepts (NEU repo constants/abiphone.json)
 * - /gfs, /getfromsacks: every item that fits in a sack, with underscores ([GetFromSacksCommand] turns them back)
 *
 * Hypixel sends these commands with its own (empty) suggestions, so the client command tree can't add to them. The
 * brigadier mixin asks [suggest] first and, when it answers, shows only these.
 */
@KaiModule
object TabCompletion {
    private const val ABIPHONE_URL = "https://raw.githubusercontent.com/NotEnoughUpdates/NotEnoughUpdates-REPO/master/constants/abiphone.json"

    private val AUCTION = setOf("ahs", "ahsearch")
    private val BAZAAR = setOf("bz", "baz", "bazaar")
    private val SACKS = setOf("gfs", "getfromsacks")
    private const val CALL = "call"

    @Volatile
    private var contacts: List<String> = emptyList()

    /** Lists built from the price data, rebuilt only when that data changes. */
    private var bazaarSource: Any? = null
    private var bazaarItems: Any? = null
    private var bazaarNames: List<String> = emptyList()
    private var auctionSource: Any? = null
    private var auctionItems: Any? = null
    private var auctionNames: List<String> = emptyList()

    init {
        Thread({ loadContacts() }, "Kai-abiphone").apply { isDaemon = true }.start()
    }

    private fun loadContacts() {
        val json = ApiUtils.getJson(ABIPHONE_URL)?.asJsonObject ?: return
        val names = sortedSetOf<String>()
        for ((npc, value) in json.entrySet()) {
            val callNames = value.asJsonObject.getAsJsonArray("callNames")
            if (callNames != null && callNames.size() > 0) {
                callNames.forEach { names.add(it.asString) }
            } else {
                names.add(npc.lowercase())
            }
        }
        contacts = names.toList()
    }

    private fun bazaar(): List<String> {
        val products = ItemPriceApi.bazaarProducts
        if (products !== bazaarSource || ItemPriceApi.skyblockItems !== bazaarItems) {
            bazaarItems = ItemPriceApi.skyblockItems
            val toItem = ItemPriceApi.bazaarProductToItem
            bazaarNames = products.mapNotNull { product -> bazaarName(toItem[product] ?: product) }.distinct().sorted()
            bazaarSource = products
        }
        return bazaarNames
    }

    /** "ENCHANTED_COAL" -> "Enchanted Coal"; "ENCHANTMENT_ULTIMATE_WISE_5" -> the enchantment name. */
    private fun bazaarName(id: String): String? {
        ItemPriceApi.nameOfId(id)?.let { return clean(it) }
        if (id.startsWith("ENCHANTMENT_")) {
            val nbt = id.removePrefix("ENCHANTMENT_").substringBeforeLast('_').lowercase()
            return EnchantData.byNbtName(nbt)?.loreName
                ?: nbt.removePrefix("ultimate_").split('_').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
        }
        return null
    }

    private fun auction(): List<String> {
        val ids = ItemPriceApi.lowestBinIds
        if (ids !== auctionSource || ItemPriceApi.skyblockItems !== auctionItems) {
            auctionItems = ItemPriceApi.skyblockItems
            auctionNames = ids.mapNotNull { ItemPriceApi.nameOfId(it)?.let(::clean) }.distinct().sorted()
            auctionSource = ids
        }
        return auctionNames
    }

    /** Without color codes or symbols the chat can't type. */
    private fun clean(name: String): String = name.replace(Regex("§."), "").trim()

    /**
     * The suggestions for [beforeCursor] (the chat text up to the cursor, with its "/"), or null when it is not one of
     * these commands and the normal suggestions should be shown.
     */
    @JvmStatic
    fun suggest(beforeCursor: String): SuggestionsBuilder? {
        if (!Kai.config.commands.tabCompletion || !SkyBlockUtils.inSkyBlock) return null
        val slash = if (beforeCursor.startsWith("/")) 1 else 0
        val space = beforeCursor.indexOf(' ', slash)
        if (space < 0) return null
        val command = beforeCursor.substring(slash, space).lowercase()
        val argumentStart = space + 1
        val argument = beforeCursor.substring(argumentStart)

        if (command in SACKS) {
            // One word, followed by the amount: only the word being typed is completed
            val wordStart = argumentStart + argument.lastIndexOf(' ') + 1
            return build(beforeCursor, wordStart, GetFromSacksCommand.suggestions())
        }
        val options = when {
            command in AUCTION -> auction()
            command in BAZAAR -> bazaar()
            command == CALL -> contacts
            else -> return null
        }
        return build(beforeCursor, argumentStart, options)
    }

    /** Every option that contains what is typed from [start], the ones that start with it first. */
    private fun build(beforeCursor: String, start: Int, options: List<String>): SuggestionsBuilder {
        val typed = beforeCursor.substring(start).lowercase()
        val builder = SuggestionsBuilder(beforeCursor, start)
        val (first, rest) = options.filter { it.lowercase().contains(typed) }.partition { it.lowercase().startsWith(typed) }
        for (option in first + rest) builder.suggest(option)
        return builder
    }
}
