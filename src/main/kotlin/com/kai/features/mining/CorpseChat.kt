package com.kai.features.mining

/**
 * The parts of [CorpseLocator] that don't need the game: the kinds of corpse, the chat messages it reads and sends,
 * and where the ladder of a mineshaft is from its entrance.
 */
object CorpseChat {
    enum class Type(val label: String, val color: String, val argb: Int, val helmet: String) {
        LAPIS("Lapis", "§9", 0xFF5555FF.toInt(), "LAPIS_ARMOR_HELMET"),
        TUNGSTEN("Tungsten", "§7", 0xFFAAAAAA.toInt(), "MINERAL_HELMET"),
        UMBER("Umber", "§6", 0xFFFFAA00.toInt(), "ARMOR_OF_YOG_HELMET"),
        VANGUARD("Vanguard", "§f", 0xFFFFFFFF.toInt(), "VANGUARD_HELMET"),
        ;

        companion object {
            fun ofHelmet(id: String?) = entries.firstOrNull { it.helmet == id }
            fun ofLabel(label: String) = entries.firstOrNull { it.label.equals(label, ignoreCase = true) }
        }
    }

    /** A corpse someone shared in party chat. */
    data class Shared(val player: String, val x: Int, val y: Int, val z: Int, val type: Type)

    /** Party > [MVP+] Someone: x: -164, y: 8, z: -154 | (Lapis Corpse) */
    private val sharedPattern = Regex(
        """Party > (?:\[[^\]]+] )?(?<name>\w{1,16}): x: (?<x>-?\d+),? y: (?<y>-?\d+),? z: (?<z>-?\d+) \| \((?<type>\w+) Corpse\).*""",
    )

    /** LAPIS CORPSE LOOT! */
    private val lootPattern = Regex(""" *(?<type>[A-Z]+) CORPSE LOOT! *""")

    fun parseShared(message: String): Shared? {
        val match = sharedPattern.matchEntire(message) ?: return null
        val type = Type.ofLabel(match.groups["type"]!!.value) ?: return null
        return Shared(
            match.groups["name"]!!.value,
            match.groups["x"]!!.value.toInt(),
            match.groups["y"]!!.value.toInt(),
            match.groups["z"]!!.value.toInt(),
            type,
        )
    }

    fun lootedType(message: String): Type? = lootPattern.matchEntire(message)?.let { Type.ofLabel(it.groups["type"]!!.value) }

    fun format(type: Type, x: Int, y: Int, z: Int) = "x: $x, y: $y, z: $z | (${type.label} Corpse)"

    /**
     * From the entrance, facing ([stepX], [stepZ]): 7 blocks ahead, 2 to the right and 15 down is the bottom of the
     * ladder shaft (SkyHanni's numbers). Returns the offset x, y, z.
     */
    fun ladderOffset(stepX: Int, stepZ: Int) = intArrayOf(stepX * 7 - stepZ * 2, -15, stepZ * 7 + stepX * 2)
}
