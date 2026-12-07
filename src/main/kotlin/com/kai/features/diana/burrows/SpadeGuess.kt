package com.kai.features.diana.burrows

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.events.world.ParticleEvent
import com.kai.features.diana.DianaApi
import com.kai.module.KaiModule
import com.kai.utils.SimpleTimeMark
import net.fabricmc.fabric.api.event.player.UseItemCallback
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.world.InteractionResult
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Right clicking the Diana spade shoots a trail of lava particles towards the nearest burrow. The trail is a known
 * curve ([SpadeCurve], found by the Skyblock Overhaul mod) whose end is the burrow: from the 2nd particle on, the
 * block that fits it is the burrow, exactly. With a trail of 10+ particles that fits no block, a curve fit of the
 * particles ([ParticlePathFitter]) is the fallback.
 */
@KaiModule
object SpadeGuess {
    private val config get() = Kai.config.diana.burrows

    private val fitter = ParticlePathFitter(3)
    private val particles = mutableListOf<Vec3>()
    private var lastSpadeUse = SimpleTimeMark.farPast()
    private var lastLavaParticle = SimpleTimeMark.farPast()
    private var lastParticle = SimpleTimeMark.farPast()
    private var lastGuess: GuessEntry? = null

    /** The looks the server may have used: when the spade was used and the one sent the tick before. */
    private var throwLooks = emptyList<Vec3>()
    private var sentLook: Vec3? = null
    private var throwEye: Vec3? = null
    private var curve: SpadeCurve? = null
    private var guessFits = false

    /** The ticks each spade guess was within range of where the burrow particles showed. */
    private val ticksInParticleRange = HashMap<GuessEntry, Int>()

    init {
        UseItemCallback.EVENT.register { player, _, _ ->
            if (player.level().isClientSide) onSpadeUse()
            InteractionResult.PASS
        }
    }

    @HandleEvent
    fun onTick(event: TickEvent) {
        sentLook = Minecraft.getInstance().player?.let { lookOf(it.yRot, it.xRot) }
        removeGuessesWithoutParticles()
        restoreTitle()
    }

    /**
     * A spade guess within [BurrowParticleClock.SHOWN_RANGE] of where the burrow particles showed, that still has no
     * burrow found at it after [NO_PARTICLE_TICKS] ticks, is wrong (a burrow there would show its particles). A burrow
     * found at a guess replaces it. Like SBO, only with nearby burrow detection on.
     */
    private fun removeGuessesWithoutParticles() {
        val spadeGuesses = BurrowHelper.spadeGuesses()
        val shownFrom = if (spadeGuesses.isEmpty() || !isEnabled() || !config.nearbyBurrows) null else BurrowParticleClock.shownFrom()
        if (shownFrom == null) {
            ticksInParticleRange.clear()
            return
        }
        ticksInParticleRange.keys.retainAll(spadeGuesses.toSet())
        var removed = false
        for (guess in spadeGuesses) {
            if (guess.current.center().distanceTo(shownFrom) > BurrowParticleClock.SHOWN_RANGE) {
                ticksInParticleRange.remove(guess)
                continue
            }
            val ticks = (ticksInParticleRange[guess] ?: 0) + 1
            ticksInParticleRange[guess] = ticks
            if (ticks >= NO_PARTICLE_TICKS) {
                ticksInParticleRange.remove(guess)
                BurrowHelper.removeGuess(guess)
                removed = true
            }
        }
        if (removed) BurrowHelper.update()
    }

    private fun onSpadeUse() {
        if (!isEnabled() || !DianaApi.hasSpadeInHand()) return
        // A click while the trail is still coming would cut it: keep the trail going
        if (lastLavaParticle.passedSince() < 200.milliseconds) return
        // A second click before the first trail started shows the first trail
        if (particles.isEmpty() && lastSpadeUse.passedSince() < 300.milliseconds) return
        val player = Minecraft.getInstance().player ?: return
        fitter.reset()
        particles.clear()
        lastGuess = null
        guessFits = false
        curve = null
        throwLooks = listOfNotNull(lookOf(player.yRot, player.xRot), sentLook)
        throwEye = player.eyePosition
        lastSpadeUse = SimpleTimeMark.now()
        // A title to use the spade goes away with the use, and comes back if the use gets no answer
        BurrowHelper.pendingUseSpade?.let { titleBeforeUse = it }
        BurrowHelper.pendingUseSpade = null
    }

    /** The Use Spade title the last spade use took away, till it is answered. */
    private var titleBeforeUse: String? = null

    /** Whether a particle came back for the last spade use: none does when it failed (like without mana). */
    val spadeAnswered: Boolean get() = lastLavaParticle.toMillis() > lastSpadeUse.toMillis()

    /** Shows the Use Spade title again after a failed spade use. An answer that still comes later takes it away. */
    private fun restoreTitle() {
        val title = titleBeforeUse ?: return
        val sinceUse = lastSpadeUse.passedSince()
        if (spadeAnswered) {
            if (sinceUse > 1.seconds && BurrowHelper.pendingUseSpade == title) BurrowHelper.pendingUseSpade = null
            titleBeforeUse = null
        } else if (sinceUse > 3.seconds) {
            titleBeforeUse = null
        } else if (sinceUse > 1.seconds && BurrowHelper.pendingUseSpade == null) {
            BurrowHelper.pendingUseSpade = title
        }
    }

    @HandleEvent
    fun onParticle(event: ParticleEvent) {
        if (!isEnabled()) return
        if (event.type != ParticleTypes.DRIPPING_LAVA || event.count != 2 || event.speed != -0.5f) return
        lastLavaParticle = SimpleTimeMark.now()
        if (lastSpadeUse.passedSince() > 3.seconds) return
        val location = event.location
        if (particles.isNotEmpty()) {
            val distance = particles.last().distanceTo(location)
            // Particles come every 0.1 s: a much later one is from another spade use
            if (distance > 3 || distance == 0.0 || lastParticle.passedSince() > 300.milliseconds) return
        }
        particles += location
        lastParticle = SimpleTimeMark.now()
        fitter.tryAdd(location, maxDistanceToLast = 3.0)
        if (particles.size < 2) return

        val block = when {
            particles.size < FULL_TRAIL -> curveGuess()
            lastGuess == null || !guessFits -> curveGuess() ?: fitGuess()
            else -> null
        } ?: return
        moveGuess(block)
    }

    /** The block that fits the curve, from the first 2+ particles. */
    private fun curveGuess(): BlockPos? {
        val known = curve
        val old = lastGuess?.current
        if (known != null && old != null && known.fits(particles, old)) return old

        var best: Pair<BlockPos, Double>? = null
        val curves = if (known != null && guessFits) listOf(known) else looks().map { SpadeCurve(particles[0], it) }
        for (tried in curves) {
            val guess = tried.solve(particles, ::canHold) ?: continue
            if (best != null && best.second <= guess.second) continue
            best = guess
            curve = tried
        }
        guessFits = best != null && best.second <= SpadeCurve.MAX_ERROR
        return best?.first
    }

    /** A curve fit of a full trail, when no block fits the known curve. */
    private fun fitGuess(): BlockPos? {
        val end = fitter.solve() ?: return null
        val block = end.subtract(0.0, 0.5, 0.0).toBlock()
        return block
    }

    /** The first particle tells the look; otherwise the looks from when the spade was used. */
    private fun looks(): List<Vec3> {
        val first = particles[0]
        val eye = throwEye
        if (eye != null && abs(first.distanceTo(eye) - 1.0) < EYE_ERROR) return listOf(first.subtract(eye).normalize())
        return throwLooks
    }

    private fun lookOf(yaw: Float, pitch: Float): Vec3 {
        val y = Math.toRadians(yaw.toDouble())
        val p = Math.toRadians(pitch.toDouble())
        return Vec3(-sin(y) * cos(p), -sin(p), cos(y) * cos(p))
    }

    private fun canHold(block: BlockPos) = BurrowHelper.isInHub(block) && BurrowHelper.isBlockValid(block)

    private fun moveGuess(block: BlockPos) {
        if (lastGuess?.current == block) return
        lastGuess?.let { BurrowHelper.removeGuess(it, logRemoved = false) }
        ChainTracker.onSpadeGuess(block.center())
        val guess = GuessEntry(listOf(block), spadeGuess = true)
        lastGuess = guess
        BurrowHelper.onGuess(guess)
    }

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        fitter.reset()
        particles.clear()
        lastGuess = null
        curve = null
    }

    private fun isEnabled() = config.enabled && config.guessFromSpade && DianaApi.isDoingDiana()

    /** How far the first particle can be off 1 block from the eyes. */
    private const val EYE_ERROR = 0.001
    private const val FULL_TRAIL = 10

    /** A burrow's particles come every 1 to 3 ticks while they show, at most 8 ticks apart. */
    private const val NO_PARTICLE_TICKS = 10
}
