package com.kai.data

import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.module.KaiModule
import com.kai.utils.SimpleTimeMark
import net.minecraft.client.Minecraft
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket
import kotlin.time.Duration.Companion.seconds

/**
 * The server's TPS and the player's ping, like SkyHanni's /shtps and /shping.
 * - TPS: Hypixel sends a ping packet every server tick; 1000 / the average ms between them, over the last 100.
 * - Ping: a ping request is sent and timed until the server answers.
 * The packet handlers run first on the network thread and then again on the main thread, so repeats are ignored.
 */
@KaiModule
object ServerStats {
    private val tickGaps = ArrayDeque<Double>()
    private var lastTickNs = 0L
    private var lastTickId = Int.MIN_VALUE
    private var lastWorldChange = SimpleTimeMark.now()

    private val pendingPings = mutableMapOf<Long, (Long) -> Unit>()

    @JvmStatic
    fun onServerTick(id: Int) {
        synchronized(this) {
            if (id == lastTickId) return
            lastTickId = id
            val now = System.nanoTime()
            if (lastTickNs != 0L) {
                tickGaps.addLast((now - lastTickNs) / 1_000_000.0)
                if (tickGaps.size > 100) tickGaps.removeFirst()
            }
            lastTickNs = now
        }
    }

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        synchronized(this) {
            tickGaps.clear()
            lastTickNs = 0L
            lastWorldChange = SimpleTimeMark.now()
        }
    }

    /** Seconds until the TPS is known after joining a server (0 when ready). */
    fun secondsUntilTpsReady(): Long = (WORLD_SWITCH_DELAY - lastWorldChange.passedSince()).inWholeSeconds.coerceAtLeast(0) + 1

    /** The TPS, or null right after a world change while it is still being measured. */
    fun tps(): Double? {
        synchronized(this) {
            if (lastWorldChange.passedSince() < WORLD_SWITCH_DELAY || tickGaps.isEmpty()) return null
            if ((System.nanoTime() - lastTickNs) > 1_000_000_000L) return 0.0
            return (1000.0 / tickGaps.average()).coerceIn(0.0, 20.0)
        }
    }

    /** Measures the ping and gives it in ms to [callback] on the main thread. */
    fun measurePing(callback: (Long) -> Unit) {
        val connection = Minecraft.getInstance().player?.connection ?: return
        val time = System.currentTimeMillis()
        synchronized(this) { pendingPings[time] = callback }
        connection.send(ServerboundPingRequestPacket(time))
    }

    @JvmStatic
    fun onPong(time: Long) {
        val callback = synchronized(this) { pendingPings.remove(time) } ?: return
        val ping = System.currentTimeMillis() - time
        Minecraft.getInstance().execute { callback(ping) }
    }

    private val WORLD_SWITCH_DELAY = 5.seconds
}
