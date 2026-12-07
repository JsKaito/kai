package com.kai.data

import com.kai.events.world.ParticleEvent
import net.minecraft.client.Minecraft
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.world.phys.Vec3

/**
 * Posts [ParticleEvent] for the particle packets of the server. The packet handler runs first on the network thread
 * and then again on the main thread; only the main thread one is posted. True when a feature hides the particles.
 */
object ParticleData {
    @JvmStatic
    fun onPacket(
        particle: ParticleOptions,
        x: Double,
        y: Double,
        z: Double,
        xDist: Float,
        yDist: Float,
        zDist: Float,
        speed: Float,
        count: Int,
    ): Boolean {
        if (!Minecraft.getInstance().isSameThread) return false
        return ParticleEvent(
            particle.type,
            Vec3(x, y, z),
            Vec3(xDist.toDouble(), yDist.toDouble(), zDist.toDouble()),
            speed,
            count,
        ).post()
    }
}
