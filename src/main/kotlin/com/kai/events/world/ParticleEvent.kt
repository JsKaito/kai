package com.kai.events.world

import com.kai.api.event.CancellableKaiEvent
import net.minecraft.core.particles.ParticleType
import net.minecraft.world.phys.Vec3

/**
 * A particle the server spawned. [offset] is the spread of the particles (for some, like Hypixel's colored dust,
 * it carries the color instead), [speed] their maximum speed and [count] how many. Cancelling it hides them.
 */
class ParticleEvent(
    val type: ParticleType<*>,
    val location: Vec3,
    val offset: Vec3,
    val speed: Float,
    val count: Int,
) : CancellableKaiEvent() {
    val distanceToPlayer: Double by lazy {
        net.minecraft.client.Minecraft.getInstance().player?.position()?.distanceTo(location) ?: Double.MAX_VALUE
    }
}
