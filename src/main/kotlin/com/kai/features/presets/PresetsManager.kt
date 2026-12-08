package com.kai.features.presets

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.annotations.Expose
import com.kai.Kai
import com.kai.config.ConfigManager
import com.kai.config.KaiConfig
import com.kai.config.features.presets.PresetsConfig.CustomPreset
import com.kai.config.features.presets.PresetsConfig.DefaultPreset
import com.kai.utils.ChatUtils
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption
import net.minecraft.client.Minecraft
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Saves, loads, shares and imports presets. A preset is the whole config as JSON (every on/off option, number, text and
 * overlay position), without the presets list and without the user's own data (bookmarks, histories, shortcuts...).
 */
object PresetsManager {
    private const val FEATURES_PACKAGE = "com.kai.config.features."
    private const val SHARE_PREFIX = "KaiPreset1:"

    private val custom get() = Kai.config.presets.custom

    /** All the current settings, except the presets themselves. */
    fun snapshot(): JsonObject = ConfigManager.presetTree()

    fun freshName(): String {
        val names = custom.map { it.name }.toSet()
        return generateSequence(1) { it + 1 }.map { "Preset $it" }.first { it !in names }
    }

    fun save(preset: CustomPreset) {
        preset.data = snapshot()
        ConfigManager.saveConfig()
        ChatUtils.chat("§aSaved your settings in the preset §f${preset.title()}§a.")
    }

    fun load(preset: CustomPreset) {
        val data = preset.data ?: return ChatUtils.chat("§cThis preset is empty. Save it first.")
        install(data, preset.title())
    }

    fun loadDefault(preset: DefaultPreset) = install(preset.build(), preset.label)

    private fun install(data: JsonObject, name: String) {
        ConfigManager.applyConfigTree(data)
        ChatUtils.chat("§aLoaded the preset §f$name§a.")
        // The open config screen shows the old settings
        ConfigManager.openConfigGui()
    }

    // <editor-fold desc="Sharing">
    fun share(preset: CustomPreset) {
        val data = preset.data ?: return ChatUtils.chat("§cThis preset is empty. Save it first.")
        val wrapper = JsonObject().apply {
            addProperty("name", preset.title())
            add("data", data.deepCopy().also(ConfigManager::cleanPreset))
        }
        val bytes = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(wrapper.toString().toByteArray(Charsets.UTF_8)) }
        }.toByteArray()
        Minecraft.getInstance().keyboardHandler.clipboard = SHARE_PREFIX + Base64.getEncoder().encodeToString(bytes)
        ChatUtils.chat("§aCopied the preset §f${preset.title()}§a. Send it to someone: they use Import Preset.")
    }

    fun importFromClipboard() {
        val code = Minecraft.getInstance().keyboardHandler.clipboard.trim()
        if (!code.startsWith(SHARE_PREFIX)) return ChatUtils.chat("§cYour clipboard has no preset code. Copy one first.")
        val wrapper = runCatching {
            val bytes = Base64.getDecoder().decode(code.removePrefix(SHARE_PREFIX))
            val json = GZIPInputStream(ByteArrayInputStream(bytes)).use { String(it.readBytes(), Charsets.UTF_8) }
            JsonParser.parseString(json).asJsonObject
        }.getOrNull()
        val data = wrapper?.get("data") as? JsonObject
        if (data == null) return ChatUtils.chat("§cThat code is not a valid preset.")
        // Whatever the code holds about presets or the sender's own data is ignored: it can only bring settings
        ConfigManager.cleanPreset(data)

        val preset = CustomPreset()
        val sharedName = wrapper.get("name")?.asString?.takeIf { it.isNotBlank() } ?: freshName()
        preset.name = if (custom.any { it.name == sharedName }) freshName() else sharedName
        preset.data = data
        custom.add(preset)
        ConfigManager.saveConfig()
        ChatUtils.chat("§aImported the preset §f${preset.name}§a. Load it when you want to use it.")
        ConfigManager.openConfigGui()
    }
    // </editor-fold>

    // <editor-fold desc="Ready-made presets">
    fun defaultPresets(): List<DefaultPreset> = listOf(
        DefaultPreset("Default", "The settings as the mod ships them.") { factorySettings() },
        DefaultPreset("No Animations", "Turns the animations of big drops off.") {
            withOptions(ANIMATION_OPTIONS, false)
        },
        DefaultPreset("All Enabled", "Turns every on/off option on.") { withOptions(onOffOptions(), true) },
        DefaultPreset("All Disabled", "Turns every on/off option off.") { withOptions(onOffOptions(), false) },
    )

    private val ANIMATION_OPTIONS = listOf(
        "rngAnimations.animations.rareDrops.animation",
        "rngAnimations.animations.vanguardCorpse.enabled",
        "rngAnimations.animations.dyeDrop.enabled",
    )

    private fun factorySettings(): JsonObject =
        ConfigManager.presetTree(ConfigManager.defaultConfig())

    /** The current settings with the given on/off options set to [value]. */
    private fun withOptions(paths: List<String>, value: Boolean): JsonObject {
        val tree = snapshot()
        for (path in paths) {
            val keys = path.split('.')
            var node = tree
            for (key in keys.dropLast(1)) node = node.get(key) as? JsonObject ?: return@withOptions tree
            if (node.has(keys.last())) node.addProperty(keys.last(), value)
        }
        return tree
    }

    /** The path of every on/off option of the config, like "rngAnimations.animations.dyeDrop.enabled". */
    private fun onOffOptions(): List<String> {
        val found = mutableListOf<String>()
        fun visit(holder: Any, path: String) {
            for (field in holder.javaClass.declaredFields) {
                if (field.getAnnotation(Expose::class.java) == null) continue
                val key = if (path.isEmpty()) field.name else "$path.${field.name}"
                if (path.isEmpty() && field.name == ConfigManager.PRESETS_KEY) continue
                field.isAccessible = true
                when {
                    field.type == Boolean::class.javaPrimitiveType && field.getAnnotation(ConfigOption::class.java) != null -> found += key
                    field.type.name.startsWith(FEATURES_PACKAGE) -> field.get(holder)?.let { visit(it, key) }
                }
            }
        }
        visit(Kai.config, "")
        return found
    }
    // </editor-fold>
}
