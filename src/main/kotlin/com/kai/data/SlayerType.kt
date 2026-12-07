package com.kai.data

/**
 * The slayer bosses, with the areas where each one can be done. Same names and areas SkyHanni uses
 * (SlayerApi.checkTypeForCurrentArea); the area names are the ones shown in the scoreboard location line.
 * [shortName] is used in overlay titles, like "Tarantula Tracker".
 */
enum class SlayerType(
    val displayName: String,
    val shortName: String,
    val areas: Set<String>,
    val otherNames: List<String> = emptyList(),
) {
    REVENANT("Revenant Horror", "Revenant", setOf("Revenant Cave", "Crypts"), listOf("Atoned Horror")),
    TARANTULA(
        "Tarantula Broodfather",
        "Tarantula",
        setOf("Spider Mound", "Arachne's Burrow", "Arachne's Sanctuary", "Burning Desert"),
        listOf("Conjoined Brood"),
    ),
    SVEN("Sven Packmaster", "Sven", setOf("Ruins", "Howling Cave", "Soul Cave", "Spirit Cave")),
    VOID("Voidgloom Seraph", "Voidgloom", setOf("Void Sepulture", "Zealot Bruiser Hideout")),
    INFERNO("Inferno Demonlord", "Inferno", setOf("Stronghold", "The Wasteland", "Smoldering Tomb")),
    VAMPIRE("Bloodfiend", "Vampire", setOf("Stillgore Château", "Oubliette")),
    ;

    companion object {
        /** The slayer of a scoreboard line like "Tarantula Broodfather IV", or null. */
        fun getByName(name: String): SlayerType? = entries.firstOrNull { slayer ->
            name.contains(slayer.displayName) || slayer.otherNames.any { name.contains(it) }
        }

        /** The slayer that is done in this area, or null. */
        fun getByArea(area: String?): SlayerType? = area?.let { entries.firstOrNull { slayer -> it in slayer.areas } }
    }
}
