package com.kai.features.mining

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.TabListData
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.module.KaiModule
import com.kai.ui.OverlayLine
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.repopatterns.RepoPattern
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/**
 * A small one-line display of the Glacite Mineshaft pity, like the Ubik's Cube timer: the counter of Hypixel's
 * Pity tab list widget (" Glacite Mineshafts: 124/2,000"), which guarantees a Mineshaft at 2,000.
 * Shown in the Glacite Tunnels.
 */
@KaiModule
object MineshaftPityDisplay {
    private val config get() = Kai.config.mining.mineshaft.pity

    // REGEX-TEST: Glacite Mineshafts: 124/2,000
    private val tabPityPattern by RepoPattern.pattern(
        "mining.mineshaft.pity",
        "Glacite Mineshafts: (?<pity>[\\d,]+)/(?<max>[\\d,]+)",
    )

    /** Lazy: item stacks can't be made while the mod loads. */
    private val icon by lazy { ItemStack(Items.PACKED_ICE) }

    private fun readPity(): Pair<Int, Int>? = TabListData.cleanLines.firstNotNullOfOrNull { line ->
        tabPityPattern.matchMatcher(line) {
            val pity = group("pity").replace(",", "").toIntOrNull() ?: return@matchMatcher null
            val max = group("max").replace(",", "").toIntOrNull() ?: return@matchMatcher null
            pity to max
        }
    }

    private fun isShown() = config.enabled && SkyBlockUtils.inSkyBlock &&
        SkyBlockUtils.currentIsland == DWARVEN_MINES && SkyBlockUtils.currentArea in GLACITE_AREAS

    @HandleEvent
    fun onRender(event: GuiRenderEvent) = render(event.context)

    @HandleEvent
    fun onInventoryRender(event: InventoryRenderEvent) = render(event.context)

    private fun render(context: GuiGraphicsExtractor) {
        if (!isShown()) return
        val text = readPity()?.let { (pity, max) ->
            val percent = pity * 100.0 / max
            "${color(percent)}${pity.addSeparators()}§7/§e${max.addSeparators()}"
        } ?: "§cEnable the Pity widget in /tab"
        config.position.renderLines(context, listOf(OverlayLine(text, itemIcon = icon)), "Mineshaft Pity")
    }

    /** Closer to the guaranteed Mineshaft, greener. */
    private fun color(percent: Double) = when {
        percent >= 90 -> "§a"
        percent >= 60 -> "§e"
        percent >= 30 -> "§6"
        else -> "§c"
    }

    private const val DWARVEN_MINES = "mining_3"
    private val GLACITE_AREAS = setOf("Glacite Tunnels", "Great Glacite Lake", "Dwarven Base Camp", "Fossil Research Center")
}
