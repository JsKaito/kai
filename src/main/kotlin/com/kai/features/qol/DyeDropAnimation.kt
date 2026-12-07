package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.skyblock.ItemAddEvent
import com.kai.module.KaiModule
import com.kai.ui.anim.DropAnimation
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.removeColor
import com.kai.utils.compat.McCompat

/**
 * Every dye you get flies at the screen (see [DropAnimation]), wherever it comes from: drops of any kind, visitors,
 * brewing and so on. Left out: the animated dyes, which are only bought with gems, and anything that arrives while
 * a menu is open (shops, the Auction House, chests), because that is a purchase or a move, not a drop.
 */
@KaiModule
object DyeDropAnimation {
    private val config get() = Kai.config.rngAnimations.animations.dyeDrop

    /** The animated dyes, sold for 375 gems (Fire Sale and Taylor). */
    private val GEM_DYES = setOf(
        "AURORA", "BEACH", "BLACK_ICE", "BLACK_OPAL", "CHARCOAL", "DUSK", "FOREST", "FROG", "HELLEBORE", "JERRY",
        "KINGFISHER", "LAVA", "LUCKY", "MARINE", "OASIS", "OCEAN", "PASTEL_SKY", "PORTAL", "RED_TULIP", "ROSE",
        "SLUDGE", "SNOWFLAKE", "SPOOKY", "SPIRIT", "SUNFLOWER", "SUNSET", "WARDEN",
    )

    @HandleEvent
    fun onItemAdd(event: ItemAddEvent) {
        if (!config.enabled || !SkyBlockUtils.inSkyBlock) return
        if (event.source != ItemAddEvent.Source.INVENTORY) return
        val dye = event.id.removePrefix("DYE_")
        if (dye == event.id || dye in GEM_DYES) return
        if (McCompat.currentScreen() != null) return
        val name = event.name.removeColor().trim().ifEmpty { dye.lowercase().split('_').joinToString(" ") { it.replaceFirstChar(Char::uppercase) } }
        DropAnimation.showRare(event.id, "§6§l$name")
    }
}
