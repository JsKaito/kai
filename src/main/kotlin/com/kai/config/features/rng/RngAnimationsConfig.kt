package com.kai.config.features.rng

import com.google.gson.annotations.Expose
import com.kai.config.features.qol.DyeDropConfig
import com.kai.config.features.qol.RngMeterWarningConfig
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Everything about RNG: the animations of big drops, the RNG meters and Magic Find. */
class RngAnimationsConfig {
    @Expose
    @ConfigOption(name = "Animations", desc = "Animations for rare drops.")
    @Accordion
    val animations: AnimationsConfig = AnimationsConfig()

    @Expose
    @ConfigOption(name = "RNG Meter", desc = "RNG meter helpers.")
    @Accordion
    val rngMeterWarning: RngMeterWarningConfig = RngMeterWarningConfig()

    @ConfigOption(name = "Magic Find Calculator", desc = "See how Magic Find changes a drop chance.")
    @Accordion
    val calculator: MagicFindCalculatorConfig = MagicFindCalculatorConfig()

    class AnimationsConfig {
        @Expose
        @ConfigOption(name = "Rare Drops", desc = "Animation for the best Diana, slayer and dye drops.")
        @Accordion
        val rareDrops: com.kai.config.features.general.RareDropConfig = com.kai.config.features.general.RareDropConfig()

        @Expose
        @ConfigOption(name = "Vanguard Corpse", desc = "Animation when you open a Vanguard corpse.")
        @Accordion
        val vanguardCorpse: VanguardAnimationConfig = VanguardAnimationConfig()

        @Expose
        @ConfigOption(name = "Dyes Animation", desc = "Animation when you get a dye.")
        @Accordion
        val dyeDrop: DyeDropConfig = DyeDropConfig()
    }
}
