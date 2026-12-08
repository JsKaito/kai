package com.kai.config.features.mining

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class MiningConfig {
    @Expose
    @ConfigOption(name = "Heart of the Mountain", desc = "Help to level up your /hotm perks.")
    @Accordion
    val hotm: HotmConfig = HotmConfig()

    @Expose
    @ConfigOption(name = "Commissions", desc = "Your commissions on screen.")
    @Accordion
    val commissions: CommissionsOverlayConfig = CommissionsOverlayConfig()

    @Expose
    @ConfigOption(name = "Forge", desc = "Your Forge slots on screen, and a message when they finish.")
    @Accordion
    val forgeHud: ForgeHudConfig = ForgeHudConfig()

    @Expose
    @ConfigOption(name = "Pickaxe Ability", desc = "Your pickaxe ability cooldown.")
    @Accordion
    val pickaxeAbility: PickaxeAbilityConfig = PickaxeAbilityConfig()

    @Expose
    @ConfigOption(name = "Mining Events", desc = "Upcoming mining events.")
    @Accordion
    val miningEvent: MiningEventConfig = MiningEventConfig()

    @Expose
    @ConfigOption(name = "Glacite Mineshaft", desc = "Mineshaft pity, info, corpse waypoints and the entrance of Glacite Mineshafts.")
    @Accordion
    val mineshaft: MineshaftConfig = MineshaftConfig()

    @Expose
    @ConfigOption(name = "Crystal Hollows", desc = "The real powder of Crystal Hollows chests.")
    @Accordion
    val misc: MiscConfig = MiscConfig()

    class MiscConfig {
        @Expose
        @ConfigOption(
            name = "Real Chest Powder",
            desc = "Show the Gemstone Powder a Crystal Hollows chest really gives you with your bonuses. Hover it for each " +
            "bonus.",
        )
        @io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
        var actualPowder: Boolean = true
    }

    @Expose
    @ConfigOption(name = "Vanguard Corpse Tracker", desc = "Track the loot of Vanguard Corpses.")
    @Accordion
    val vanguardCorpseTracker: VanguardCorpseTrackerConfig = VanguardCorpseTrackerConfig()

    @Expose
    @ConfigOption(name = "Crystal Nucleus Tracker", desc = "Track the loot of Crystal Nucleus runs.")
    @Accordion
    val crystalNucleusTracker: CrystalNucleusTrackerConfig = CrystalNucleusTrackerConfig()

    @Expose
    @ConfigOption(name = "Ghost Tracker", desc = "Track the loot of ghosts in the Mist.")
    @Accordion
    val ghostTracker: GhostTrackerConfig = GhostTrackerConfig()
}
