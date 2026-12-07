package com.kai.features.diana.burrows

import net.minecraft.core.BlockPos

/**
 * How many times each burrow was dug, for its label ("Mob [1/2]"). A start burrow needs one dig. A mob burrow needs
 * two: the first spawns the mob, the second comes after killing it. A treasure burrow needs two: the first gives the
 * drop, the second finishes it. Only digs that worked count, which are the ones the chat tells about.
 */
object DigCounts {
    private val done = mutableMapOf<BlockPos, Int>()

    fun total(type: BurrowType): Int = if (type == BurrowType.START) 1 else 2

    fun done(pos: BlockPos): Int = done[pos] ?: 0

    /** A dig that worked: the mob came out or the drop was given. */
    fun add(pos: BlockPos) {
        done[pos] = done(pos) + 1
    }

    fun clear(pos: BlockPos) {
        done.remove(pos)
    }

    fun clearAll() = done.clear()

    /** "§7[§e1§7/§a2§7]" */
    fun counter(pos: BlockPos, type: BurrowType): String = "§7[§e${done(pos)}§7/§a${total(type)}§7]"
}
