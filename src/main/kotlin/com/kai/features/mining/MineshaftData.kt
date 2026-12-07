package com.kai.features.mining

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.kai.features.mining.CorpseChat.Type

/**
 * What a Glacite Mineshaft is, read without the game (so it can be tested):
 * - its type and variant from the server line of the scoreboard ("12/06/26 m97CR TOPA_1"), like SkyblockAPI;
 * - its corpses from the "Frozen Corpses" part of the tab list (" Umber: NOT LOOTED");
 * - where corpses can be in it, from SkyOcean's list (meowdding-repo, MIT): `assets/kai/repo/mining`;
 * - the message saying it all, with the keys you have for each corpse (like SkyOcean's announcement).
 */
object MineshaftData {
    /** The mineshafts and their four letter id on the scoreboard (SkyblockAPI's MineshaftType). */
    enum class Kind(val id: String, val label: String, val color: String) {
        TOPAZ("TOPA", "Topaz", "§e"),
        SAPPHIRE("SAPP", "Sapphire", "§b"),
        AMETHYST("AMET", "Amethyst", "§5"),
        AMBER("AMBE", "Amber", "§6"),
        JADE("JADE", "Jade", "§a"),
        TITANIUM("TITA", "Titanium", "§f"),
        UMBER("UMBE", "Umber", "§6"),
        TUNGSTEN("TUNG", "Tungsten", "§7"),
        VANGUARD("FAIR", "Vanguard", "§b"),
        RUBY("RUBY", "Ruby", "§c"),
        ONYX("ONYX", "Onyx", "§8"),
        AQUAMARINE("AQUA", "Aquamarine", "§3"),
        CITRINE("CITR", "Citrine", "§e"),
        PERIDOT("PERI", "Peridot", "§2"),
        JASPER("JASP", "Jasper", "§d"),
        OPAL("OPAL", "Opal", "§f"),
        LITTLE("LITT", "Little", "§7"),
        ;

        companion object {
            fun ofId(id: String) = entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
        }
    }

    enum class Variant(val id: String, val label: String) {
        ONE("1", "1"),
        TWO("2", "2"),
        CRYSTAL("C", "Crystal"),
        ;

        companion object {
            fun ofId(id: String) = entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: ONE
        }
    }

    data class Shaft(val kind: Kind, val variant: Variant?) {
        val label: String get() = kind.color + kind.label + (variant?.let { " ${it.label}" } ?: "")
    }

    data class FrozenCorpse(val type: Type, val looted: Boolean)

    /** The keys each corpse needs (Lapis needs none). */
    val keyOf = mapOf(Type.TUNGSTEN to "TUNGSTEN_KEY", Type.UMBER to "UMBER_KEY", Type.VANGUARD to "SKELETON_KEY")

    private val typePattern = Regex("""(?<type>[A-Za-z]{4})_(?<variant>[12Cc])\s*$""")

    /** The mineshaft from the scoreboard lines (colors removed), or null when none says it. */
    fun shaftOf(scoreboard: List<String>): Shaft? {
        for (line in scoreboard) {
            val match = typePattern.find(line.trim()) ?: continue
            val kind = Kind.ofId(match.groups["type"]!!.value) ?: continue
            // A Little mineshaft has no variants
            return Shaft(kind, if (kind == Kind.LITTLE) null else Variant.ofId(match.groups["variant"]!!.value))
        }
        return null
    }

    private val corpsePattern = Regex("""^\s*(?<type>Lapis|Tungsten|Umber|Vanguard): (?<state>.+?)\s*$""")

    /** The corpses of the "Frozen Corpses" tab list lines (colors removed). */
    fun corpsesOf(tabList: List<String>): List<FrozenCorpse> = tabList.mapNotNull { line ->
        val match = corpsePattern.matchEntire(line) ?: return@mapNotNull null
        val type = Type.ofLabel(match.groups["type"]!!.value) ?: return@mapNotNull null
        FrozenCorpse(type, match.groups["state"]!!.value.trim().equals("LOOTED", ignoreCase = true))
    }

    /** "Mineshaft: Topaz 1 | 2 Lapis, 1 Umber" */
    fun summary(shaft: Shaft, corpses: List<FrozenCorpse>): String {
        val counts = corpses.groupingBy { it.type }.eachCount().toSortedMap()
        val list = counts.entries.joinToString("§7, ") { (type, count) -> "§f$count ${type.color}${type.label}" }
        return "§7Mineshaft: ${shaft.label}" + if (list.isEmpty()) "" else " §8| $list"
    }

    /**
     * "Keys: 1 Umber (3 keys), 1 Vanguard (0 keys)": for each kind of corpse that needs a key, how many there are and
     * how many keys you have ([keys] by item id); red when there are fewer keys than corpses. Null when none needs one.
     */
    fun keysLine(corpses: List<FrozenCorpse>, keys: Map<String, Int>): String? {
        val parts = corpses.groupingBy { it.type }.eachCount().toSortedMap().mapNotNull { (type, count) ->
            val key = keyOf[type] ?: return@mapNotNull null
            val have = keys[key] ?: 0
            val color = if (have >= count) "§a" else "§c"
            "§f$count ${type.color}${type.label} §8($color$have ${if (have == 1) "key" else "keys"}§8)"
        }
        if (parts.isEmpty()) return null
        return "§7Keys: " + parts.joinToString("§7, ")
    }

    /** The places corpses can be, per mineshaft id and variant, as x, y, z. */
    class Spots(private val byShaft: Map<String, Map<Variant, List<IntArray>>>) {
        fun of(shaft: Shaft): List<IntArray> = byShaft[shaft.kind.id]?.get(shaft.variant ?: Variant.ONE).orEmpty()
    }

    /** Reads SkyOcean's two files: the spots of each mineshaft, and the ones of every Crystal variant. */
    fun readSpots(corpsesJson: String, crystalJson: String): Spots {
        fun position(text: String) = text.split(',').map { it.trim().toInt() }.toIntArray()
        val crystal = JsonParser.parseString(crystalJson).asJsonObject.getAsJsonArray("@default").map { position(it.asString) }
        val result = HashMap<String, Map<Variant, List<IntArray>>>()
        for ((id, value) in JsonParser.parseString(corpsesJson).asJsonObject.entrySet()) {
            val variants = HashMap<Variant, List<IntArray>>()
            for ((variantName, spots) in (value as JsonObject).entrySet()) {
                val variant = Variant.entries.firstOrNull { it.name == variantName } ?: continue
                variants[variant] = if (spots.isJsonArray) spots.asJsonArray.map { position(it.asString) } else crystal
            }
            result[id] = variants
        }
        return Spots(result)
    }
}
