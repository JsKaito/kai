package com.kai.ui

import com.google.common.collect.ArrayListMultimap
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.kai.Kai
import com.kai.config.ConfigManager
import com.kai.data.ItemPriceApi
import com.kai.utils.ApiUtils
import com.mojang.authlib.GameProfile
import com.mojang.authlib.properties.Property
import com.mojang.authlib.properties.PropertyMap
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.DyedItemColor
import net.minecraft.world.item.component.ResolvableProfile
import java.net.URI
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime

/**
 * Every icon the icon picker offers, by the id saved in the config:
 * - SkyBlock items ("ASPECT_OF_THE_END"), with their head skin or leather color, from the official Hypixel item list
 * - NPCs ("AGATHA_NPC") and mobs ("AATROX_MAYOR_MONSTER") with their skins, from the NEU repository. They are
 *   downloaded once and kept in config/kai/icon_heads.json (refreshed after a week)
 * - Minecraft items ("diamond_sword")
 * - Hypixel's menu and NPC icons ("MENU_ACCESSORY_BAG"), kept by hand in [MenuIcons]
 *
 * Performance: lists are built on the catalog's own threads (never Java's shared pool, which other mods and the
 * game wait on), and each item is built once and kept by id ([stackCache]), also when the item list refreshes.
 * The picker builds only a few new items per frame ([Entry.stackOrNull]), so opening or scrolling never freezes.
 */
object IconCatalog {
    enum class Category(val label: String) {
        MENU("Menus"),
        SKYBLOCK("SkyBlock"),
        HEADS("Heads"),
        NPCS("NPCs"),
        MOBS("Mobs"),
        MINECRAFT("Minecraft"),
    }

    /** One icon. Its item is built on the render thread the first time it is drawn. */
    class Entry(
        val id: String,
        val name: String,
        val category: Category,
        /** The model of Hypixel's resource pack ("hypixel_skyblock:item/..."), used once the pack is loaded. */
        private val itemModel: String? = null,
        private val build: () -> ItemStack,
    ) {
        val searchText: String = "${name.replace(colorCode, "")} $id".lowercase()
        private val cacheKey = "${category.name}:$id"

        /** The item, built now if needed; built again once Hypixel's resource pack brings its model. */
        val stack: ItemStack
            get() {
                val cached = stackCache[cacheKey]
                if (cached != null && (itemModel == null || cached.has(DataComponents.ITEM_MODEL) || !hasModel(itemModel))) return cached
                return create().also { stackCache[cacheKey] = it }
            }

        /** The item if it was built, or builds it while [budget] allows; null means "not this frame". */
        fun stackOrNull(budget: IntArray): ItemStack? {
            stackCache[cacheKey]?.let { return it }
            if (budget[0] <= 0) return null
            budget[0]--
            return stack
        }

        private fun create(): ItemStack = runCatching(build).getOrElse { ItemStack(Items.PAPER) }.also {
            it.set(DataComponents.CUSTOM_NAME, Component.literal(name))
            itemModel?.let { model -> applyModel(it, model) }
        }
    }

    private val colorCode = Regex("§.")
    private const val NEU_TREE_URL = "https://api.github.com/repos/NotEnoughUpdates/NotEnoughUpdates-REPO/git/trees/master?recursive=1"
    private const val NEU_RAW_URL = "https://raw.githubusercontent.com/NotEnoughUpdates/NotEnoughUpdates-REPO/master/"
    private val headsFile = ConfigManager.directory.resolve("icon_heads.json")
    private val gson = GsonBuilder().create()

    /** Built items by category and id; they survive list refreshes. Only touched on the render thread. */
    private val stackCache = HashMap<String, ItemStack>()

    /** The catalog's own threads: one builds lists, a few download heads. Daemons, so they never block closing. */
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "Kai-IconCatalog").apply { isDaemon = true } }
    private val downloaders = Executors.newFixedThreadPool(6) { Thread(it, "Kai-IconDownload").apply { isDaemon = true } }

    @Volatile private var skyblockEntries: List<Entry> = emptyList()
    @Volatile private var headEntries: List<Entry> = emptyList()
    @Volatile private var minecraftEntries: List<Entry> = emptyList()
    @Volatile private var byId: Map<String, Entry> = emptyMap()
    @Volatile private var minecraftById: Map<String, Entry> = emptyMap()

    /** Everything, in picker order; replaced as a whole when a part changes. */
    @Volatile private var all: List<Entry> = emptyList()

    /** Goes up every time [all] changes, so the picker filters again only then. */
    @Volatile var version = 0
        private set

    @Volatile var loadingHeads = false
        private set
    private val requestedHeads = AtomicBoolean(false)
    @Volatile private var retryHeadsAt = 0L
    private val buildingSkyBlock = AtomicBoolean(false)
    @Volatile private var builtFrom: JsonArray? = null
    private var minecraftRequested = false

    /** Every entry loaded so far. Cheap: the list is built in the background. */
    fun entries(): List<Entry> {
        refresh()
        return all
    }

    /** The icon saved under [id], if the catalog knows it. */
    fun get(id: String): Entry? {
        refresh()
        if (id.endsWith("_NPC") || id.endsWith("_MONSTER")) loadHeads()
        return byId[id] ?: if (id.any { it.isLowerCase() }) minecraftById[id.removePrefix("minecraft:")] else null
    }

    private val paper by lazy { ItemStack(Items.PAPER) }
    private val vanillaStacks = HashMap<String, ItemStack>()

    /** The item to draw for [id]: its catalog entry, a Minecraft item by id, or paper. */
    fun iconStack(id: String): ItemStack {
        if (id.isEmpty()) return paper
        get(id)?.let { return it.stack }
        // Items the official list does not have (minion fuels, pets, shards...): how the NEU repository draws them
        com.kai.data.CraftRecipes.icons[id]?.let { icon ->
            return vanillaStacks.getOrPut("neu:$id") {
                icon.texture?.let { headStack(it) } ?: ItemStack(LegacyItems.of(icon.material, icon.damage))
            }
        }
        return vanillaStacks.getOrPut(id.lowercase()) { minecraftItem(id.lowercase())?.let(::ItemStack) ?: paper }
    }

    /** Whether the catalog has an entry for [id] (false until the item list is loaded). */
    fun has(id: String): Boolean = get(id) != null

    /** Starts building what is missing, in the background. Never blocks the caller. */
    private fun refresh() {
        if (!minecraftRequested) {
            minecraftRequested = true
            worker.execute(::buildMinecraft)
        }
        val items = ItemPriceApi.skyblockItems ?: return
        if (items === builtFrom || !buildingSkyBlock.compareAndSet(false, true)) return
        worker.execute {
            try {
                buildSkyBlock(items)
            } finally {
                buildingSkyBlock.set(false)
            }
        }
    }

    private fun buildMinecraft() {
        minecraftEntries = BuiltInRegistries.ITEM.entrySet().mapNotNull { (key, item) ->
            if (item == Items.AIR) return@mapNotNull null
            val id = key.identifier().path
            Entry(id, "§f" + Component.translatable(item.descriptionId).string, Category.MINECRAFT) { ItemStack(item) }
        }.sortedBy { it.searchText }
        minecraftById = minecraftEntries.associateBy { it.id }
        publish()
    }

    private fun buildSkyBlock(items: JsonArray) {
        skyblockEntries = items.mapNotNull { element ->
            val item = element.asJsonObject
            val id = item.get("id")?.asString ?: return@mapNotNull null
            val name = rarityColor(item.get("tier")?.asString) + (item.get("name")?.asString ?: id)
            val skin = item.getAsJsonObject("skin")?.get("value")?.asString
            val category = if (skin != null) Category.HEADS else Category.SKYBLOCK
            val model = item.get("item_model")?.takeIf { it.isJsonPrimitive }?.asString
            Entry(id, name, category, model) { skyBlockStack(item, skin) }
        }.sortedBy { it.searchText }
        builtFrom = items
        publish()
    }

    @Synchronized
    private fun publish() {
        byId = (MenuIcons.entries + skyblockEntries + headEntries).associateBy { it.id }
        all = MenuIcons.entries + skyblockEntries + headEntries + minecraftEntries
        version++
    }

    /** Starts loading NPC and mob heads (from the saved file, or downloading them), once. */
    fun loadHeads() {
        if (System.currentTimeMillis() < retryHeadsAt || !requestedHeads.compareAndSet(false, true)) return
        loadingHeads = true
        // Its own thread: a slow download must not hold up the item lists of [worker]
        Thread({
            try {
                val fresh = headsFile.exists() &&
                    System.currentTimeMillis() - headsFile.getLastModifiedTime().toMillis() < 7L * 24 * 3600 * 1000
                val saved = if (headsFile.exists()) runCatching { JsonParser.parseString(Files.readString(headsFile)).asJsonArray }.getOrNull() else null
                val heads = if (fresh && saved != null) saved else downloadHeads() ?: saved
                if (heads != null) {
                    headEntries = heads.mapNotNull { element ->
                        val obj = element.asJsonObject
                        val id = obj.get("id")?.asString ?: return@mapNotNull null
                        val texture = obj.get("texture")?.asString ?: return@mapNotNull null
                        val category = if (id.endsWith("_NPC")) Category.NPCS else Category.MOBS
                        Entry(id, obj.get("name")?.asString ?: id, category) { headStack(texture) }
                    }.sortedBy { it.searchText }
                    publish()
                } else {
                    // Offline or GitHub's rate limit: try again in 5 minutes instead of never
                    retryHeadsAt = System.currentTimeMillis() + 5 * 60_000L
                    requestedHeads.set(false)
                }
            } catch (e: Exception) {
                Kai.logger.warn("Could not load the NPC and mob heads", e)
            } finally {
                loadingHeads = false
            }
        }, "Kai-IconHeads").apply { isDaemon = true }.start()
    }

    /** Downloads every NPC and mob of the NEU repository that is a head, on the download threads, and saves them. */
    private fun downloadHeads(): JsonArray? {
        val tree = ApiUtils.getJson(NEU_TREE_URL)?.asJsonObject?.getAsJsonArray("tree") ?: return null
        val paths = tree.mapNotNull { it.asJsonObject.get("path")?.asString }
            .filter { it.startsWith("items/") && (it.endsWith("_NPC.json") || it.endsWith("_MONSTER.json")) }
        val found = ConcurrentHashMap<String, JsonObject>()
        val tasks = paths.map { path ->
            java.util.concurrent.Callable {
                try {
                    val request = HttpRequest.newBuilder(URI.create(NEU_RAW_URL + path)).timeout(Duration.ofSeconds(20)).GET().build()
                    val body = ApiUtils.httpClient.send(request, HttpResponse.BodyHandlers.ofString()).body()
                    parseHead(JsonParser.parseString(body).asJsonObject)?.let { found[path] = it }
                } catch (_: Exception) {
                }
            }
        }
        downloaders.invokeAll(tasks)
        if (found.isEmpty()) return null
        val result = JsonArray()
        found.values.sortedBy { it.get("id").asString }.forEach(result::add)
        Files.createDirectories(headsFile.parent)
        Files.writeString(headsFile, gson.toJson(result))
        Kai.logger.info("Downloaded ${result.size()} NPC and mob heads")
        return result
    }

    private val texturePattern = Regex("Value:\\\\?\"([A-Za-z0-9+/=]+)\\\\?\"")

    private fun parseHead(item: JsonObject): JsonObject? {
        val nbt = item.get("nbttag")?.asString ?: return null
        val texture = texturePattern.find(nbt)?.groupValues?.get(1) ?: return null
        val id = item.get("internalname")?.asString ?: return null
        return JsonObject().apply {
            addProperty("id", id)
            addProperty("name", item.get("displayname")?.asString ?: id)
            addProperty("texture", texture)
        }
    }

    fun headStack(texture: String): ItemStack {
        val properties = ArrayListMultimap.create<String, Property>()
        properties.put("textures", Property("textures", texture))
        // A fixed id per texture, so the game caches each skin once
        val profile = GameProfile(UUID.nameUUIDFromBytes(texture.toByteArray()), "", PropertyMap(properties))
        return ItemStack(Items.PLAYER_HEAD).apply { set(DataComponents.PROFILE, ResolvableProfile.createResolved(profile)) }
    }

    private fun skyBlockStack(item: JsonObject, skin: String?): ItemStack {
        if (skin != null) return headStack(skin)
        val material = item.get("material")?.asString ?: "PAPER"
        val damage = item.get("durability")?.asInt ?: 0
        val stack = ItemStack(LegacyItems.of(material, damage))
        item.get("color")?.asString?.split(",")?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 3 }?.let { (r, g, b) ->
            stack.set(DataComponents.DYED_COLOR, DyedItemColor((r shl 16) or (g shl 8) or b))
        }
        if (item.get("glowing")?.asBoolean == true) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true)
        return stack
    }

    private fun rarityColor(tier: String?): String = when (tier) {
        "UNCOMMON" -> "§a"
        "RARE" -> "§9"
        "EPIC" -> "§5"
        "LEGENDARY" -> "§6"
        "MYTHIC" -> "§d"
        "DIVINE" -> "§b"
        "SPECIAL", "VERY_SPECIAL" -> "§c"
        "ULTIMATE", "ADMIN" -> "§4"
        else -> "§f"
    }

    /** Whether the loaded resource packs have the item model [model] (Hypixel's pack is only there on the server). */
    private val modelChecks = HashMap<String, Pair<Long, Boolean>>()

    fun hasModel(model: String): Boolean {
        val now = System.currentTimeMillis()
        modelChecks[model]?.let { (at, present) -> if (present || now - at < 5_000) return present }
        val id = Identifier.tryParse(model) ?: return false
        val definition = Identifier.tryBuild(id.namespace, "items/${id.path}.json") ?: return false
        val present = runCatching {
            net.minecraft.client.Minecraft.getInstance().resourceManager.getResource(definition).isPresent
        }.getOrDefault(false)
        modelChecks[model] = now to present
        return present
    }

    /** Draws [stack] with Hypixel's model [model] when its resource pack is loaded. */
    private fun applyModel(stack: ItemStack, model: String) {
        if (!hasModel(model)) return
        Identifier.tryParse(model)?.let { stack.set(DataComponents.ITEM_MODEL, it) }
    }

    /** A Minecraft item by its id ("diamond_sword"), or null. */
    fun minecraftItem(id: String): Item? {
        val identifier = Identifier.tryParse(if (':' in id) id else "minecraft:$id") ?: return null
        return BuiltInRegistries.ITEM.getOptional(identifier).orElse(null)?.takeIf { it != Items.AIR }
    }
}
