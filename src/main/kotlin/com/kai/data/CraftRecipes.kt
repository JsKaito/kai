package com.kai.data

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.kai.Kai
import com.kai.config.ConfigManager
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime

/**
 * The crafting table and Forge recipes of SkyBlock items, from the NEU item repository (the "recipe" of each item, and
 * the "crafting" and "forge" ones of its "recipes"). Every different recipe of an item is kept, in [all]; [recipes] has
 * the first one (crafting table before Forge). The repository is big, so only the recipes are kept, in
 * config/kai/craft_recipes.json, with the NEU commit they come from. Every few hours the latest commit of the repository
 * is checked, and the recipes are downloaded again when NEU has changed, so new items get their recipes on their own.
 *
 * Two more sources fill what NEU lacks:
 * - recipes read from Hypixel's own recipe menus (/viewrecipe), with all their pages, saved in
 *   config/kai/learned_recipes.json;
 * - rarities made from the same recipe with a better ingredient (the Epic and Legendary Inferno Minion Fuels, made with
 *   Heavy or Hypergolic Gabagool instead of Fuel Gabagool), with the rarity as their [Recipe.label].
 */
object CraftRecipes {
    /** [output] items made from [inputs] (item id to amount); [forge] ones take [seconds] in the Forge. */
    class Recipe(
        val output: Int,
        val inputs: Map<String, Double>,
        val forge: Boolean = false,
        val seconds: Int = 0,
        /** The rarity it makes, for items whose rarity depends on the recipe; null for the rest. */
        val label: String? = null,
    ) {
        fun sameAs(other: Recipe) = output == other.output && forge == other.forge && inputs == other.inputs
    }

    /**
     * Ingredients that make a better rarity of the same item: [base] (giving [baseLabel]) swapped for each of [better], for
     * outputs starting with the prefix.
     */
    private class Upgrade(val prefix: String, val base: String, val baseLabel: String, val better: List<Pair<String, String>>)

    private val upgrades = listOf(
        Upgrade(
            "INFERNO_FUEL_", "FUEL_GABAGOOL", "Rare",
            listOf("HEAVY_GABAGOOL" to "Epic", "HYPERGOLIC_GABAGOOL" to "Legendary"),
        ),
    )

    /**
     * How an item looks, from the NEU repository, for the items of recipes the official item list does not have
     * (minion fuels, pets, attribute shards...): an old Minecraft [material] and [damage], or a head [texture].
     */
    class Icon(val material: String, val damage: Int, val texture: String?, val name: String? = null)

    /** [sha] is the NEU repository commit the data comes from; null for files saved before it was kept. */
    private class Data(val recipes: Map<String, List<Recipe>>, val icons: Map<String, Icon>, val sha: String? = null)

    /**
     * The format of the saved file; an older one is downloaded again (version 2 added the Forge recipes, version 3
     * every recipe of an item, version 4 the names of the items).
     */
    private const val FORMAT = 4

    private const val ZIP_URL = "https://codeload.github.com/NotEnoughUpdates/NotEnoughUpdates-REPO/zip/refs/heads/master"
    private const val SHA_URL = "https://api.github.com/repos/NotEnoughUpdates/NotEnoughUpdates-REPO/commits/master"

    /** How often NEU is checked for changes. */
    private const val CHECK_MILLIS = 3L * 60 * 60 * 1000

    /** Without the latest commit (GitHub down or rate limited), a saved file older than this is downloaded again. */
    private const val MAX_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000
    private val SLOTS = listOf("A1", "A2", "A3", "B1", "B2", "B3", "C1", "C2", "C3")

    private val file = ConfigManager.directory.resolve("craft_recipes.json")
    private val learnedFile = ConfigManager.directory.resolve("learned_recipes.json")

    /** NEU's recipes as loaded, and the ones read in game; [all] is both, with the rarities added. */
    @Volatile private var base: Map<String, List<Recipe>> = emptyMap()
    private val learned = java.util.concurrent.ConcurrentHashMap<String, MutableList<Recipe>>()
    private val started = AtomicBoolean(false)

    @Volatile var recipes: Map<String, Recipe> = emptyMap()
        private set

    /** Every recipe of each item, the one in [recipes] first. */
    @Volatile var all: Map<String, List<Recipe>> = emptyMap()
        private set

    /** How the items of the recipes look (see [Icon]). */
    @Volatile var icons: Map<String, Icon> = emptyMap()
        private set

    /** Goes up every time [recipes] changes. */
    @Volatile var version = 0
        private set

    fun recipe(id: String): Recipe? {
        load()
        return recipes[id]
    }

    /** Starts loading the recipes (from the saved file, or downloading them), once. */
    fun load() {
        if (!started.compareAndSet(false, true)) return
        Thread({
            try {
                loadLearned()
                val saved = if (file.exists()) runCatching { parse(JsonParser.parseString(Files.readString(file)).asJsonObject) }.getOrNull() else null
                if (saved != null) set(saved)
                var current = saved
                while (true) {
                    try {
                        current = refresh(current) ?: current
                    } catch (e: Exception) {
                        Kai.logger.warn("Could not update the craft recipes", e)
                    }
                    Thread.sleep(CHECK_MILLIS)
                }
            } catch (e: Exception) {
                Kai.logger.warn("Could not load the craft recipes", e)
            }
        }, "Kai-CraftRecipes").apply { isDaemon = true }.start()
    }

    /** Downloads the recipes again when NEU has a newer commit than [current]; the new data, or null when nothing changed. */
    private fun refresh(current: Data?): Data? {
        val latest = latestSha()
        val stale = when {
            current == null -> true
            latest != null -> latest != current.sha
            else -> System.currentTimeMillis() - file.getLastModifiedTime().toMillis() > MAX_AGE_MILLIS
        }
        if (!stale) return null
        val data = download(latest) ?: return null
        set(data)
        if (current != null) Kai.logger.info("Updated the craft recipes to NEU commit ${latest ?: "?"}")
        return data
    }

    /** The latest commit of the NEU repository, or null when GitHub does not answer. */
    private fun latestSha(): String? = runCatching {
        val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build()
        val request = HttpRequest.newBuilder(URI.create(SHA_URL)).timeout(Duration.ofSeconds(30))
            .header("Accept", "application/vnd.github.sha").header("User-Agent", "Kai").GET().build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        response.body().trim().takeIf { response.statusCode() == 200 && it.matches(Regex("[0-9a-f]{40}")) }
    }.getOrNull()

    private fun set(data: Data) {
        base = data.recipes
        icons = data.icons
        rebuild()
    }

    @Synchronized
    private fun rebuild() {
        val merged = LinkedHashMap<String, MutableList<Recipe>>()
        base.forEach { (id, list) -> merged[id] = list.toMutableList() }
        learned.forEach { (id, list) -> list.forEach { add(merged, id, it) } }
        for ((id, list) in merged) {
            val upgrade = upgrades.firstOrNull { id.startsWith(it.prefix) } ?: continue
            val extra = mutableListOf<Recipe>()
            for (index in list.indices) {
                val recipe = list[index]
                val amount = recipe.inputs[upgrade.base] ?: continue
                list[index] = Recipe(recipe.output, recipe.inputs, recipe.forge, recipe.seconds, upgrade.baseLabel)
                for ((better, label) in upgrade.better) {
                    val inputs = recipe.inputs - upgrade.base + (better to amount)
                    extra += Recipe(recipe.output, inputs, recipe.forge, recipe.seconds, label)
                }
            }
            extra.forEach { candidate -> if (list.none { it.sameAs(candidate) }) list += candidate }
        }
        all = merged
        recipes = merged.mapValues { it.value.first() }
        version++
    }

    /**
     * A recipe read from Hypixel's recipe menu: kept (and saved) when it is new, so items with recipes NEU does not
     * have can still be picked from.
     */
    fun learn(id: String, recipe: Recipe) {
        if (all[id]?.any { it.sameAs(recipe) } == true) return
        val list = learned.getOrPut(id) { java.util.Collections.synchronizedList(mutableListOf()) }
        if (list.any { it.sameAs(recipe) }) return
        list += recipe
        rebuild()
        saveLearned()
    }

    private fun saveLearned() {
        val json = JsonObject()
        for ((id, list) in learned) {
            json.add(id, com.google.gson.JsonArray().also { array -> list.forEach { array.add(toJson(it)) } })
        }
        runCatching {
            Files.createDirectories(learnedFile.parent)
            Files.writeString(learnedFile, GsonBuilder().create().toJson(json))
        }.onFailure { Kai.logger.warn("Could not save the learned recipes", it) }
    }

    private fun loadLearned() {
        if (!learnedFile.exists()) return
        val json = runCatching { JsonParser.parseString(Files.readString(learnedFile)).asJsonObject }.getOrNull() ?: return
        for ((id, value) in json.entrySet()) {
            val array = value as? com.google.gson.JsonArray ?: continue
            learned[id] = java.util.Collections.synchronizedList(array.mapNotNull { fromJson(it as? JsonObject) }.toMutableList())
        }
    }

    private fun toJson(recipe: Recipe) = JsonObject().apply {
        addProperty("o", recipe.output)
        if (recipe.forge) {
            addProperty("f", true)
            addProperty("d", recipe.seconds)
        }
        add("i", JsonObject().also { inputs -> recipe.inputs.forEach { (k, v) -> inputs.addProperty(k, v) } })
    }

    private fun fromJson(recipe: JsonObject?): Recipe? {
        recipe ?: return null
        val inputs = (recipe.get("i") as? JsonObject)?.entrySet()?.associate { it.key to it.value.asDouble } ?: return null
        return Recipe(recipe.get("o")?.asInt ?: 1, inputs, recipe.get("f")?.asBoolean == true, recipe.get("d")?.asInt ?: 0)
    }

    /** Adds [recipe] to the recipes of [id], unless it already has the same one. */
    private fun add(into: MutableMap<String, MutableList<Recipe>>, id: String, recipe: Recipe) {
        val list = into.getOrPut(id) { mutableListOf() }
        if (list.none { it.sameAs(recipe) }) list += recipe
    }

    private fun download(sha: String?): Data? {
        val client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(15)).build()
        val request = HttpRequest.newBuilder(URI.create(ZIP_URL)).timeout(Duration.ofMinutes(3)).GET().build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
        if (response.statusCode() != 200) {
            response.body().close()
            Kai.logger.warn("Could not download the NEU repository for craft recipes: HTTP ${response.statusCode()}")
            return null
        }
        val result = mutableMapOf<String, MutableList<Recipe>>()
        val looks = mutableMapOf<String, Icon>()
        ZipInputStream(response.body()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (entry.isDirectory || !name.contains("/items/") || !name.endsWith(".json")) continue
                val item = runCatching { JsonParser.parseString(String(zip.readAllBytes(), Charsets.UTF_8)).asJsonObject }.getOrNull() ?: continue
                readItem(item, result)
                readIcon(item, looks)
            }
        }
        if (result.isEmpty()) return null
        // Only the items of some recipe
        val used = HashSet<String>()
        for ((id, list) in result) {
            used += id
            list.forEach { used += it.inputs.keys }
        }
        val data = Data(result, looks.filterKeys { it in used }, sha)
        save(data)
        return data
    }

    private val texturePattern = Regex("Value:\"([A-Za-z0-9+/=]+)\"")

    private fun readIcon(item: JsonObject, into: MutableMap<String, Icon>) {
        val id = item.get("internalname")?.asString ?: return
        val material = item.get("itemid")?.asString?.substringAfter(':')?.uppercase() ?: return
        val damage = item.get("damage")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
        val texture = item.get("nbttag")?.takeIf { it.isJsonPrimitive }?.asString?.let { texturePattern.find(it)?.groupValues?.get(1) }
        val name = item.get("displayname")?.takeIf { it.isJsonPrimitive }?.asString?.replace(Regex("§."), "")?.trim()?.takeIf { it.isNotEmpty() }
        into[id] = Icon(material, damage, texture, name)
    }

    private fun readItem(item: JsonObject, into: MutableMap<String, MutableList<Recipe>>) {
        val id = item.get("internalname")?.asString ?: return
        (item.get("recipe") as? JsonObject)?.let { grid -> readGrid(grid)?.let { add(into, id, it) } }
        item.getAsJsonArray("recipes")?.forEach { element ->
            val grid = element as? JsonObject ?: return@forEach
            if (grid.get("type")?.asString != "crafting") return@forEach
            val output = grid.get("overrideOutputId")?.asString ?: id
            readGrid(grid)?.let { add(into, output, it) }
        }
        item.getAsJsonArray("recipes")?.forEach { element ->
            val forge = element as? JsonObject ?: return@forEach
            if (forge.get("type")?.asString != "forge") return@forEach
            val output = forge.get("overrideOutputId")?.asString ?: id
            readForge(forge)?.let { add(into, output, it) }
        }
    }

    /** A Forge recipe: "inputs" of "ID:amount", the "count" made and its "duration" in seconds. */
    private fun readForge(forge: JsonObject): Recipe? {
        val inputs = mutableMapOf<String, Double>()
        forge.getAsJsonArray("inputs")?.forEach { element ->
            val text = element.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
            val colon = text.lastIndexOf(':')
            val ingredient = if (colon > 0) text.substring(0, colon) else text
            val amount = if (colon > 0) text.substring(colon + 1).toDoubleOrNull() ?: 1.0 else 1.0
            if (ingredient.isNotEmpty() && amount > 0) inputs[ingredient] = (inputs[ingredient] ?: 0.0) + amount
        }
        if (inputs.isEmpty()) return null
        val output = forge.get("count")?.takeIf { it.isJsonPrimitive }?.asDouble?.toInt()?.coerceAtLeast(1) ?: 1
        val seconds = forge.get("duration")?.takeIf { it.isJsonPrimitive }?.asDouble?.toInt() ?: 0
        return Recipe(output, inputs, forge = true, seconds = seconds)
    }

    /** A 3x3 grid of "ID:amount" (or "") with an optional "count" of items made. */
    private fun readGrid(grid: JsonObject): Recipe? {
        val inputs = mutableMapOf<String, Double>()
        for (slot in SLOTS) {
            val text = grid.get(slot)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
            if (text.isEmpty()) continue
            val colon = text.lastIndexOf(':')
            val ingredient = if (colon > 0) text.substring(0, colon) else text
            val amount = if (colon > 0) text.substring(colon + 1).toDoubleOrNull() ?: 1.0 else 1.0
            if (ingredient.isEmpty() || amount <= 0) continue
            inputs[ingredient] = (inputs[ingredient] ?: 0.0) + amount
        }
        if (inputs.isEmpty()) return null
        val output = grid.get("count")?.takeIf { it.isJsonPrimitive }?.asString?.toDoubleOrNull()?.toInt()?.coerceAtLeast(1) ?: 1
        return Recipe(output, inputs)
    }

    private fun save(data: Data) {
        val json = JsonObject()
        json.addProperty("_format", FORMAT)
        data.sha?.let { json.addProperty("_sha", it) }
        json.add("_icons", JsonObject().also { all ->
            for ((id, icon) in data.icons) {
                all.add(id, JsonObject().apply {
                    addProperty("m", icon.material)
                    if (icon.damage != 0) addProperty("d", icon.damage)
                    icon.texture?.let { addProperty("t", it) }
                    icon.name?.let { addProperty("n", it) }
                })
            }
        })
        for ((id, list) in data.recipes) {
            json.add(id, com.google.gson.JsonArray().also { array ->
                for (recipe in list) {
                    array.add(JsonObject().apply {
                        addProperty("o", recipe.output)
                        if (recipe.forge) {
                            addProperty("f", true)
                            addProperty("d", recipe.seconds)
                        }
                        add("i", JsonObject().also { inputs -> recipe.inputs.forEach { (k, v) -> inputs.addProperty(k, v) } })
                    })
                }
            })
        }
        runCatching {
            Files.createDirectories(file.parent)
            Files.writeString(file, GsonBuilder().create().toJson(json))
        }.onFailure { Kai.logger.warn("Could not save the craft recipes", it) }
    }

    private fun parse(json: JsonObject): Data? {
        if (json.get("_format")?.asInt != FORMAT) return null
        val looks = (json.get("_icons") as? JsonObject)?.entrySet()?.mapNotNull { (id, value) ->
            val icon = value as? JsonObject ?: return@mapNotNull null
            id to Icon(icon.get("m")?.asString ?: return@mapNotNull null, icon.get("d")?.asInt ?: 0, icon.get("t")?.asString, icon.get("n")?.asString)
        }?.toMap().orEmpty()
        val result = mutableMapOf<String, List<Recipe>>()
        for ((id, value) in json.entrySet()) {
            val array = value as? com.google.gson.JsonArray ?: continue
            val list = array.mapNotNull { element ->
                val recipe = element as? JsonObject ?: return@mapNotNull null
                val inputs = (recipe.get("i") as? JsonObject)?.entrySet()?.associate { it.key to it.value.asDouble } ?: return@mapNotNull null
                Recipe(recipe.get("o")?.asInt ?: 1, inputs, recipe.get("f")?.asBoolean == true, recipe.get("d")?.asInt ?: 0)
            }
            if (list.isNotEmpty()) result[id] = list
        }
        return result.takeIf { it.isNotEmpty() }?.let { Data(it, looks, json.get("_sha")?.asString) }
    }
}
