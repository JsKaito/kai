package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.world.ParticleEvent
import com.kai.module.KaiModule
import net.minecraft.core.particles.ParticleTypes

/**
 * Hides the explosions of Wither Impact (Hyperion, Astraea, Scylla, Valkyrie). SkyHanni's particle hiders have no
 * option for them. The ability's explosion is a big explosion particle the server sends where the player lands; on
 * SkyBlock nothing else sends those, so all of them are hidden, from your own blade and from other players'.
 */
@KaiModule
object HideHyperionExplosions {
    private val explosions = setOf(ParticleTypes.EXPLOSION, ParticleTypes.EXPLOSION_EMITTER)

    @HandleEvent(onlyOnSkyblock = true)
    fun onParticle(event: ParticleEvent) {
        if (!Kai.config.qol.visual.hideHyperionExplosions) return
        if (event.type in explosions) event.cancel()
    }
}
