package com.kai.utils

import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Helpers to use regex patterns the way SkyHanni does:
 * `pattern.matchMatcher(message) { val amount = group("amount") }`
 */
object RegexUtils {
    /** Runs [consumer] if the whole [text] matches, and returns its result. */
    inline fun <T> Pattern.matchMatcher(text: String, consumer: Matcher.() -> T): T? =
        matcher(text).let { if (it.matches()) consumer(it) else null }

    /** Runs [consumer] for the first line that matches. */
    inline fun <T> Pattern.firstMatcher(lines: List<String>, consumer: Matcher.() -> T): T? {
        for (line in lines) {
            matcher(line).let { if (it.matches()) return consumer(it) }
        }
        return null
    }

    fun Pattern.matches(text: String): Boolean = matcher(text).matches()

    /** Returns a named group, or null if the group did not match. */
    fun Matcher.groupOrNull(name: String): String? = runCatching { group(name) }.getOrNull()
}
