package com.kai.config.features.debug

import com.google.gson.annotations.Expose
import com.kai.features.diana.RareDropAnimation
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Tools to try features out without waiting for them to happen in game. */
class DebugConfig {
    /** The headers Hypixel gives drops, by how rare they are. */
    enum class DropTier(val header: String) {
        RARE("§6§lRARE DROP!"),
        VERY_RARE("§9§lVERY RARE DROP!"),
        CRAZY_RARE("§d§lCRAZY RARE DROP!"),
        INSANE("§c§lINSANE DROP!"),
        PRAY_TO_RNGESUS("§5§lPRAY TO RNGESUS DROP!"),
        RNGESUS_INCARNATE("§c§lRNGESUS INCARNATE DROP!"),
        ;

        override fun toString() = header.replace(Regex("§."), "")
    }

    @Expose
    @ConfigOption(name = "Drop Tier", desc = "The header the simulated drops below show. Real drops show the one of their drop message.")
    @ConfigEditorDropdown
    var dropTier: DropTier = DropTier.CRAZY_RARE

    @Expose
    @ConfigOption(name = "Diana Drop", desc = "The drop the button below plays the animation of.")
    @ConfigEditorDropdown
    var dianaDrop: RareDropAnimation.Drop = RareDropAnimation.Drop.CHIMERA

    @ConfigOption(name = "Simulate Diana Drop", desc = "Play the rare drop animation of the drop chosen above.")
    @ConfigEditorButton(buttonText = "Play")
    val simulateDianaDrop: Runnable = Runnable {
        // Closing the config first, so the animation is seen over the game
        com.kai.utils.compat.McCompat.setScreen(null)
        com.kai.ui.anim.DropReveal.setNextTier(dropTier.header)
        RareDropAnimation.play(dianaDrop)
    }

    @Expose
    @ConfigOption(name = "Slayer Drop", desc = "The drop the button below plays the animation of.")
    @ConfigEditorDropdown
    var slayerDrop: com.kai.features.slayer.SlayerProfitTracker.RareDrop =
        com.kai.features.slayer.SlayerProfitTracker.RareDrop.PRIMORDIAL_EYE

    @ConfigOption(name = "Simulate Slayer Drop", desc = "Play the rare drop animation of the slayer drop chosen above.")
    @ConfigEditorButton(buttonText = "Play")
    val simulateSlayerDrop: Runnable = Runnable {
        com.kai.utils.compat.McCompat.setScreen(null)
        com.kai.ui.anim.DropReveal.setNextTier(dropTier.header)
        com.kai.features.slayer.SlayerProfitTracker.playRareDrop(slayerDrop)
    }
}
