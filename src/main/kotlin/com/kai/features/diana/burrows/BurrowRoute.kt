package com.kai.features.diana.burrows

import com.kai.Kai
import net.minecraft.world.phys.Vec3
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Picks the guess or burrow to go to next, after the Skyblock Overhaul mod's BurrowRoute (Apache-2.0,
 * https://github.com/SkyblockOverhaul/SBO). Without the options it is the nearest one.
 *
 * Group Nearby Burrows: the nearest one if it is within [NEAREST_DISTANCE] blocks. Otherwise, of every order of the
 * next [LOOK_AHEAD] stops, the one that gets to them soonest added up, so burrows close together come before a single
 * one only a little nearer. Each trip is flown or warped, whichever is faster. A burrow that has waited long counts
 * more. The nearest one stays the pick unless another is [SWITCH_GAIN] better, so the line doesn't jump.
 *
 * Chain Ends Last: a chain end comes after the burrows around it if that adds at most [END_LAST_EXTRA] blocks.
 */
object BurrowRoute {
    private val config get() = Kai.config.diana.burrows

    private const val MAX_STOPS = 10
    private const val NEAREST_DISTANCE = 130.0
    private const val LOOK_AHEAD = 4

    /** A warp takes as long as flying this many blocks, and its landing to the burrow [WARP_LANDING] as long per block. */
    private const val WARP_BLOCKS = 100.0
    private const val WARP_LANDING = 0.64
    private const val WAIT_FREE_SECONDS = 60.0
    private const val WAIT_DOUBLE_SECONDS = 180.0
    private const val SWITCH_GAIN = 0.1
    private const val END_DISTANCE = 100.0
    private const val MAX_BEFORE_END = 5
    private const val END_LAST_EXTRA = 30.0

    /** A guess or burrow this close to one seen before is the same one, a guess moves as it gets better. */
    private const val SAME_DISTANCE = 8.0
    private const val CACHE_NANOS = 500_000_000L

    private class Seen(var pos: Vec3, val since: Long)

    private class Target(val entry: GuessEntry) {
        val pos: Vec3 = entry.current.center()
    }

    private val seen = mutableListOf<Seen>()
    private val cache = HashMap<String, GuessEntry>()
    private var cacheTime = 0L
    private var heldEnd: Vec3? = null

    fun first(from: Vec3, entries: List<GuessEntry>): GuessEntry? {
        if (entries.size <= 1) return entries.firstOrNull()
        if (!config.groupNearbyBurrows && !config.chainEndsLast) return entries.minBy { flat(from, it.current.center()) }
        val targets = entries.map(::Target)
        val now = System.nanoTime()
        if (now - cacheTime > CACHE_NANOS) {
            cache.clear()
            cacheTime = now
            updateSeen(targets, now)
        }
        val key = "${from.x.toInt()},${from.z.toInt()};" + targets.joinToString(";") { "${it.pos.x.toInt()},${it.pos.z.toInt()}" }
        cache[key]?.takeIf { it in entries }?.let { return it }
        val nearestOrGroup = if (config.groupNearbyBurrows) bestFirst(from, targets, now) else targets.minBy { flat(from, it.pos) }
        val pick = if (config.chainEndsLast) endLast(from, nearestOrGroup, targets) else nearestOrGroup
        cache[key] = pick.entry
        return pick.entry
    }

    private fun isEnd(target: Target) = ChainTracker.isChainEnd(target.pos, target.entry.type != BurrowType.UNKNOWN)

    private fun endLast(from: Vec3, pick: Target, targets: List<Target>): Target {
        if (!isEnd(pick)) return pick
        val around = targets.filter { it !== pick && flat(it.pos, pick.pos) <= END_DISTANCE && !isEnd(it) }
        if (around.isEmpty() || around.size > MAX_BEFORE_END) return pick

        val endFirst = flat(from, pick.pos) + shortest(pick.pos, around, null)
        val first = around.minBy { flat(from, it.pos) + shortest(it.pos, around - it, pick.pos) }
        val extra = flat(from, first.pos) + shortest(first.pos, around - first, pick.pos) - endFirst
        val allowed = if (heldEnd == pick.pos) END_LAST_EXTRA * 2 else END_LAST_EXTRA
        if (extra > allowed) {
            if (heldEnd == pick.pos) heldEnd = null
            return pick
        }
        heldEnd = pick.pos
        return first
    }

    /** The shortest way from [from] through all of [stops], then to [to] if given. */
    private fun shortest(from: Vec3, stops: List<Target>, to: Vec3?): Double {
        if (stops.isEmpty()) return to?.let { flat(from, it) } ?: 0.0
        return stops.minOf { flat(from, it.pos) + shortest(it.pos, stops - it, to) }
    }

    private fun bestFirst(from: Vec3, targets: List<Target>, now: Long): Target {
        val byDistance = targets.sortedBy { flat(from, it.pos) }
        if (flat(from, byDistance[0].pos) <= NEAREST_DISTANCE) return byDistance[0]
        val stops = byDistance.take(MAX_STOPS)
        val n = stops.size

        val weight = DoubleArray(n) { 1 + max(0.0, waited(stops[it].pos, now) - WAIT_FREE_SECONDS) / WAIT_DOUBLE_SECONDS }
        val depthLimit = minOf(n, LOOK_AHEAD)
        val start = DoubleArray(n) { trip(from, stops[it].pos) }
        val legs = Array(n) { i -> DoubleArray(n) { j -> if (i == j) 0.0 else trip(stops[i].pos, stops[j].pos) } }

        // The best cost of the orders starting at each stop
        val bestFrom = DoubleArray(n) { Double.MAX_VALUE }
        val used = BooleanArray(n)

        fun search(depth: Int, last: Int, travelled: Double, cost: Double, first: Int) {
            if (cost >= bestFrom[first]) return
            if (depth == depthLimit) {
                bestFrom[first] = cost
                return
            }
            for (i in 0 until n) {
                if (used[i]) continue
                val arrival = travelled + legs[last][i]
                used[i] = true
                search(depth + 1, i, arrival, cost + weight[i] * arrival, first)
                used[i] = false
            }
        }
        for (i in 0 until n) {
            used[i] = true
            search(1, i, start[i], weight[i] * start[i], i)
            used[i] = false
        }
        val best = bestFrom.indices.minBy { bestFrom[it] }
        return if (bestFrom[best] < bestFrom[0] * (1 - SWITCH_GAIN)) stops[best] else stops[0]
    }

    /** How long it takes to get from [from] to [to], in blocks flown, flying or warping. */
    private fun trip(from: Vec3, to: Vec3): Double {
        val fly = flat(from, to)
        val warp = BurrowWarpHelper.allowedWarps().minOfOrNull { (pos, extra) -> WARP_BLOCKS + (flat(pos, to) + extra) * WARP_LANDING } ?: fly
        return minOf(fly, warp)
    }

    private fun flat(a: Vec3, b: Vec3): Double {
        val dx = a.x - b.x
        val dz = a.z - b.z
        return sqrt(dx * dx + dz * dz)
    }

    private fun updateSeen(targets: List<Target>, now: Long) {
        val kept = targets.map { target ->
            seen.firstOrNull { flat(it.pos, target.pos) <= SAME_DISTANCE }?.also { it.pos = target.pos } ?: Seen(target.pos, now)
        }
        seen.clear()
        seen.addAll(kept.distinct())
    }

    private fun waited(pos: Vec3, now: Long): Double {
        val since = seen.firstOrNull { flat(it.pos, pos) <= SAME_DISTANCE }?.since ?: now
        return (now - since) / 1e9
    }
}
