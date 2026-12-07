package com.kai.features.diana.burrows

import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.events.world.ParticleEvent
import com.kai.features.diana.DianaApi
import com.kai.module.KaiModule
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.min

/**
 * When burrow particles show after taking out the spade. Ported from Skyblock Overhaul (Apache-2.0, by the SBO team).
 *
 * Hypixel looks at your hand every [PERIOD_NANOS] (22 server ticks). If the spade is in it, it shows the burrows in
 * range until the next look. A clock point is when the particles of a look come in on the client. Every start seen
 * right after taking out the spade sets the clock again; a later start is from walking into range.
 *
 * All burrows in range show at once, so after the first burrow particle of a spade use the rest showed too
 * ([SHOWN_SLACK_NANOS] after it to be sure). Without one, the clock says when they would have.
 *
 * The spade has to be out [LEAD_NANOS] before a clock point to be seen at its look, and the particles can come
 * [MARGIN_NANOS] late: enough for pings up to about 300 ms. Particles only come for where the server saw you, so a
 * place only counts a round trip after you were there, see [shownFrom].
 *
 * SBO also follows the server's own tick count; this mod has none, so the clock always goes by real time.
 */
@KaiModule
object BurrowParticleClock {
    /** How far around [shownFrom] every burrow showed its particles: they show up to 32 blocks away. */
    const val SHOWN_RANGE = 31.0

    /** The time between two looks at your hand, measured by SBO over 130 spade uses: 1.101 to 1.103 seconds. */
    private const val PERIOD_NANOS = 1_102_000_000L
    private const val LEAD_NANOS = 550_000_000L
    private const val MARGIN_NANOS = 300_000_000L
    private const val SHOWN_SLACK_NANOS = 200_000_000L
    private const val QUIET_NANOS = 300_000_000L

    /** How long a real time clock point is trusted, the period is only known to about a millisecond. */
    private const val TRUST_NANOS = 180_000_000_000L
    private const val OFF_CLOCK_NANOS = 80_000_000L
    private const val SAME_PLACE_SQ = 1.0
    private const val POSITIONS = 32

    private var lastParticle = 0L
    private var firstShown = 0L
    private var clockPoint = 0L
    private var offClockStart = 0L

    /** When the spade was taken out, 0 while it is not in the hand. */
    private var spadeOut = 0L

    private class Position(val time: Long, val pos: Vec3)

    private val positions = ArrayDeque<Position>(POSITIONS)

    private fun known(spadeOut: Long) = clockPoint != 0L && spadeOut - clockPoint <= TRUST_NANOS

    /** Every burrow particle in the Hub. */
    @HandleEvent
    fun onParticle(event: ParticleEvent) {
        if (!DianaApi.inHub() || !BurrowParticleFinder.isBurrowParticle(event)) return
        val now = System.nanoTime()
        val quiet = now - lastParticle > QUIET_NANOS
        lastParticle = now
        val out = spadeOut
        if (out == 0L) return
        if (firstShown < out) firstShown = now
        if (!quiet) return
        // Only a start right after taking out the spade is on the clock, a later one is from walking into range
        if (now - out > PERIOD_NANOS + LEAD_NANOS + MARGIN_NANOS) return
        if (!known(out)) {
            clockPoint = now
            offClockStart = 0L
            return
        }
        val error = offBy(now, clockPoint)
        if (abs(error) <= OFF_CLOCK_NANOS) {
            // Each start is a little early or late, the clock only follows it a quarter of the way
            clockPoint = now - error + error / 4
            offClockStart = 0L
        } else {
            val last = offClockStart
            val again = last != 0L && abs(offBy(now, last)) <= OFF_CLOCK_NANOS
            if (again) clockPoint = now
            offClockStart = if (again) 0L else now
        }
    }

    /** How far [time] is from the nearest point of a clock going through [point], from minus to plus half a period. */
    private fun offBy(time: Long, point: Long): Long =
        Math.floorMod(time - point + PERIOD_NANOS / 2, PERIOD_NANOS) - PERIOD_NANOS / 2

    /** When the clock says the particles of a spade taken out at [out] started. */
    private fun clockStart(out: Long): Long {
        // Without a clock: the point after taking out the spade can be a whole period and the lead away
        if (!known(out)) return out + PERIOD_NANOS + LEAD_NANOS
        val cycles = Math.floorDiv(out + LEAD_NANOS - clockPoint + PERIOD_NANOS - 1, PERIOD_NANOS)
        return clockPoint + cycles * PERIOD_NANOS
    }

    /** When the particles are due: the clock start (and the margin) or the first burrow particle. */
    private fun dueTime(out: Long, clockStart: Long): Long {
        val due = clockStart + MARGIN_NANOS
        return if (firstShown >= out) min(due, firstShown + SHOWN_SLACK_NANOS) else due
    }

    /**
     * Where you were a round trip ago, when the server saw you there while the particles of the held spade showed:
     * every burrow within [SHOWN_RANGE] of it has shown by now. Null when there is no such place.
     */
    fun shownFrom(): Vec3? {
        val out = spadeOut
        if (out == 0L) return null
        val clockStart = clockStart(out)
        val now = System.nanoTime()
        if (now < dueTime(out, clockStart)) return null
        // The particles started at the clock point or with the first one
        val shownSince = if (firstShown >= out) min(clockStart, firstShown) else clockStart
        for (i in positions.indices.reversed()) {
            val position = positions[i]
            if (now - position.time < LEAD_NANOS) continue
            if (position.time >= shownSince) return position.pos
            // From before the particles started: it counts if you stayed there till they did
            for (j in i + 1 until positions.size) {
                if (position.pos.distanceToSqr(positions[j].pos) > SAME_PLACE_SQ) return null
                if (positions[j].time >= shownSince) break
            }
            return position.pos
        }
        return null
    }

    @HandleEvent
    fun onTick(event: TickEvent) {
        if (!DianaApi.inHub()) return
        val player = Minecraft.getInstance().player ?: return
        val now = System.nanoTime()
        if (DianaApi.hasSpadeInHand()) {
            if (spadeOut == 0L) spadeOut = now
        } else {
            spadeOut = 0L
        }
        if (positions.size == POSITIONS) positions.removeFirst()
        positions.addLast(Position(now, player.position()))
    }

    /** A new server can have its clock somewhere else. */
    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        clockPoint = 0L
        offClockStart = 0L
        lastParticle = 0L
        firstShown = 0L
        spadeOut = 0L
        positions.clear()
    }
}
