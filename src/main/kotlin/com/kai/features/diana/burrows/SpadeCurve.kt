package com.kai.features.diana.burrows

import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The spade's dripping lava trail is a cubic Bézier curve (found by the Skyblock Overhaul mod, Apache-2.0,
 * https://github.com/SkyblockOverhaul/SBO, whose SpadeCurve this follows):
 * - P0 is the first particle, 1 block out from the eyes along the look
 * - P1 is P0 + 4 * look + 3 blocks up
 * - P2 is P3 + 3 blocks up
 * - P3 is the top center of the burrow
 *
 * Particle i is at t = i / n, where n is the curve's length / [STEP_LENGTH]. The burrow is the only unknown, and from
 * the second particle on a block either fits the particles or it doesn't, so the guess is exact.
 *
 * @param p0 The first particle.
 * @param look The look the server used.
 */
internal class SpadeCurve(private val p0: Vec3, look: Vec3) {
    private val p1x = p0.x + look.x * 4.0
    private val p1y = p0.y + look.y * 4.0 + 3.0
    private val p1z = p0.z + look.z * 4.0

    // Each piece of the length is (pieceX, pieceY, pieceZ) + pieceEnd * P3
    private val pieceX = DoubleArray(PIECES)
    private val pieceY = DoubleArray(PIECES)
    private val pieceZ = DoubleArray(PIECES)
    private val pieceEnd = DoubleArray(PIECES)

    init {
        val last = DoubleArray(4)
        val point = DoubleArray(4)
        for (i in 0..PIECES) {
            weigh(i * PIECE_T, point)
            if (i > 0) {
                pieceX[i - 1] = point[0] - last[0]
                pieceY[i - 1] = point[1] - last[1]
                pieceZ[i - 1] = point[2] - last[2]
                pieceEnd[i - 1] = point[3] - last[3]
            }
            point.copyInto(last)
        }
    }

    /**
     * The block that fits the particles best, with its error. A block [canHold] accepts is used unless only another
     * one fits within [MAX_ERROR].
     * @param points The particles, from the first on, at least 2.
     */
    fun solve(points: List<Vec3>, canHold: (BlockPos) -> Boolean): Pair<BlockPos, Double>? {
        var best: Pair<BlockPos, Double>? = null
        var bestOfAny: Pair<BlockPos, Double>? = null
        for (end in ends(points)) {
            val cx = floor(end.x).toInt()
            val cy = (end.y - 1).roundToInt()
            val cz = floor(end.z).toInt()
            for (dx in -PICK_SIDE..PICK_SIDE) for (dz in -PICK_SIDE..PICK_SIDE) for (dy in -PICK_UP..PICK_UP) {
                val block = BlockPos(cx + dx, cy + dy, cz + dz)
                val error = error(points, block)
                if (bestOfAny == null || error < bestOfAny.second) bestOfAny = block to error
                if ((best == null || error < best.second) && canHold(block)) best = block to error
            }
        }
        if (best != null && best.second <= MAX_ERROR) return best
        return if (bestOfAny != null && bestOfAny.second <= MAX_ERROR) bestOfAny else best
    }

    /** Whether the particles are on the curve with the burrow on [block]. */
    fun fits(points: List<Vec3>, block: BlockPos) = error(points, block) <= MAX_ERROR

    /** How far the particle farthest off the curve is from it, with the burrow on [block]. */
    private fun error(points: List<Vec3>, block: BlockPos): Double {
        val x = block.x + 0.5
        val y = block.y + 1.0
        val z = block.z + 0.5
        val n = stepCount(x, y, z)
        if (n < points.size - 1) return Double.MAX_VALUE
        var worst = 0.0
        val point = DoubleArray(4)
        for (i in 1 until points.size) {
            weigh(i / n, point)
            val dx = point[0] + point[3] * x - points[i].x
            val dy = point[1] + point[3] * y - points[i].y
            val dz = point[2] + point[3] * z - points[i].z
            worst = max(worst, dx * dx + dy * dy + dz * dz)
        }
        return sqrt(worst)
    }

    /**
     * The places the curve can end. For a given step count the end is linear in the particles, so it is solved for
     * every step count and kept where the curve to that end comes closest to having that step count.
     */
    private fun ends(points: List<Vec3>): List<Vec3> {
        val ends = ArrayList<Vec3>()
        val point = DoubleArray(4)
        var end = Vec3.ZERO
        var off = Double.MAX_VALUE
        var offBefore = Double.MAX_VALUE
        val first = ceil((max(N_MIN, points.size - 1.0) - N_MIN) / N_STEP).toInt()
        for (k in first until N_COUNT) {
            val n = N_MIN + k * N_STEP
            var x = 0.0
            var y = 0.0
            var z = 0.0
            var weight = 0.0
            for (i in 1 until points.size) {
                weigh(i / n, point)
                x += point[3] * (points[i].x - point[0])
                y += point[3] * (points[i].y - point[1])
                z += point[3] * (points[i].z - point[2])
                weight += point[3] * point[3]
            }
            x /= weight
            y /= weight
            z /= weight
            val offNow = abs(stepCount(x, y, z) - n)
            if (off < N_SLACK && off <= offBefore && off <= offNow) ends.add(end)
            offBefore = off
            off = offNow
            if (off < N_SLACK) end = Vec3(x, y, z)
        }
        if (off < N_SLACK && off <= offBefore) ends.add(end)
        return ends
    }

    /** The step count of the curve ending at (x, y, z). */
    private fun stepCount(x: Double, y: Double, z: Double): Double {
        var length = 0.0
        for (i in 0 until PIECES) {
            val dx = pieceX[i] + pieceEnd[i] * x
            val dy = pieceY[i] + pieceEnd[i] * y
            val dz = pieceZ[i] + pieceEnd[i] * z
            length += sqrt(dx * dx + dy * dy + dz * dz)
        }
        return length / STEP_LENGTH
    }

    /** The curve's point at [t] is the first three values put in [point] + the fourth * P3. */
    private fun weigh(t: Double, point: DoubleArray) {
        val u = 1 - t
        val a = u * u * u
        val b = 3 * u * u * t
        val c = 3 * u * t * t
        point[0] = a * p0.x + b * p1x
        point[1] = a * p0.y + b * p1y + 3 * c
        point[2] = a * p0.z + b * p1z
        point[3] = c + t * t * t
    }

    companion object {
        /** The particles are off by the rounding to floats. */
        const val MAX_ERROR = 0.0001

        private const val STEP_LENGTH = 1.8875
        private const val PIECES = 19
        private const val PIECE_T = 0.05
        private const val PICK_SIDE = 3
        private const val PICK_UP = 2

        // The step counts tried for the curve: N_MIN, N_MIN + N_STEP, ... up to 260
        private const val N_MIN = 1.0
        private const val N_STEP = 0.02
        private const val N_COUNT = 12951

        /** How far the step count of an end may be off the one it was solved for. */
        private const val N_SLACK = 0.1
    }
}
