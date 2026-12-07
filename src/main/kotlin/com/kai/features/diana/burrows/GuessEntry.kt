package com.kai.features.diana.burrows

import com.kai.Kai
import com.kai.utils.SimpleTimeMark
import net.minecraft.core.BlockPos
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** What a burrow is, from its particles or what digging it gave. Colors come from the config. */
enum class BurrowType(private val label: String) {
    START("Start"),
    MOB("Mob"),
    TREASURE("Treasure"),
    UNKNOWN("Guess"),
    ;

    private fun colorChoice() = Kai.config.diana.burrows.customization.let {
        when (this) {
            START -> it.startColor
            MOB -> it.mobColor
            TREASURE -> it.treasureColor
            UNKNOWN -> it.guessColor
        }
    }

    /** ARGB. */
    val color: Int get() = colorChoice().argb

    val text: String get() = colorChoice().code + label
}

/**
 * Where a burrow may be. [guesses] are the candidates in order (an arrow can point at several blocks): when the
 * current one turns out wrong, the next one is tried. A [spadeGuess] is less precise, so it is not moved when its
 * block is not grass.
 */
class GuessEntry(
    val guesses: List<BlockPos>,
    var type: BurrowType = BurrowType.UNKNOWN,
    val spadeGuess: Boolean = false,
    /** Kept as it is until then, even without particles (just dug, the new burrow's particles come late). */
    var keepUntil: SimpleTimeMark = SimpleTimeMark.now(),
    val ignoreInvalidBlock: Boolean = false,
) {
    var index = 0
        private set
    val createdAt = SimpleTimeMark.now()

    val current: BlockPos get() = guesses[index]

    operator fun contains(pos: BlockPos) = pos in guesses

    /** Tries the next candidate; false when there is none. */
    fun moveToNext(): Boolean {
        if (index + 1 !in guesses.indices) return false
        index++
        return true
    }

    /** Whether this guess should go: too old, or wrong (bad block, or no particles where they should be) with no next. */
    fun shouldRemove(): Boolean {
        // Hypixel removes burrows after 30 minutes
        if (createdAt.passedSince() > 30.minutes) return true
        if (keepUntil.isInFuture()) return false
        // A burrow with its mob alive stays, but not forever: the kill message can be missed and then nothing is there
        if (BurrowHelper.mobAlive && type == BurrowType.MOB && createdAt.passedSince() < 90.seconds) return false

        var wrong = false
        if (!spadeGuess && !ignoreInvalidBlock && !BurrowHelper.isBlockValid(current)) wrong = true
        if (BurrowHelper.particlesShouldBeVisible(1.seconds) &&
            !BurrowParticleFinder.hasBurrow(current) &&
            BurrowHelper.distanceToPlayer(current) < 30
        ) {
            wrong = true
        }
        return wrong && !moveToNext()
    }
}
