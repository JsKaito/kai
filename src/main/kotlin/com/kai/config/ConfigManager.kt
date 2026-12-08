package com.kai.config

import com.kai.utils.compat.McCompat
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.annotations.Expose
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import com.kai.Kai
import com.kai.config.core.NotInPresets
import com.kai.config.gui.ConfigScreen
import com.kai.config.storage.Storage
import com.kai.test.command.ErrorManager
import com.kai.utils.DelayedRun
import io.github.notenoughupdates.moulconfig.gui.GuiContext
import io.github.notenoughupdates.moulconfig.gui.GuiElementComponent
import io.github.notenoughupdates.moulconfig.gui.MoulConfigEditor
import io.github.notenoughupdates.moulconfig.platform.MoulConfigScreenComponent
import io.github.notenoughupdates.moulconfig.processor.BuiltinMoulConfigGuis
import io.github.notenoughupdates.moulconfig.processor.ConfigProcessorDriver
import io.github.notenoughupdates.moulconfig.processor.MoulConfigProcessor
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.network.chat.Component
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.exists

/**
 * Loads and saves the two JSON files of the mod, like SkyHanni:
 * - config.json: the settings shown in the config GUI ([KaiConfig])
 * - storage.json: data collected while playing, per player and per profile ([Storage])
 *
 * Only fields annotated with @Expose are saved.
 */
object ConfigManager {
    val directory: Path = FabricLoader.getInstance().configDir.resolve(Kai.MOD_ID)
    private val configFile: Path = directory.resolve("config.json")
    private val storageFile: Path = directory.resolve("storage.json")

    val gson: Gson = GsonBuilder()
        .setPrettyPrinting()
        .excludeFieldsWithoutExposeAnnotation()
        .serializeSpecialFloatingPointValues()
        .create()

    lateinit var config: KaiConfig
        private set

    lateinit var storage: Storage
        private set

    private var editor: MoulConfigEditor<KaiConfig>? = null

    fun load() {
        config = readConfig()
        storage = read(storageFile, Storage::class.java) ?: Storage()
        editor = null
        migrate()
        saveConfig()
        saveStorage()
    }

    /** Brings settings saved by older versions up to date. */
    private fun migrate() {
        config.presets.custom.forEach { preset -> preset.data?.let(::cleanPreset) }
        config.slayer.profitTracker.fixStats()
        config.experiments.profitTracker.fixStats()
        config.general.fixPriceSource()
        config.gui.theme.fixTextShadow()
        config.rngAnimations.animations.vanguardCorpse.fixSpeed()
    }

    /** Settings that moved to another category: old path in the JSON, new path. */
    private val MOVED_PATHS = listOf(
        "mining.mineshaftPity" to "mining.mineshaft.pity",
        "qol.hidePotionEffects" to "qol.visual.hidePotionEffects",
        "qol.fullbright" to "qol.visual.fullbright",
        "qol.hideHyperionExplosions" to "qol.visual.hideHyperionExplosions",
        "mining.actualPowder" to "mining.misc.actualPowder",
        "mining.forgeNotification" to "mining.misc.forgeNotification",
        "mining.hotf" to "foraging.hotf",
        "qol.itemProtection" to "inventory.itemProtection",
        "qol.slotLocking" to "inventory.slotLocking",
        "qol.itemRarityBackground" to "inventory.itemRarityBackground",
        "qol.equippedPet" to "inventory.equippedPet",
        "qol.chestValue" to "inventory.chestValue",
        "qol.shortcuts" to "commands.shortcuts",
        "qol.chatReplies" to "commands.chatReplies",
        "qol.partyInviteSound" to "party.inviteSound",
        "qol.magicFind.rngMeterFractions" to "rngAnimations.rngMeterWarning.rngMeterFractions",
        "general.rareDrops" to "rngAnimations.animations.rareDrops",
        "commands.shortcuts.buttonSize" to "inventory.inventoryButtons.buttonSize",
        "commands.shortcuts.buttons" to "inventory.inventoryButtons.buttons",
        "general.fullbright" to "qol.visual.fullbright",
        "qol.chocolateFactoryShortcut" to "qol.misc.chocolateFactoryShortcut",
        "qol.timeTowerReady" to "qol.misc.timeTowerReady",
        "qol.supercraftSacks" to "qol.misc.supercraftSacks",
        "diana.warps" to "diana.burrows.warp.warps",
        "mining.misc.forgeNotification" to "mining.forgeHud.finishedMessage",
        "qol.misc.scrollableTooltips" to "inventory.tooltips.scrollableTooltips",
        "qol.misc.missingEnchants" to "inventory.tooltips.missingEnchants",
    )

    /**
     * Moves settings saved where an older version kept them to where they are now, so they keep their values. Works on
     * the saved file and on presets saved before the move.
     */
    private fun movePaths(tree: JsonObject) {
        for ((from, to) in MOVED_PATHS) {
            val fromKeys = from.split('.')
            val fromParent = fromKeys.dropLast(1).fold(tree as JsonObject?) { node, key -> node?.get(key) as? JsonObject }
            val value = fromParent?.remove(fromKeys.last()) ?: continue
            val toKeys = to.split('.')
            var node = tree
            for (key in toKeys.dropLast(1)) {
                node = node.get(key) as? JsonObject ?: JsonObject().also { node.add(key, it) }
            }
            if (!node.has(toKeys.last())) node.add(toKeys.last(), value)
        }
        // The old default amount presets get the new ones in between
        val signs = ((tree.get("bazaar") as? JsonObject)?.get("signs") as? JsonObject)
        if (signs?.get("presetList")?.asString == "64, 160, 640, 1k, 2240, 71680") {
            signs.addProperty("presetList", "64, 160, 320, 640, 1k, 2240, 4480, 10k, 71680")
        }
        // Inventory buttons lost their side and free grid: they go one after another until moved
        val buttons = ((tree.get("inventory") as? JsonObject)?.get("inventoryButtons") as? JsonObject)?.get("buttons") as? com.google.gson.JsonArray
        buttons?.forEach { entry ->
            val button = entry as? JsonObject ?: return@forEach
            button.remove("side") ?: return@forEach
            button.remove("gridX")
            button.remove("gridY")
        }
    }

    /** The whole config as JSON, as it is saved. */
    fun configTree(): JsonObject = gson.toJsonTree(config).asJsonObject

    /**
     * Replaces the settings with [tree] laid over the current ones: what [tree] does not have stays as it is. The
     * presets list is never replaced, so loading a preset does not lose the others. The config is saved.
     */
    fun applyConfigTree(tree: JsonObject) {
        val data = tree.deepCopy().also(::movePaths)
        data.remove(PRESETS_KEY)
        val skipped = applyInto(config, data, preset = true)
        if (skipped.isNotEmpty()) Kai.logger.warn("Settings of the preset that no longer fit, kept as they were: $skipped")
        editor = null
        migrate()
        saveConfig()
    }

    /**
     * Lays [json] over [target] setting by setting, matched by name, so the order never matters. A setting the mod no
     * longer has is ignored, one the JSON lacks keeps its current value, and one whose saved value no longer fits (another
     * type, a choice that was removed) keeps its current value too: one bad setting never loses the others.
     * Returns the paths of the settings that did not fit.
     */
    private fun applyInto(target: Any, json: JsonObject, path: String = "", preset: Boolean = false): List<String> {
        val skipped = mutableListOf<String>()
        for (field in exposedFields(target.javaClass)) {
            // The user's own data (bookmarks, histories, shortcuts...) is never changed by a preset
            if (preset && field.getAnnotation(NotInPresets::class.java) != null) continue
            val value = json.get(field.name) ?: continue
            val key = if (path.isEmpty()) field.name else "$path.${field.name}"
            field.isAccessible = true
            val current = runCatching { field.get(target) }.getOrNull()
            if (value is JsonObject && current != null && isSettingsHolder(current.javaClass)) {
                skipped += applyInto(current, value, key, preset)
                continue
            }
            val parsed = runCatching { gson.fromJson<Any?>(value, field.genericType) }.getOrNull()
            if (parsed == null || (!field.type.isPrimitive && !field.type.isInstance(parsed))) {
                skipped += key
                continue
            }
            // Choices removed from the mod come back as null in lists and maps
            when (parsed) {
                is MutableCollection<*> -> parsed.removeAll { it == null }
                is MutableMap<*, *> -> parsed.entries.removeAll { it.key == null || it.value == null }
            }
            if (runCatching { field.set(target, parsed) }.isFailure) skipped += key
        }
        return skipped
    }

    /**
     * [settings] as JSON for a preset: only the settings, without the presets list and without the user's own data
     * (fields marked [NotInPresets]).
     */
    fun presetTree(settings: Any = config): JsonObject {
        val tree = gson.toJsonTree(settings).asJsonObject
        tree.remove(PRESETS_KEY)
        stripUserData(settings, tree)
        return tree
    }

    /** Takes the user's own data out of a preset saved or shared by an older version. */
    fun cleanPreset(data: JsonObject) {
        data.remove(PRESETS_KEY)
        stripUserData(config, data)
    }

    private fun stripUserData(holder: Any, json: JsonObject) {
        for (field in exposedFields(holder.javaClass)) {
            if (field.getAnnotation(NotInPresets::class.java) != null) {
                json.remove(field.name)
                continue
            }
            val child = json.get(field.name) as? JsonObject ?: continue
            field.isAccessible = true
            val value = runCatching { field.get(holder) }.getOrNull() ?: continue
            if (isSettingsHolder(value.javaClass)) stripUserData(value, child)
        }
    }

    private fun exposedFields(type: Class<*>): List<Field> =
        generateSequence(type) { it.superclass }.takeWhile { it != Any::class.java }
            .flatMap { it.declaredFields.asSequence() }
            .filter { it.getAnnotation(Expose::class.java) != null && !Modifier.isStatic(it.modifiers) && !Modifier.isTransient(it.modifiers) }
            .toList()

    /** A group of settings (a category or an option made of several values), filled in field by field. */
    private fun isSettingsHolder(type: Class<*>): Boolean =
        !type.isEnum && !type.name.startsWith("java.") && !JsonElement::class.java.isAssignableFrom(type) &&
            exposedFields(type).isNotEmpty()

    /** The saved settings, read setting by setting like a preset, so a change in the mod never loses the rest. */
    /**
     * The settings the mod ships with: the code defaults with assets/kai/default_config.json on top (positions, features,
     * inventory buttons...). The user's own data and key binds are not in it.
     */
    fun defaultConfig(): KaiConfig {
        val settings = KaiConfig()
        runCatching {
            val stream = ConfigManager::class.java.getResourceAsStream("/assets/kai/default_config.json") ?: return settings
            val tree = stream.reader(Charsets.UTF_8).use { com.google.gson.JsonParser.parseReader(it).asJsonObject }
            movePaths(tree)
            applyInto(settings, tree, preset = true)
        }.onFailure { Kai.logger.warn("Could not read the default config", it) }
        return settings
    }

    private fun readConfig(): KaiConfig {
        val fresh = defaultConfig()
        if (!configFile.exists()) return fresh
        try {
            val tree = com.google.gson.JsonParser.parseString(Files.readString(configFile)).asJsonObject
            movePaths(tree)
            val skipped = applyInto(fresh, tree)
            if (skipped.isNotEmpty()) {
                backup(configFile)
                Kai.logger.warn("Settings that no longer fit were reset: $skipped")
            }
        } catch (e: Exception) {
            val copy = backup(configFile)
            Kai.logger.error("Could not read $configFile, a copy was saved to $copy", e)
        }
        return fresh
    }

    private fun backup(file: Path): Path {
        val copy = file.resolveSibling("${file.fileName}.broken-${System.currentTimeMillis()}")
        Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING)
        return copy
    }

    /** The key of the Presets category in the config file. */
    const val PRESETS_KEY = "presets"

    fun saveConfig() = write(configFile, config)

    fun saveStorage() = write(storageFile, storage)

    /** Opens the config screen, optionally searching for [search]. */
    fun openConfigGui(search: String? = null) {
        DelayedRun.runNextTick {
            McCompat.setScreen(ConfigScreen(search))
        }
    }

    /** Opens the original MoulConfig editor, which supports every editor type. */
    fun openClassicConfigGui(search: String? = null) {
        DelayedRun.runNextTick {
            val editor = getEditor()
            if (search != null) editor.search(search)
            val screen = MoulConfigScreenComponent(Component.empty(), GuiContext(GuiElementComponent(editor)), null)
            McCompat.setScreen(screen)
        }
    }

    private fun getEditor(): MoulConfigEditor<KaiConfig> = editor ?: run {
        val processor = MoulConfigProcessor(config)
        BuiltinMoulConfigGuis.addProcessors(processor)
        val driver = ConfigProcessorDriver(processor)
        driver.warnForPrivateFields = false
        driver.processConfig(config)
        MoulConfigEditor(processor).also { editor = it }
    }

    private fun <T> read(file: Path, type: Class<T>, fix: ((JsonObject) -> Unit)? = null): T? {
        if (!file.exists()) return null
        return try {
            val tree = com.google.gson.JsonParser.parseString(Files.readString(file))
            if (fix != null && tree is JsonObject) fix(tree)
            gson.fromJson(tree, type)
        } catch (e: Exception) {
            // Keep the broken file so the user's settings are not lost
            val backup = file.resolveSibling("${file.fileName}.broken-${System.currentTimeMillis()}")
            Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING)
            Kai.logger.error("Could not read $file, a copy was saved to $backup", e)
            null
        }
    }

    private fun write(file: Path, data: Any) {
        try {
            Files.createDirectories(file.parent)
            // Write to a temporary file first, so a crash while saving never leaves a half written file
            val temp = file.resolveSibling("${file.fileName}.tmp")
            Files.writeString(temp, gson.toJson(data))
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: Exception) {
            ErrorManager.logError(e, "Could not save ${file.fileName}")
        }
    }
}
