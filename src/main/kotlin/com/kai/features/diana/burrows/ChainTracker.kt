package com.kai.features.diana.burrows

import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.module.KaiModule
import net.minecraft.world.phys.Vec3
import java.util.concurrent.TimeUnit

/**
 * Which step of its chain each guess and burrow is, out of the chain's total from the dig message, after the Skyblock
 * Overhaul mod's ChainTracker (Apache-2.0, https://github.com/SkyblockOverhaul/SBO). Used to know which burrow ends a
 * chain, for [BurrowRoute].
 *
 * Digging step k of a chain shows an arrow at step k + 1 of the same chain, and the spade points at it until the next
 * dig. So an arrow guess is step k + 1 of the dig it starts from, and a spade guess made before the next dig too.
 * Several chains can run at once: a dig is matched to its chain by the step it dug and its block. A chain's steps are
 * dropped when it moves on (the ones not dug were wrong guesses), when nothing is left near them, and after 30 minutes.
 */
@KaiModule
object ChainTracker {
    private const val MATCH_DISTANCE = 10.0

    /** The arrow shows up at the dug burrow. */
    private const val ARROW_ORIGIN_DISTANCE = 8.0
    private val LINK_NANOS = TimeUnit.SECONDS.toNanos(5)
    private val EXPIRE_NANOS = TimeUnit.MINUTES.toNanos(30)
    private const val PRUNE_TICKS = 20

    class Step(val positions: List<Vec3>, val step: Int, val max: Int, val chain: Int, val time: Long) {
        val isChainEnd: Boolean get() = step == max

        fun distanceTo(pos: Vec3): Double = positions.minOf { it.distanceTo(pos) }
    }

    private val steps = mutableListOf<Step>()

    private class Dig(val pos: Vec3, val step: Int, val max: Int, val chain: Int, val time: Long)

    /** Recent digs whose arrow did not show yet. */
    private val digsWaitingForArrow = mutableListOf<Dig>()
    private var lastDigStep = 0
    private var lastDigMax = 0
    private var lastDigChain = 0
    private var nextChain = 0

    /** The step added for the current spade use, replaced while its guess moves. */
    private var spadeStep: Step? = null
    private var ticks = 0

    /** Called when a burrow is dug, with its step in the chain, the chain's total and the block dug. */
    fun onBurrowDug(current: Int, max: Int, pos: Vec3?) {
        val now = System.nanoTime()
        val dug = if (current > 1 && pos != null) {
            steps.asSequence().filter { it.step == current && it.max == max }.minByOrNull { it.distanceTo(pos) }
        } else {
            null
        }
        // A chain's first burrow starts a new one, as does a dig whose step was not tracked
        val chain = dug?.chain ?: nextChain++
        // The chain moved on or finished: its other steps were wrong guesses
        steps.removeAll { it.chain == chain }
        lastDigStep = current
        lastDigMax = max
        lastDigChain = chain
        spadeStep = null
        digsWaitingForArrow.removeAll { now - it.time > LINK_NANOS }
        if (pos != null && current < max) digsWaitingForArrow.add(Dig(pos, current, max, chain, now))
    }

    /** Called when an arrow guess is made, from [origin] (the dug burrow) with its [candidates], the best first. */
    fun onArrowGuess(origin: Vec3, candidates: List<Vec3>) {
        if (candidates.isEmpty()) return
        val now = System.nanoTime()
        digsWaitingForArrow.removeAll { now - it.time > LINK_NANOS }
        val dig = digsWaitingForArrow.asSequence()
            .filter { it.pos.distanceTo(origin) <= ARROW_ORIGIN_DISTANCE }
            .minByOrNull { it.pos.distanceTo(origin) } ?: return
        digsWaitingForArrow.remove(dig)
        // A spade guess for the same burrow made before the arrow showed is replaced
        spadeStep?.takeIf { s -> candidates.any { it.distanceTo(s.positions[0]) <= MATCH_DISTANCE } }?.let {
            steps.remove(it)
            spadeStep = null
        }
        add(candidates, dig.step + 1, dig.max, dig.chain)
    }

    /** Called every time the spade guess changes. */
    fun onSpadeGuess(pos: Vec3) {
        // Only after a dig that did not finish its chain does the spade point at that chain's next burrow
        if (lastDigStep == 0 || lastDigStep >= lastDigMax) return
        spadeStep?.let { steps.remove(it) }
        spadeStep = null
        if (nearest(pos) != null) return
        spadeStep = add(listOf(pos), lastDigStep + 1, lastDigMax, lastDigChain)
    }

    /** After a lobby swap the spade points at the nearest burrow, not at the last chain's next step. */
    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        lastDigStep = 0
        spadeStep = null
    }

    @HandleEvent
    fun onTick(event: TickEvent) {
        if (steps.isEmpty() || ++ticks % PRUNE_TICKS != 0) return
        val now = System.nanoTime()
        val positions = BurrowHelper.shownPositions()
        steps.removeAll { step -> now - step.time > EXPIRE_NANOS || positions.none { step.distanceTo(it) <= MATCH_DISTANCE } }
        val currentSpadeStep = spadeStep
        if (currentSpadeStep != null && currentSpadeStep !in steps) spadeStep = null
    }

    /**
     * Whether the guess or burrow at [pos] is the end of its chain. Burrows are often close together, so of the real
     * ones ([isBurrow]) only the one closest to the chain end step is it.
     */
    fun isChainEnd(pos: Vec3, isBurrow: Boolean): Boolean {
        val step = nearest(pos)?.takeIf { it.isChainEnd } ?: return false
        if (!isBurrow) return true
        val distance = step.distanceTo(pos)
        return BurrowHelper.burrowPositions().none { step.distanceTo(it) < distance }
    }

    fun clear() {
        steps.clear()
        lastDigStep = 0
        lastDigMax = 0
        spadeStep = null
        digsWaitingForArrow.clear()
    }

    private fun add(positions: List<Vec3>, stepNumber: Int, max: Int, chain: Int): Step {
        val step = Step(positions, stepNumber, max, chain, System.nanoTime())
        steps.add(step)
        return step
    }

    private fun nearest(pos: Vec3): Step? {
        var best: Step? = null
        var bestDistance = MATCH_DISTANCE
        for (step in steps) {
            for (p in step.positions) {
                val distance = p.distanceTo(pos)
                if (distance <= bestDistance) {
                    bestDistance = distance
                    best = step
                }
            }
        }
        return best
    }
}
