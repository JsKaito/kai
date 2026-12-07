package com.kai.features.diana

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.ProfileStorageData
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.TickEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.events.skyblock.ItemAddEvent
import com.kai.module.KaiModule
import com.kai.ui.ItemIcons
import com.kai.ui.OverlayCell
import com.kai.ui.OverlayLine
import com.kai.utils.ChatUtils
import com.kai.utils.SimpleTimeMark
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.removeColor
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import java.util.Locale
import kotlin.time.Duration.Companion.seconds

/**
 * How many rare Diana mobs went by without their best drop, for the player's own mobs and for loot shared ones:
 * King Minos since the last Shimmering Wool, Inquisitors since the last Chimera, Sphinxes since the last Looting VII,
 * Champions since the last Minos Relic and Manticores since the last Manti-core.
 *
 * - Own mobs count when the player digs them out ("Oi! You dug out a Minos Inquisitor!").
 * - Loot shared mobs count when Hypixel says "LOOT SHARE You received ... for assisting ...!" (another player's mob
 *   the player helped kill), as the rare mob seen near the player at that moment, like SBO does.
 * - A drop that comes within a few seconds of a LOOT SHARE message is a loot share drop; otherwise it is the
 *   player's own. Each resets its own counter.
 */
@KaiModule
object ShameTracker {
    private val config get() = Kai.config.diana.shameTracker

    /** [creatures] is how !shame calls the mobs counted: the Champion is not important enough to be named. */
    enum class Entry(
        val mob: String,
        val plural: String,
        val dropId: String,
        val dropName: String,
        val creatures: String,
    ) {
        // The order they are shown in; the Champion is last because its Relic is not a main drop
        MANTICORE("Manticore", "Manticores", "MANTI_CORE", "§6Manti-core", "Manticores"),
        KING_MINOS("King Minos", "Kings", "SHIMMERING_WOOL", "§6Shimmering Wool", "King Minos"),
        INQUISITOR("Minos Inquisitor", "Inquis", "ULTIMATE_CHIMERA;1", "§dChimera", "Minos Inquisitors"),
        SPHINX("Sphinx", "Sphinxes", "LOOTING_NEW;7", "§9Looting VII", "Sphinxes"),
        CHAMPION("Minos Champion", "Champs", "MINOS_RELIC", "§5Minos Relic", "Creatures"),
    }

    /** What the player typed after !shame ("manticore", "wool", "chimera", "looting", "relic"), in the same order. */
    private val ALIASES = mapOf(
        "manticore" to Entry.MANTICORE, "manticorecore" to Entry.MANTICORE, "manti" to Entry.MANTICORE,
        "wool" to Entry.KING_MINOS, "shimmering" to Entry.KING_MINOS, "shimmeringwool" to Entry.KING_MINOS,
        "king" to Entry.KING_MINOS, "kingminos" to Entry.KING_MINOS,
        "chimera" to Entry.INQUISITOR, "quimera" to Entry.INQUISITOR, "book" to Entry.INQUISITOR,
        "inquisitor" to Entry.INQUISITOR, "inquis" to Entry.INQUISITOR,
        "looting" to Entry.SPHINX, "looting7" to Entry.SPHINX, "lootingvii" to Entry.SPHINX,
        "sphinx" to Entry.SPHINX,
        "relic" to Entry.CHAMPION, "minosrelic" to Entry.CHAMPION,
    )

    /** What the player typed after !mobs: the mobs themselves (the Champion is left out). */
    private val MOB_ALIASES = mapOf(
        "manticore" to Entry.MANTICORE, "manticores" to Entry.MANTICORE, "manti" to Entry.MANTICORE,
        "king" to Entry.KING_MINOS, "kings" to Entry.KING_MINOS, "kingminos" to Entry.KING_MINOS,
        "inquisitor" to Entry.INQUISITOR, "inquisitors" to Entry.INQUISITOR, "inquis" to Entry.INQUISITOR,
        "sphinx" to Entry.SPHINX, "sphinxes" to Entry.SPHINX,
    )

    private fun entryOf(argument: String?): Entry? = entryIn(ALIASES, argument)

    /** Exact alias, else the alias it starts ("chim", "manti"), else the closest by typos ("chimra"). */
    private fun entryIn(aliases: Map<String, Entry>, argument: String?): Entry? {
        val word = argument?.lowercase()?.replace("-", "")?.takeIf { it.isNotEmpty() } ?: return null
        aliases[word]?.let { return it }
        aliases.entries.firstOrNull { it.key.startsWith(word) }?.let { return it.value }
        val best = aliases.entries.minBy { distance(word, it.key) }
        return best.value.takeIf { distance(word, best.key) <= maxOf(2, word.length / 3) }
    }

    private fun distance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            previous = current
        }
        return previous[b.length]
    }

    /**
     * The answer to "!shame chimera": "Minos Inquisitors since Chimera: 85 (Lootshare: 140)". Without a valid
     * argument it lists the ones that work.
     */
    fun partySummary(argument: String?): String {
        val entry = entryOf(argument) ?: return "Use !shame <manticore, wool, chimera, looting, relic>"
        val own = (own?.get(entry.name) ?: 0).addSeparators()
        val shared = (lootShare?.get(entry.name) ?: 0).addSeparators()
        return "${entry.creatures} since ${entry.dropName.removeColor()}: $own (Lootshare: $shared)"
    }

    /** Base drop chance in percent before Magic Find with a [rarity] Griffin; null when that Griffin can't drop it. */
    private fun baseChance(entry: Entry, rarity: GriffinPet.Rarity): Double? {
        val mythic = rarity == GriffinPet.Rarity.MYTHIC
        return when (entry) {
            Entry.KING_MINOS -> 0.75.takeIf { mythic } // Shimmering Wool
            Entry.MANTICORE -> 0.75.takeIf { mythic } // Manti-core
            Entry.INQUISITOR -> when (rarity) { // Chimera
                GriffinPet.Rarity.MYTHIC -> 2.5
                GriffinPet.Rarity.LEGENDARY -> 2.0
                else -> null
            }
            Entry.CHAMPION -> when (rarity) { // Minos Relic
                GriffinPet.Rarity.MYTHIC -> 0.15
                GriffinPet.Rarity.LEGENDARY -> 0.1
                GriffinPet.Rarity.EPIC -> 0.05
                else -> null
            }
            Entry.SPHINX -> 0.5 // Looting VII
        }
    }

    /** Other drops of the same mob, to learn the Magic Find of a mob from any of its drops. */
    private val OTHER_DROPS = mapOf(
        "Fateful Stinger" to Entry.MANTICORE,
        "Brain Food" to Entry.SPHINX,
    )

    private val magicFindPattern = Regex("""\(\+([\d,]+)[^)]*Magic Find\)""")
    private val lootingPattern = Regex("""Looting (7|VII)\b""")

    private val lastMagicFind get() = ProfileStorageData.profileSpecific?.dianaLastMagicFind

    /** "RARE DROP! Shimmering Wool (+566 ✯ Magic Find)": keeps the Magic Find of that drop (not there on lootshares). */
    private fun saveMagicFind(message: String) {
        val magicFind = magicFindPattern.find(message)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull() ?: return
        if (magicFind <= 0) return
        // Any drop of a mob tells its Magic Find: by the item's name, else the rare mob seen right before the drop
        val entry = Entry.entries.firstOrNull { message.contains(it.dropName.removeColor()) }
            ?: Entry.SPHINX.takeIf { lootingPattern.containsMatchIn(message) }
            ?: OTHER_DROPS.entries.firstOrNull { message.contains(it.key) }?.value
            ?: lastSeen.filterValues { it.passedSince() < 5.seconds }.maxByOrNull { it.value.toMillis() }?.key
            ?: return
        lastMagicFind?.put(entry.name, magicFind)
    }

    /**
     * The answer to "!chances [mf]" (or "!lschances [mf]", a fifth of it): the chance of each drop the Griffin out can
     * drop. With a number it is the Magic Find for everything; without, each mob's own saved Magic Find (and it is
     * shown). Magic Find raises a chance by 1% of its value per point.
     *
     * "Mythic Griffin chances: Shimmering Wool 3.00% (1/33) [MF 300] | Chimera 9.50% (1/11) [MF 280] | ..."
     * "Mythic Griffin chances (250 MF): Shimmering Wool 2.63% (1/38) | Chimera 8.75% (1/11) | ..."
     */
    fun chancesSummary(lootshare: Boolean, manualMagicFind: Int?): String {
        val known = GriffinPet.rarity
        val rarity = known ?: GriffinPet.Rarity.MYTHIC
        val griffin = "${rarity.display} Griffin" + if (known == null) " (assumed)" else ""
        val title = "$griffin | ${if (lootshare) "Lootshare Chances" else "Chances"}" +
            if (manualMagicFind != null) " ($manualMagicFind MF)" else ""
        val saved = lastMagicFind ?: return "$title: not loaded yet"
        val parts = CHANCE_ORDER.mapNotNull { (entry, label) ->
            val base = baseChance(entry, rarity) ?: return@mapNotNull null
            val magicFind = manualMagicFind ?: saved[entry.name] ?: return@mapNotNull "$label: N/A"
            var chance = base * (1 + magicFind / 100.0)
            if (lootshare) chance /= 5
            val percent = if (chance >= 10) "%.1f".format(Locale.ROOT, chance) else "%.2f".format(Locale.ROOT, chance)
            "$label $percent% (1/${Math.round(100 / chance)})" + if (manualMagicFind == null) " [MF $magicFind]" else ""
        }
        return "$title: " + parts.joinToString(" | ")
    }

    private val CHANCE_ORDER = listOf(
        Entry.MANTICORE to "Manti-core",
        Entry.KING_MINOS to "Shimmering Wool",
        Entry.INQUISITOR to "Chimera",
        Entry.SPHINX to "Looting VII",
        Entry.CHAMPION to "Minos Relic",
    )

    /** Oi! You dug out a Minos Inquisitor! (the first word changes) */
    private val dugOutPattern = Regex("(?:Oh|Uh oh|Yikes|Oi|Good Grief|Danger|Woah)! You dug out (?:a |an )?(?<mob>[\\w\\s-]+)!")

    /** LOOT SHARE You received loot for assisting [MVP+] Someone! (also shards: "You received 2 X Shards for ...") */
    private val lootSharePattern = Regex("LOOT SHARE You received .* for assisting .*")

    private var lastLootShare = SimpleTimeMark.farPast()

    /** When each rare mob was last seen near the player, by its name tag. */
    private val lastSeen = mutableMapOf<Entry, SimpleTimeMark>()
    private val lastLootShareCounted = mutableMapOf<Entry, SimpleTimeMark>()
    private val lastDrop = mutableMapOf<Entry, SimpleTimeMark>()

    private val own get() = ProfileStorageData.profileSpecific?.shameOwn
    private val lootShare get() = ProfileStorageData.profileSpecific?.shameLootShare

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!DianaApi.inHub()) return
        val message = event.cleanMessage.trim()
        dugOutPattern.matchEntire(message)?.let { match ->
            val mob = match.groups["mob"]!!.value.trim()
            Entry.entries.firstOrNull { it.mob == mob }?.let { entry ->
                own?.merge(entry.name, 1, Int::plus)
                countForEvent("${entry.name}_MOBS")
            }
            return
        }
        if (lootSharePattern.matches(message)) {
            lastLootShare = SimpleTimeMark.now()
            countLootShareMob()
            return
        }
        if (message.startsWith("RARE DROP!")) {
            saveMagicFind(message)
            // Books only say "Enchanted Book": those are caught when they reach the inventory
            Entry.entries.firstOrNull { message.contains(it.dropName.removeColor()) }?.let(::onDrop)
        }
    }

    @HandleEvent
    fun onItemAdd(event: ItemAddEvent) {
        if (!DianaApi.inHub() || event.source != ItemAddEvent.Source.INVENTORY) return
        Entry.entries.firstOrNull { it.dropId == event.id }?.let(::onDrop)
    }

    private fun onDrop(entry: Entry) {
        // The chat message and the item in the inventory are the same drop
        if ((lastDrop[entry] ?: SimpleTimeMark.farPast()).passedSince() < 5.seconds) return
        lastDrop[entry] = SimpleTimeMark.now()
        val fromLootShare = lastLootShare.passedSince() < 3.seconds
        val counters = (if (fromLootShare) lootShare else own) ?: return
        countForEvent("${entry.name}_DROPS" + if (fromLootShare) "_LS" else "")
        val count = counters[entry.name] ?: 0
        counters[entry.name] = 0
        val kind = if (fromLootShare) "Lootshare " else ""
        ChatUtils.chat("§e${entry.dropName} §eafter §c${count.addSeparators()} §e$kind${entry.plural}!")
    }

    /** The rare mob of this loot share: the one seen near the player most recently, once per kill. */
    private fun countLootShareMob() {
        val entry = lastSeen.filterValues { it.passedSince() < 3.seconds }.maxByOrNull { it.value.toMillis() }?.key ?: return
        if ((lastLootShareCounted[entry] ?: SimpleTimeMark.farPast()).passedSince() < 2.seconds) return
        lastLootShareCounted[entry] = SimpleTimeMark.now()
        lootShare?.merge(entry.name, 1, Int::plus)
        countForEvent("${entry.name}_MOBS_LS")
    }

    /**
     * The answer to "!mobs inquis": "Inquisitors: 89 (1.02%)": the mobs of that kind dug out this event, and what
     * percent of all the mobs dug out they are.
     */
    fun mobsSummary(argument: String?): String {
        val entry = entryIn(MOB_ALIASES, argument) ?: return "Use !mobs <inquisitor, manticore, king, sphinx>"
        val storage = ProfileStorageData.profileSpecific ?: return "Mobs: not loaded yet"
        DianaProfitTracker.mayorData()
        val count = storage.dianaEventDrops["${entry.name}_MOBS"] ?: 0
        val total = storage.dianaMayorMobs["TOTAL"] ?: 0
        val percent = if (total > 0) "%.2f".format(Locale.ROOT, count * 100.0 / total) else "0.00"
        val label = when (entry) {
            Entry.INQUISITOR -> "Inquisitors"
            Entry.KING_MINOS -> "Kings"
            else -> entry.creatures
        }
        return "$label: ${count.addSeparators()} ($percent%)"
    }

    /** Adds one to a counter of this event (rolling over to a new event first if one started). */
    private fun countForEvent(key: String) {
        DianaProfitTracker.mayorData()
        ProfileStorageData.profileSpecific?.dianaEventDrops?.merge(key, 1, Int::plus)
    }

    /**
     * The answer to "!drops chimera": "Chimera: 4 (9.09%) +1 Lootshare (2.50%)": the drops of this event, and the
     * percent of the mobs of that kind (dug out by you, or loot shared) that dropped it.
     */
    fun dropsSummary(argument: String?): String {
        val entry = entryOf(argument) ?: return "Use !drops <manticore, wool, chimera, looting, relic>"
        DianaProfitTracker.mayorData()
        val stats = ProfileStorageData.profileSpecific?.dianaEventDrops ?: return "Drops: not loaded yet"
        fun count(suffix: String) = stats["${entry.name}_$suffix"] ?: 0
        fun percent(drops: Int, mobs: Int) = if (mobs > 0) "%.2f".format(Locale.ROOT, drops * 100.0 / mobs) else "0.00"
        val drops = count("DROPS")
        val lootshareDrops = count("DROPS_LS")
        return "${entry.dropName.removeColor()}: $drops (${percent(drops, count("MOBS"))}%) " +
            "+$lootshareDrops Lootshare (${percent(lootshareDrops, count("MOBS_LS"))}%)"
    }

    /** Looks for rare mob name tags within 30 blocks, a few times a second. */
    @HandleEvent
    fun onTick(event: TickEvent) {
        if (!DianaApi.inHub()) return
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player ?: return
        if (player.tickCount % 5 != 0) return
        val level = minecraft.level ?: return
        for (entity in level.entitiesForRendering()) {
            val name = entity.customName?.string?.removeColor() ?: continue
            if (entity.distanceToSqr(player) > 30 * 30) continue
            val entry = Entry.entries.firstOrNull { name.contains(it.mob) } ?: continue
            lastSeen[entry] = SimpleTimeMark.now()
        }
    }

    fun reset() {
        own?.clear()
        lootShare?.clear()
        ChatUtils.chat("Shame Tracker reset.")
    }

    @HandleEvent
    fun onRender(event: GuiRenderEvent) {
        // Under a menu it is drawn by the menu events below, only with Show In Menus
        if (com.kai.utils.compat.McCompat.currentScreen() !is net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<*>) render(event.context)
    }

    @HandleEvent
    fun onInventoryRender(event: InventoryRenderEvent) {
        if (config.inMenus) render(event.context)
    }

    @HandleEvent
    fun onContainerRender(event: com.kai.events.render.ContainerRenderEvent) {
        if (config.inMenus) render(event.context)
    }

    private fun render(context: GuiGraphicsExtractor) {
        if (!config.enabled || !DianaApi.isDoingDiana()) return
        val own = own ?: return
        val lootShare = lootShare ?: return
        val lines = mutableListOf(
            OverlayLine("", reserveIconSpace = true, cells = listOf(OverlayCell(""), OverlayCell("§7Own"), OverlayCell("§7Lootshare"))),
            OverlayLine.spacer(),
        )
        for (entry in Entry.entries) {
            lines += OverlayLine(
                entry.dropName,
                icon = ItemIcons.get(entry.dropId),
                reserveIconSpace = true,
                cells = listOf(
                    OverlayCell("§8${entry.plural}"),
                    OverlayCell("§e§l${(own[entry.name] ?: 0).addSeparators()}"),
                    OverlayCell("§b§l${(lootShare[entry.name] ?: 0).addSeparators()}"),
                ),
            )
        }
        config.position.renderLines(context, lines, "Shame Tracker", title = "§lShame Tracker")
    }
}
