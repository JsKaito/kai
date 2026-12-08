package com.kai.features.qol

import com.google.gson.annotations.Expose

import com.kai.config.ConfigManager
import com.kai.data.CraftRecipes
import com.kai.data.ItemPriceApi
import com.kai.data.ProfileStorageData
import com.kai.features.qol.RawCraftCost.Mode
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import com.kai.utils.DelayedRun
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.compat.McCompat
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.RequiredArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.minecraft.client.Minecraft
import kotlin.math.ceil
import kotlin.math.max

/**
 * /crafthelper <item> [crafts]: a shopping list and checklist to craft an item, with crafting table and Forge recipes.
 *
 * By default only the recipe of the item is used (its ingredients are bought). With "Cheapest Way" the recipe tree goes
 * down like the Raw Craft Cost: each ingredient is bought or crafted, whichever is cheaper with the chosen prices (Buy
 * Order or Instabuy). Each choice can be changed by hand either way. Shared ingredients are added up and crafts are
 * rounded up to whole crafts. The list is saved ([Project]) so it can be opened again with /crafthelper, and the amount
 * still to buy of each item shows in the bazaar amount signs ([amountFor]).
 */
@KaiModule
object CraftHelper {
    /** A saved craft: the item, how many times it is crafted and the user's choices and ticks. */
    class Project {
        @Expose var item: String = ""

        @Expose var crafts: Int = 1

        @Expose var instabuy: Boolean = false

        /** Item id -> true to craft it, false to buy it, instead of the cheapest way. */
        @Expose var choices: MutableMap<String, Boolean> = mutableMapOf()

        /** Ticked rows: "buy:ID" and "craft:ID". */
        @Expose var done: MutableSet<String> = mutableSetOf()

        /** Item id -> which of its recipes is used, for items with more than one (the user has to pick). */
        @Expose var recipeChoice: MutableMap<String, Int> = mutableMapOf()

        val mode: Mode get() = if (instabuy) Mode.INSTABUY else Mode.BUY_ORDER
    }

    /** An item to buy: [need] in total, [unit] the price of one (null when unknown). */
    class Purchase(val id: String, val need: Long, val unit: Double?, val craftable: Boolean) {
        val cost: Double? get() = unit?.times(need)
    }

    /**
     * A craft to do: [crafts] times, making [made] items; Forge ones take [seconds] each. [need] is how many the next
     * crafts use and [have] how many are in the inventory: only the rest is crafted ([crafts] is 0 when [have] covers it).
     */
    class Step(
        val id: String, val crafts: Long, val made: Long, val forge: Boolean, val seconds: Int, val root: Boolean,
        val need: Long = 0, val have: Long = 0,
    )

    class Plan(val purchases: List<Purchase>, val steps: List<Step>) {
        val total: Double get() = purchases.sumOf { it.cost ?: 0.0 }
        val complete: Boolean get() = purchases.all { it.unit != null }
    }

    private class Node(val id: String, val recipe: CraftRecipes.Recipe?, val craft: Boolean) {
        val inputs = mutableListOf<Pair<String, Double>>()
        /** Ingredients that are also above this item in the tree (recipes in circles): always bought. */
        val bought = mutableListOf<Pair<String, Double>>()
    }

    private const val COMMAND = "crafthelper"

    val projects: MutableList<Project>?
        get() = ProfileStorageData.playerSpecific?.craftProjects

    /** The project shown last; /crafthelper alone opens it again. */
    var current: Project? = null
        get() = field?.takeIf { projects?.contains(it) == true } ?: projects?.lastOrNull()

    init {
        CraftRecipes.load()
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(
                LiteralArgumentBuilder.literal<FabricClientCommandSource>(COMMAND)
                    .executes {
                        open(null)
                        1
                    }
                    .then(
                        RequiredArgumentBuilder.argument<FabricClientCommandSource, String>("item", StringArgumentType.greedyString())
                            .suggests { _, builder ->
                                val typed = builder.remaining.trim()
                                for (name in craftableNames()) {
                                    if (name.contains(typed, ignoreCase = true)) builder.suggest(name)
                                }
                                builder.buildFuture()
                            }
                            .executes { context ->
                                open(StringArgumentType.getString(context, "item"))
                                1
                            },
                    ),
            )
        }
    }

    /** Every item that has a recipe (id, name), sorted by name; for tab completion and the search of the window. */
    private fun craftables(): List<Pair<String, String>> {
        val names = ItemPriceApi.itemNames()
        if (cachedVersion == CraftRecipes.version && cachedNamesSource === names && cachedCraftables.isNotEmpty()) return cachedCraftables
        cachedVersion = CraftRecipes.version
        cachedNamesSource = names
        cachedCraftables = CraftRecipes.recipes.keys.map { it to nameOf(it) }.sortedBy { it.second.lowercase() }
        return cachedCraftables
    }
    private var cachedCraftables: List<Pair<String, String>> = emptyList()
    private var cachedNamesSource: Any? = null
    private var cachedVersion = -1

    private fun craftableNames(): List<String> = craftables().map { it.second }.distinct()
    /**
     * Items that share their name (the Inferno Minion Fuels of each specialty): picked by name first, then the variant.
     * Every id of the family of [id], itself alone when it has none.
     */
    fun variantsOf(id: String): List<String> {
        val list = craftables()
        if (familiesSource !== list) {
            families = list.groupBy({ familyName(it.first) }, { it.first })
                .mapValues { (_, ids) -> ids.sortedBy { minionTier(it) ?: 0 } }
            familiesSource = list
        }
        return families[familyName(id)]?.takeIf { id in it } ?: listOf(id)
    }

    /** What tells a variant from the others of its name: "Crude Gabagool" for INFERNO_FUEL_CRUDE_GABAGOOL, else null. */
    fun variantLabel(id: String): String? {
        val family = variantsOf(id)
        if (family.size <= 1) return null
        // Minions: "Tier V"
        minionTier(id)?.let { return "Tier " + nameOf(id).substringAfterLast(' ') }
        val pet = id.substringAfterLast(';', "")
        // Pets: "BEE;4" is the Legendary one
        if (pet.isNotEmpty() && family.all { it.substringBefore(';') == id.substringBefore(';') }) {
            pet.toIntOrNull()?.let { PET_TIERS.getOrNull(it) }?.let { return it }
        }
        return variantItem(id)?.let(::nameOf) ?: id
    }

    /**
     * The item that tells a variant apart: CRUDE_GABAGOOL for INFERNO_FUEL_CRUDE_GABAGOOL. The words of the shared name
     * ("Inferno Minion Fuel") are taken off the front of the id; null when nothing is left.
     */
    fun variantItem(id: String): String? {
        if (variantsOf(id).size <= 1) return null
        if (minionTier(id) != null) return null
        val nameWords = nameOf(id).uppercase().split(' ').toSet()
        val words = id.substringBefore(';').split('_')
        return words.dropWhile { it in nameWords }.joinToString("_").ifEmpty { null }
    }


    private val PET_TIERS = listOf("Common", "Uncommon", "Rare", "Epic", "Legendary", "Mythic")

    /** The name with its variant: "Inferno Minion Fuel §7[Crude Gabagool]". */
    fun fullName(id: String): String = nameOf(id) + variantSuffix(id)

    /** " §7[Crude Gabagool]" after the name of a variant; minions already have their tier in the name. */
    fun variantSuffix(id: String): String =
        if (minionTier(id) != null) "" else variantLabel(id)?.let { " §7[$it]" } ?: ""

    private val minionPattern = Regex("_GENERATOR_(\\d+)$")

    /** The tier of a minion (INFERNO_GENERATOR_5 is 5), else null. */
    fun minionTier(id: String): Int? = minionPattern.find(id)?.groupValues?.get(1)?.toIntOrNull()

    /** The name shared by the variants of [id]: "Inferno Minion" for every tier of the Inferno Minion. */
    fun familyName(id: String): String {
        val name = nameOf(id)
        return if (minionTier(id) != null) name.replace(Regex(" [IVXLC]+$"), "") else name
    }

    private var families: Map<String, List<String>> = emptyMap()
    private var familiesSource: Any? = null

    /** Set by "/crafthelper <name>" when the name has variants: the window opens picking one of them. */
    var pendingVariants: String? = null


    /** Whether the recipes are loaded yet. */
    val recipesLoaded: Boolean get() = CraftRecipes.recipes.isNotEmpty()

    /**
     * Craftable items for the search of the window: every word typed must be in the name (or the id). Names that start
     * with the search come first, then the shorter ones.
     */
    fun search(query: String, limit: Int): List<Pair<String, String>> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val start = query.trim().lowercase()
        return craftables().asSequence()
            .filter { (id, name) -> val text = "${name.lowercase()} ${id.lowercase()}"; words.all { it in text } }
            // One result per name: its variants are picked after
            .map { (id, _) -> id to familyName(id) }
            .distinctBy { it.second }
            .sortedWith(compareBy({ !it.second.lowercase().startsWith(start) }, { it.second.length }))
            .take(limit)
            .toList()
    }

    /** Adds [id] to the saved crafts (or finds it) and shows it. */
    fun add(id: String): Project? {
        val list = projects ?: return null
        val project = list.firstOrNull { it.item == id } ?: Project().also {
            it.item = id
            list += it
        }
        current = project
        ConfigManager.saveStorage()
        return project
    }

    /** Opens the window over the current screen (the config), which it goes back to when closed. */
    fun openFromConfig() {
        val parent = McCompat.currentScreen()
        DelayedRun.runNextTick { McCompat.setScreen(CraftHelperScreen(parent)) }
    }

    /** "/crafthelper Gemstone Mixture 64": the last word is the number of crafts when it is a number. */
    private fun open(input: String?) {
        // Alone it opens the window, where items are searched and added
        if (input.isNullOrBlank()) return show(current)
        if (projects == null) return ChatUtils.error("Join SkyBlock first, the Craft Helper is saved per account.")
        val words = input.trim().split(Regex("\\s+"))
        val crafts = words.last().replace(",", "").toIntOrNull()?.takeIf { words.size > 1 }
        val name = (if (crafts != null) words.dropLast(1) else words).joinToString(" ")
        if (CraftRecipes.recipes.isEmpty()) return ChatUtils.error("The recipes are still loading, try again in a moment.")
        val id = idOf(name) ?: return ChatUtils.error("No item called \"$name\".")
        if (CraftRecipes.recipes[id] == null) return ChatUtils.error("${nameOf(id)} has no crafting table or Forge recipe.")
        // A name with variants: the window opens to pick one
        if (variantsOf(id).size > 1) {
            pendingVariants = id
            return show(current)
        }

        val project = add(id) ?: return
        if (crafts != null) project.crafts = crafts.coerceIn(1, MAX_CRAFTS)
        ConfigManager.saveStorage()
        show(project)
    }

    private fun show(project: Project?) {
        current = project
        DelayedRun.runNextTick { McCompat.setScreen(CraftHelperScreen()) }
    }

    private fun idOf(name: String): String? {
        ItemPriceApi.idOfName(name)?.let { return it }
        val asId = name.trim().uppercase().replace(' ', '_')
        if (CraftRecipes.recipes.containsKey(asId)) return asId
        // A name not typed in full: the best match of the search, when it has a recipe
        return search(name, 1).firstOrNull()?.first
    }

    fun nameOf(id: String): String = ItemPriceApi.nameOfId(id) ?: CraftRecipes.icons[id]?.name
        ?: id.lowercase().split('_').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }

    fun delete(project: Project) {
        projects?.remove(project)
        if (current === project) current = null
        ConfigManager.saveStorage()
    }

    fun save() = ConfigManager.saveStorage()

    /**
     * What to buy and craft for [project]. An item is crafted when the user chose so, or when crafting it is cheaper;
     * the item of the project is always crafted.
     */
    /** Every recipe of [id] (empty without one). */
    fun recipesOf(id: String): List<CraftRecipes.Recipe> = CraftRecipes.all[id].orEmpty()

    /** Whether [id] has more than one recipe and none was picked yet: it cannot be crafted until one is. */
    fun needsChoice(project: Project, id: String): Boolean {
        val list = recipesOf(id)
        return list.size > 1 && project.recipeChoice[id]?.let { it in list.indices } != true
    }

    /** The recipe [project] uses for [id]: its only one, or the one picked. Null when there is none or none was picked. */
    fun recipeFor(project: Project, id: String): CraftRecipes.Recipe? {
        val list = recipesOf(id)
        if (list.size <= 1) return list.firstOrNull()
        return project.recipeChoice[id]?.let { list.getOrNull(it) }
    }

    fun plan(project: Project): Plan? {
        val root = project.item
        if (recipeFor(project, root) == null) return null
        val mode = project.mode
        // Off: only the recipe of the item itself, unless the user chose to craft an ingredient
        val cheapest = com.kai.Kai.config.inventory.itemPrices.craftHelperCheapest
        val nodes = HashMap<String, Node>()
        val order = mutableListOf<String>()
        val above = LinkedHashSet<String>()

        fun visit(id: String) {
            if (id in nodes) return
            val recipe = recipeFor(project, id)
            val craft = id == root || (recipe != null && (project.choices[id] ?: (cheapest && RawCraftCost.cheaperToCraft(id, mode, above))))
            val node = Node(id, recipe, craft)
            nodes[id] = node
            if (craft && recipe != null) {
                above += id
                for ((input, count) in recipe.inputs) {
                    if (input in above) node.bought += input to count else {
                        visit(input)
                        node.inputs += input to count
                    }
                }
                above -= id
            }
            order += id
        }
        visit(root)

        // From the item down: every craft is done after all the crafts that need it are counted
        val needs = HashMap<String, Double>()
        val buy = LinkedHashMap<String, Double>()
        val steps = mutableListOf<Step>()
        for (id in order.asReversed()) {
            val node = nodes.getValue(id)
            val recipe = node.recipe
            if (!node.craft || recipe == null) {
                needs[id]?.let { buy.merge(id, it, Double::plus) }
                continue
            }
            // What is already in the inventory is not crafted again (nor are its ingredients needed). A craft the inventory
            // covers stays listed (0 crafts), so the item does not just disappear
            val need = if (id == root) 0L else ceil((needs[id] ?: 0.0) - 1e-9).toLong()
            if (id != root && need <= 0) continue
            val have = if (id == root) 0L else inInventory(id)
            val crafts = if (id == root) project.crafts.toDouble()
            else ceil(max(0L, need - have).toDouble() / recipe.output - 1e-9)
            steps += Step(id, crafts.toLong(), (crafts * recipe.output).toLong(), recipe.forge, recipe.seconds, id == root, need, have)
            for ((input, count) in node.inputs) needs.merge(input, count * crafts, Double::plus)
            for ((input, count) in node.bought) buy.merge(input, count * crafts, Double::plus)
        }
        val purchases = buy.map { (id, amount) ->
            Purchase(id, ceil(amount - 1e-9).toLong(), RawCraftCost.market(id, mode), CraftRecipes.recipes[id] != null)
        }.filter { it.need > 0 }.sortedByDescending { it.cost ?: 0.0 }
        // The first craft to do on top, the item itself last
        return Plan(purchases, steps.asReversed())
    }

    /** How many of [id] are in the inventory. */
    fun inInventory(id: String): Long {
        val inventory = Minecraft.getInstance().player?.inventory ?: return 0
        var count = 0L
        for (slot in 0 until inventory.containerSize) {
            val stack = inventory.getItem(slot)
            if (!stack.isEmpty && stack.getInternalName() == id) count += stack.count
        }
        return count
    }

    /** How many still have to be bought: what is needed minus what is in the inventory. */
    fun toBuy(purchase: Purchase): Long = max(0, purchase.need - inInventory(purchase.id))

    /**
     * The amount of the bazaar product [productId] the current project still needs, for the bazaar amount signs.
     * Null when it needs none or the row is ticked.
     */
    fun amountFor(productId: String?): Long? {
        if (productId == null) return null
        val project = current ?: return null
        val purchase = plan(project)?.purchases?.firstOrNull { ItemPriceApi.bazaarId(it.id) == productId } ?: return null
        if ("buy:${purchase.id}" in project.done) return null
        return toBuy(purchase).takeIf { it > 0 }
    }

    /** Opens the bazaar (or the auction house) on [id] and copies [amount], so the amount sign offers it. */
    fun openMarket(id: String, amount: Long) {
        val name = nameOf(id)
        if (amount > 0) Minecraft.getInstance().keyboardHandler.clipboard = amount.toString()
        McCompat.setScreen(null)
        val command = if (ItemPriceApi.bazaarId(id) != null) "/bz $name" else "/ahs $name"
        ChatUtils.sendMessageToServer(command)
    }

    const val MAX_CRAFTS = 100_000
}
