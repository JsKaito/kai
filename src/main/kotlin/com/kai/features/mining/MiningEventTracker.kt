package com.kai.features.mining

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.module.KaiModule
import com.kai.ui.OverlayLine
import com.kai.utils.ApiUtils
import com.kai.utils.SkyBlockUtils
import net.minecraft.client.gui.GuiGraphicsExtractor
import java.util.concurrent.CompletableFuture

/**
 * Upcoming Dwarven Mines and Crystal Hollows events, read from the same community data SkyHanni uses
 * (Soopy's API, fed by players' clients). It only reads: this mod sends nothing.
 * One line per island, events in order joined by arrows: `Dwarven Mines » Raffle → 2x Powder → Wind`.
 */
@KaiModule
object MiningEventTracker {
    private val config get() = Kai.config.mining.miningEvent

    private const val URL = "https://api.soopy.dev/skyblock/chevents/get"
    private const val DWARVEN = "mining_3"
    private const val HOLLOWS = "crystal_hollows"

    private enum class Event(val label: String, val color: String, val length: Long, val dwarvenOnly: Boolean = false) {
        GONE_WITH_THE_WIND("Gone With The Wind", "§9", 18 * 60_000L),
        DOUBLE_POWDER("2x Powder", "§b", 15 * 60_000L),
        GOBLIN_RAID("Goblin Raid", "§c", 5 * 60_000L, true),
        BETTER_TOGETHER("Better Together", "§d", 18 * 60_000L),
        RAFFLE("Raffle", "§6", 160_000L, true),
        MITHRIL_GOURMAND("Mithril Gourmand", "§3", 10 * 60_000L, true),
        ;

        companion object {
            fun of(name: String): Event? {
                val key = name.uppercase().filter { it.isLetterOrDigit() }
                return entries.firstOrNull { entry -> entry.name.filter { it.isLetterOrDigit() } == key }
            }
        }
    }

    private class Running(val event: Event, val endsAt: Long, val double: Boolean)

    @Volatile
    private var islands: Map<String, List<Running>> = emptyMap()

    @Volatile
    private var failed = false

    @Volatile
    private var nextFetch = 0L

    @HandleEvent
    fun onSecondPassed(event: SecondPassedEvent) {
        if (!config.enabled || !SkyBlockUtils.inSkyBlock) return
        if (System.currentTimeMillis() < nextFetch) return
        nextFetch = System.currentTimeMillis() + 60_000
        CompletableFuture.runAsync { fetch() }
    }

    private fun fetch() {
        val root = ApiUtils.getJson(URL)?.takeIf { it.isJsonObject }?.asJsonObject
        val data = root?.takeIf { it.get("success")?.asBoolean == true }?.getAsJsonObject("data")
        val running = data?.getAsJsonObject("running_events")
        if (data == null || running == null) {
            failed = true
            nextFetch = System.currentTimeMillis() + 5 * 60_000
            return
        }
        failed = false
        data.get("update_in")?.asLong?.let { nextFetch = System.currentTimeMillis() + it.coerceIn(15_000, 300_000) }
        islands = running.entrySet().mapNotNull { (key, list) ->
            val island = islandId(key) ?: return@mapNotNull null
            val events = list.asJsonArray.mapNotNull { element ->
                val obj = element.asJsonObject
                val event = Event.of(obj.get("event").asString) ?: return@mapNotNull null
                if (event.dwarvenOnly && island != DWARVEN) return@mapNotNull null
                Running(event, obj.get("ends_at").asLong, obj.get("is_double")?.asBoolean == true)
            }.sortedBy { it.endsAt - it.event.length }
            island to events
        }.toMap()
    }

    /** True while the event is running on [island] (Soopy's data; empty when the overlay is off). */
    fun isRunning(name: String, island: String?): Boolean {
        val event = Event.of(name) ?: return false
        val now = System.currentTimeMillis()
        return islands[island ?: return false].orEmpty().any { it.event == event && it.endsAt > now && it.endsAt - it.event.length <= now }
    }

    private fun islandId(key: String) = when (key.lowercase()) {
        "dwarven_mines", DWARVEN -> DWARVEN
        "crystal_hollows" -> HOLLOWS
        else -> null
    }

    private fun isShown() = config.enabled && SkyBlockUtils.inSkyBlock &&
        (config.outsideMining || SkyBlockUtils.currentIsland.let { it == DWARVEN || it == HOLLOWS })

    @HandleEvent
    fun onRender(event: GuiRenderEvent) = render(event.context)

    @HandleEvent
    fun onInventoryRender(event: InventoryRenderEvent) = render(event.context)

    private fun render(context: GuiGraphicsExtractor) {
        if (!isShown()) return
        val lines = mutableListOf<OverlayLine>()
        if (failed) lines += OverlayLine("§cMining events unavailable")
        for ((id, name) in listOf(DWARVEN to "Dwarven Mines", HOLLOWS to "Crystal Hollows")) lines += islandLine(id, name)
        config.position.renderLines(context, lines, "Mining Events")
    }

    private fun islandLine(id: String, name: String): OverlayLine {
        val now = System.currentTimeMillis()
        val upcoming = islands[id].orEmpty().filter { it.endsAt > now }
        val text = if (upcoming.isEmpty()) {
            "§7???"
        } else {
            upcoming.joinToString(" §8→ ") { running ->
                val one = running.event.color + running.event.label
                if (running.double) "$one §8→ $one" else one
            }
        }
        return OverlayLine("§a$name §8» $text")
    }

}
