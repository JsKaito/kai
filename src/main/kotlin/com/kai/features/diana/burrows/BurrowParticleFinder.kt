package com.kai.features.diana.burrows

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.events.world.ParticleEvent
import com.kai.features.diana.DianaApi
import com.kai.module.KaiModule
import com.kai.utils.SimpleTimeMark
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

/**
 * Finds the real burrows near the player by the particles Hypixel puts on them while the spade is held (like
 * SkyHanni's GriffinBurrowParticleFinder): enchant particles on every burrow, plus one more that says its type.
 */
@KaiModule
object BurrowParticleFinder {
    private val config get() = Kai.config.diana.burrows

    private class Burrow(val pos: BlockPos) {
        var hasEnchant = false
        var type: BurrowType? = null
        var found = false
        var lastSeen = SimpleTimeMark.now()
    }

    private val burrows = mutableMapOf<BlockPos, Burrow>()

    fun hasBurrow(pos: BlockPos) = pos in burrows

    private enum class ParticleKind(val check: ParticleEvent.() -> Boolean) {
        START({ type == ParticleTypes.ENCHANTED_HIT && count == 4 && speed == 0.01f && offset.near(0.5, 0.1, 0.5) }),
        MOB({ type == ParticleTypes.CRIT && count == 3 && speed == 0.01f && offset.near(0.5, 0.1, 0.5) }),
        TREASURE({ type == ParticleTypes.DRIPPING_LAVA && count == 2 && speed == 0.01f && offset.near(0.35, 0.1, 0.35) }),
        ENCHANT({ type == ParticleTypes.ENCHANT && count == 5 && speed == 0.05f && offset.near(0.5, 0.4, 0.5) }),
    }

    private fun Vec3.near(x: Double, y: Double, z: Double) = abs(this.x - x) < 0.01 && abs(this.y - y) < 0.01 && abs(this.z - z) < 0.01

    /** Whether the particle is one of a burrow's (also the footsteps), for [BurrowParticleClock]. */
    fun isBurrowParticle(event: ParticleEvent): Boolean =
        ParticleKind.entries.any { it.check(event) } ||
            (event.type == ParticleTypes.CRIT && event.count == 1 && event.speed == 0f && event.offset.near(0.05, 0.0, 0.05))

    @HandleEvent
    fun onParticle(event: ParticleEvent) {
        if (!config.enabled || !config.nearbyBurrows || !DianaApi.isDoingDiana()) return
        // A burrow's smoke: it was dug or is gone
        if (event.type == ParticleTypes.LARGE_SMOKE && event.speed == 0.01f && event.offset.near(0.0, 0.0, 0.0)) {
            BurrowHelper.onBurrowGone(event.location.toBlock().below())
            return
        }
        val kind = ParticleKind.entries.firstOrNull { it.check(event) } ?: return
        // The particles are on top of the burrow block
        val pos = event.location.toBlock().below()
        if (BurrowHelper.wasRecentlyRemoved(pos)) return
        val burrow = burrows.getOrPut(pos) { Burrow(pos) }
        val oldType = burrow.type
        when (kind) {
            ParticleKind.ENCHANT -> burrow.hasEnchant = true
            ParticleKind.START -> burrow.type = BurrowType.START
            ParticleKind.MOB -> burrow.type = BurrowType.MOB
            ParticleKind.TREASURE -> burrow.type = BurrowType.TREASURE
        }
        burrow.lastSeen = SimpleTimeMark.now()
        // Every burrow shows enchant particles; its type comes with another one, later maybe
        val type = burrow.type ?: BurrowType.UNKNOWN
        if (burrow.hasEnchant && (!burrow.found || type != (oldType ?: BurrowType.UNKNOWN))) {
            burrow.found = true
            BurrowHelper.onBurrowDetected(pos, type)
        }
    }

    @HandleEvent
    fun onTick(event: TickEvent) {
        if (!BurrowHelper.particlesShouldBeVisible()) return
        burrows.values.removeIf { it.lastSeen.passedSince() > 500.milliseconds }
    }

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) = reset()

    fun remove(pos: BlockPos) {
        burrows.remove(pos)
    }

    fun reset() = burrows.clear()
}
