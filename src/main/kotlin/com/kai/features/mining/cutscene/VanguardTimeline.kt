package com.kai.features.mining.cutscene

import com.kai.ui.anim.Pixel.rgb

/**
 * How important a corpse drop is. It only changes how the drop is shown:
 * - [SPECIAL] (Frostbitten Dye) and [LEGENDARY] (Shattered Locket) get the big reveal, and turn the key's glow gold.
 * - [UNCOMMON] (Skeleton Key, Caged Wisp) gets a smaller reveal.
 * - [COMMON] is everything else: not revealed on its own.
 */
enum class LootTier(val color: Int, val label: String) {
    COMMON(rgb(0x9FB4C8), ""),
    UNCOMMON(rgb(0xC08CFF), "NICE DROP"),
    LEGENDARY(rgb(0xFFB52E), "RARE DROP"),
    SPECIAL(rgb(0x4FE3FF), "INSANE DROP"),
    ;

    /** Gets a reveal of its own in the middle of the screen. */
    val hasMoment get() = this >= UNCOMMON

    /** Gets the big reveal, and makes the key glow gold. */
    val isJackpot get() = this >= LEGENDARY

    companion object {
        fun fromName(name: String?): LootTier = entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: COMMON
    }
}

/** One drop of a corpse. [value] is its total coin value, [chance] how rare it is (for the reveal), if known. */
data class LootItem(
    val id: String,
    val name: String,
    val amount: Int,
    val value: Double,
    val tier: LootTier,
    val chance: String? = null,
)

/** Everything a corpse gave, worked out before the cutscene starts. */
data class CorpseHaul(
    val items: List<LootItem>,
    val keySaved: Boolean,
    val keyCost: Double,
) {
    val profit: Double get() = items.sumOf { it.value } - if (keySaved) 0.0 else keyCost
    val bestTier: LootTier get() = items.maxOfOrNull { it.tier } ?: LootTier.COMMON
}

/**
 * When everything in the cutscene happens, in milliseconds of scene time, worked out once from the haul.
 *
 * 1. The corpse appears in the middle of the screen.
 * 2. The Skeleton Key flies in and goes into the face of the helmet, upright with its teeth down.
 * 3. The key turns clockwise. If the corpse has a Frostbitten Dye or a Shattered Locket, a gold glow builds as it
 *    turns, the same for both, so it does not tell which. A Skeleton Key or Caged Wisp gives a paler glow.
 * 4. The key fades away. If the Resourceful perk saved it, it turns back, comes out and stays aside, labelled.
 * 5. Straight away, each drop worth showing comes out of the corpse into the middle of the screen, most important
 *    first: the Frostbitten Dye, then the Shattered Locket, then the Skeleton Key and Caged Wisp. Each one holds,
 *    turns once on itself, and then shows its coin value and its chance. Then it goes down to a row at the bottom.
 * 6. The small drops all burst out together to both sides of the corpse, smaller, and stay there.
 * 7. The corpse's profit counts up, then everything fades.
 */
class VanguardTimeline(haul: CorpseHaul) {
    /** One drop's reveal. Times are absolute scene times. */
    class Moment(val item: LootItem, val slot: Int, val start: Float, val big: Boolean) {
        private val enter = if (big) 900f else 600f
        private val hold = if (big) 1900f else 1100f
        private val spin = if (big) 850f else 700f
        private val info = if (big) 1900f else 1500f
        private val exit = if (big) 550f else 450f

        val enterEnd = start + enter
        val spinStart = enterEnd + hold
        val spinEnd = spinStart + spin
        val exitStart = spinEnd + info
        val end = exitStart + exit
    }

    /** The glow while the key turns: gold for a Dye or Locket, pale for a Key or Wisp, none otherwise. */
    val glow: LootTier = haul.bestTier

    /** Whether the Resourceful perk saved the key: it turns back and comes out instead of fading. */
    val keySaved = haul.keySaved

    /** When the first drop comes out: right after the key fades, or after a saved key is out and aside. */
    /**
     * The wait after the turn when a Frostbitten Dye or Shattered Locket is inside: the corpse shakes harder and the
     * gold glow grows until it finally opens. Everything after the turn moves back by this much.
     */
    val suspense = if (glow.isJackpot) SUSPENSE else 0f

    /** When the corpse opens: the key fades, or a saved key starts turning back. */
    val keyFadeStart = KEY_FADE_START + suspense
    val turnBackStart = TURN_BACK_START + suspense
    val turnBackEnd = TURN_BACK_END + suspense
    val pullOutEnd = PULL_OUT_END + suspense
    val savedAsideEnd = SAVED_ASIDE_END + suspense

    val firstMoment = if (keySaved) savedAsideEnd + 100f else keyFadeStart + KEY_FADE

    val moments: List<Moment>

    /** One small drop flying out to the side: they all come out together, a few milliseconds apart. */
    class Small(val item: LootItem, val slot: Int, val start: Float) {
        val landAt = start + SMALL_FLIGHT
    }

    /** The small drops (everything without a reveal of its own), most valuable first. */
    val smalls: List<Small>
    val summaryStart: Float
    val countEnd: Float
    val fadeStart: Float
    val end: Float

    init {
        val shown = haul.items.filter { it.tier.hasMoment }
            .sortedWith(compareByDescending<LootItem> { it.tier }.thenByDescending { it.value })
        var time = firstMoment
        moments = shown.mapIndexed { slot, item ->
            Moment(item, slot, time, item.tier.isJackpot).also { time = it.end + 150f }
        }
        val smallStart = if (moments.isEmpty()) firstMoment else time
        smalls = haul.items.filter { !it.tier.hasMoment }.sortedByDescending { it.value }
            .mapIndexed { slot, item -> Small(item, slot, smallStart + slot * SMALL_STEP) }
        summaryStart = smalls.maxOfOrNull { it.landAt + 300f } ?: smallStart
        countEnd = summaryStart + COUNT
        // With nothing worth a reveal the profit does not need to stay as long
        fadeStart = countEnd + if (moments.isEmpty()) SHORT_HOLD else HOLD
        end = fadeStart + FADE
    }

    companion object {
        const val INTRO = 600f
        const val KEY_START = 450f
        const val KEY_IN = 1500f
        const val TURN_START = 1650f
        const val TURN_END = 2600f
        const val KEY_FADE_START = 2700f
        const val KEY_FADE = 550f

        /** A saved key: turns back anticlockwise, comes out of the helmet, and moves aside. */
        const val TURN_BACK_START = TURN_END + 250f
        const val TURN_BACK_END = TURN_BACK_START + 650f
        const val PULL_OUT_END = TURN_BACK_END + 450f
        const val SAVED_ASIDE_END = PULL_OUT_END + 550f

        /** The extra build-up before a big drop. */
        const val SUSPENSE = 1800f

        const val SMALL_STEP = 110f
        const val SMALL_FLIGHT = 650f

        const val COUNT = 900f
        const val HOLD = 2300f
        const val SHORT_HOLD = 1300f
        const val FADE = 500f
    }
}
