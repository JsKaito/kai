package com.kai.utils

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * A point in time, stored as epoch milliseconds. Use it for cooldowns and timers:
 * `if (lastUse.passedSince() > 5.seconds) ...`
 */
@JvmInline
value class SimpleTimeMark(private val millis: Long) : Comparable<SimpleTimeMark> {

    operator fun plus(other: Duration) = SimpleTimeMark(millis + other.inWholeMilliseconds)

    operator fun minus(other: Duration) = plus(-other)

    operator fun minus(other: SimpleTimeMark) = (millis - other.millis).milliseconds

    override fun compareTo(other: SimpleTimeMark): Int = millis.compareTo(other.millis)

    fun passedSince(): Duration = if (isFarPast()) Duration.INFINITE else now() - this

    fun timeUntil(): Duration = -passedSince()

    fun isInPast(): Boolean = timeUntil() < Duration.ZERO

    fun isInFuture(): Boolean = timeUntil() > Duration.ZERO

    fun isFarPast(): Boolean = millis == 0L

    fun toMillis(): Long = millis

    companion object {
        fun now() = SimpleTimeMark(System.currentTimeMillis())

        /** A mark that is infinitely far in the past, for "never happened". */
        fun farPast() = SimpleTimeMark(0)

        fun Duration.fromNow() = now() + this
    }
}
