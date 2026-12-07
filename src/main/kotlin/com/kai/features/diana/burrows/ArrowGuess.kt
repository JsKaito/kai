package com.kai.features.diana.burrows

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.world.ParticleEvent
import com.kai.features.diana.DianaApi
import com.kai.features.diana.burrows.RayMath.toArray
import com.kai.module.KaiModule
import com.kai.utils.DelayedRun
import com.kai.utils.SimpleTimeMark
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * After a burrow of a chain is dug, Hypixel draws an arrow of dust particles over it, pointing at the next burrow;
 * its color says how far (like SkyHanni's ArrowGuessBurrow). The arrow is found among the particles, and the next
 * burrow is guessed along its line inside that distance, on grass blocks.
 */
@KaiModule
object ArrowGuess {
    private val config get() = Kai.config.diana.burrows

    private const val SHAFT_LENGTH = 20
    private const val TOLERANCE = 0.12
    private const val COUNT_NEAR_TIP = 4
    private const val COUNT_NEAR_BASE = 2

    /** The Hub, where the next burrow must be. */
    private val HUB_BOUNDS = AABB(-283.0, 51.0, -208.0, 175.0, 110.0, 208.0)

    private val points = mutableSetOf<Vec3>()
    private val recentArrows = mutableMapOf<Ray, SimpleTimeMark>()
    var lastArrow = SimpleTimeMark.farPast()
        private set

    @HandleEvent
    fun onParticle(event: ParticleEvent) {
        if (!config.enabled || !config.guessFromArrow || !DianaApi.isDoingDiana()) return
        if (event.distanceToPlayer > 6) return
        if (event.type != ParticleTypes.DUST || event.count != 0 || event.speed != 1.0f) return
        // The offset of these dust particles is their color, which says how far the next burrow is
        val range = rangeOf(event.offset) ?: return

        points += event.location
        val ray = detectArrow() ?: return
        val dugBlock = ray.origin.toBlock()
        BurrowHelper.removeGuessAt(dugBlock)
        DelayedRun.runDelayed(400.milliseconds) { BurrowHelper.removeGuessAt(dugBlock) }
        lastArrow = SimpleTimeMark.now()
        val candidates = candidatesOnRay(ray, range)
        if (candidates.isEmpty()) {
            return
        }
        ChainTracker.onArrowGuess(ray.origin, candidates.map { it.center() })
        BurrowHelper.onGuess(GuessEntry(candidates))
    }

    /** Yellow: close, red: middle, black: far. */
    private fun rangeOf(offset: Vec3): IntRange? = when {
        offset.isColor(0, 128, 0) -> 0..117
        offset.isColor(255, 255, 0) -> 112..282
        offset.isColor(255, 0, 0) -> 281..600
        else -> null
    }

    private fun Vec3.isColor(r: Int, g: Int, b: Int) = x.roundToInt() == r && y.roundToInt() == g && z.roundToInt() == b

    fun clearPoints() = points.clear()

    /** The grass blocks along the arrow's line, inside [range] blocks, the ones closest to the line first. */
    private fun candidatesOnRay(ray: Ray, range: IntRange): List<BlockPos> {
        if (!HUB_BOUNDS.contains(ray.origin)) return emptyList()
        val end = RayMath.exitPoint(HUB_BOUNDS, ray) ?: return emptyList()

        // Walk along the axis that changes the least (more than a block), one block at a time
        val difference = end.subtract(ray.origin).toArray()
        val axis = difference.withIndex().filter { abs(it.value) > 0.9 }.minByOrNull { abs(it.value) }?.index ?: return emptyList()
        val origin = ray.origin.toArray()
        val direction = ray.direction.toArray()

        val candidates = mutableMapOf<BlockPos, Pair<Double, Double>>()
        for (i in 1..abs(difference[axis]).toInt()) {
            val value = origin[axis] + i * sign(direction[axis])
            val point = RayMath.pointOnRay(ray, axis, value) ?: continue
            val block = point.toBlock()
            if (!BurrowHelper.isBlockValid(block)) continue
            val distanceToRay = RayMath.distanceToRay(ray, block.center())
            val distanceFromOrigin = point.distanceTo(ray.origin)
            // Relative to how far it is, so far blocks are not favored by their larger error
            val scaled = (distanceToRay * 500000 / distanceFromOrigin * 100).roundToInt() / 100.0
            candidates[block] = scaled to distanceFromOrigin
        }
        if (candidates.isEmpty()) return emptyList()
        val best = candidates.values.minOf { it.first }
        return candidates.filterValues { it.first == best && it.second.toInt() in range }.keys.toList()
    }

    /** The arrow among the particles: 20 points in a line, with 4 points near the tip and 2 near the base. */
    private fun detectArrow(): Ray? {
        val line = findLine() ?: return null
        val count1 = pointsNear(line[1])
        val count2 = pointsNear(line[line.size - 2])
        if (setOf(count1, count2) != setOf(COUNT_NEAR_BASE, COUNT_NEAR_TIP)) return null
        val (tip, base) = if (count1 == COUNT_NEAR_TIP) line.first() to line.last() else line.last() to line.first()

        // The arrow floats 1.5 blocks over the middle of the dug block
        val start = base.subtract(0.0, 1.5, 0.0)
        val ray = Ray(start, tip.subtract(0.0, 1.5, 0.0).subtract(start).normalize())
        recentArrows.entries.removeIf { it.value.passedSince() > 18.seconds }
        if (ray in recentArrows) return null
        recentArrows[ray] = SimpleTimeMark.now()
        points.clear()

        // Only the player's own arrow: it comes right after their burrow chat message
        if (BurrowHelper.lastBurrowChat.passedSince() > 500.milliseconds) return null
        return ray
    }

    private fun pointsNear(origin: Vec3) = points.count { it != origin && it.distanceToSqr(origin) <= TOLERANCE * TOLERANCE }

    private fun findLine(): List<Vec3>? {
        for (point in points) {
            val line = mutableListOf(point)
            if (extend(line, mutableSetOf(point))) return line
        }
        return null
    }

    private fun extend(line: MutableList<Vec3>, visited: MutableSet<Vec3>): Boolean {
        if (line.size == SHAFT_LENGTH) return true
        val second = if (line.size > 1) line[1] else line[0]
        val next = points
            .filter { it !in visited && line.last().distanceTo(it) <= TOLERANCE && collinear(line.first(), second, it) }
            .minByOrNull { line.last().distanceTo(it) } ?: return false
        line += next
        visited += next
        if (extend(line, visited)) return true
        line.removeAt(line.lastIndex)
        visited -= next
        return false
    }

    private fun collinear(a: Vec3, b: Vec3, c: Vec3) = b.subtract(a).cross(c.subtract(a)).lengthSqr() < 1e-6
}
