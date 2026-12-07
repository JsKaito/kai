package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.ProfileStorageData
import com.kai.data.SlayerApi
import com.kai.data.SlayerType
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.module.KaiModule
import com.kai.ui.anim.CutsceneSound
import com.kai.utils.ChatUtils
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.StringUtils.parseNumber
import net.minecraft.sounds.SoundEvents
import kotlin.math.roundToInt

/**
 * Warns when the selected item of an RNG meter reaches 50%, to change it:
 * - Opening an "... RNG Meter" menu reads the selected item and its progress ("stored/required" in its lore).
 * - Slayer meters also grow with each boss: the "RNG Meter - X Stored XP" chat line is compared with the meter XP the
 *   menu showed last for that slayer.
 * It warns once per item, again only after the meter went under 50%.
 */
@KaiModule
object RngMeterWarning {
    private val config get() = Kai.config.rngAnimations.rngMeterWarning
    private val slayerData get() = ProfileStorageData.profileSpecific?.slayerRngMeter

    private val progressPattern = Regex(""".*?(?<stored>\d[\d,.]*[kKmMbB]?)\s*/\s*(?<required>\d[\d,.]*[kKmMbB]?)\s*""")
    private val storedXpPattern = Regex("""\s*RNG Meter - (?<xp>[\d,.kKmM]+) Stored XP""")

    /** Meters already warned about, by menu and item. */
    private val warned = mutableSetOf<String>()

    @HandleEvent
    fun onOpen(event: InventoryOpenEvent) = readMenu(event)

    @HandleEvent
    fun onUpdated(event: InventoryUpdatedEvent) = readMenu(event)

    private fun readMenu(event: InventoryEvent) {
        if (!config.enabled) return
        val title = event.cleanInventoryName
        if (!title.endsWith("RNG Meter")) return
        for (stack in event.items.values) {
            val lore = stack.getCleanLore()
            if (lore.none { it.contains("SELECTED") }) continue
            val (stored, required) = lore.firstNotNullOfOrNull { line ->
                progressPattern.matchEntire(line.trim())?.let { match ->
                    val stored = match.groups["stored"]!!.value.parseNumber() ?: return@let null
                    val required = match.groups["required"]!!.value.parseNumber() ?: return@let null
                    stored to required
                }
            } ?: continue
            val item = stack.hoverName.string.trim()
            slayerOf(title)?.let { type ->
                slayerData?.selectedItem?.set(type.name, item)
                slayerData?.selectedRequired?.set(type.name, required.toLong())
            }
            check("$title|$item", item, stored, required)
        }
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!config.enabled) return
        val match = storedXpPattern.matchEntire(event.cleanMessage) ?: return
        val stored = match.groups["xp"]!!.value.parseNumber() ?: return
        val type = SlayerApi.activeType ?: return
        val data = slayerData ?: return
        val item = data.selectedItem[type.name] ?: return
        val required = data.selectedRequired[type.name]?.toDouble() ?: return
        check("${type.name}|$item", item, stored, required)
    }

    private fun slayerOf(title: String): SlayerType? =
        SlayerType.entries.firstOrNull { title.contains(it.displayName) || title.contains(it.shortName) }

    private fun check(key: String, item: String, stored: Double, required: Double) {
        if (required <= 0) return
        val percent = stored / required * 100
        if (percent < 50) {
            warned.remove(key)
            return
        }
        if (!warned.add(key)) return
        ChatUtils.chat("§eYour §b$item §emeter is at §c${percent.roundToInt()}%§e. Disable it!")
        if (config.sound) CutsceneSound.play(SoundEvents.NOTE_BLOCK_PLING.value(), 0.8f, 1f)
    }
}
