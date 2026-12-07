package com.kai.utils.repopatterns

import com.kai.Kai
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException
import kotlin.properties.ReadOnlyProperty

/**
 * Regex patterns that can be replaced from the repository without updating the mod, like SkyHanni's RepoPattern.
 *
 * ```
 * private val dropPattern by RepoPattern.pattern("chat.drop", "§6§lRARE DROP! (?<item>.+)")
 * ```
 * The key must be unique. If the repository's patterns.json has the same key, its regex is used instead of the
 * default one written in the code.
 */
object RepoPattern {
    class Entry(val key: String, val defaultRegex: String) {
        var pattern: Pattern = Pattern.compile(defaultRegex)
            internal set
        var isOverridden: Boolean = false
            internal set
    }

    private val entries = mutableMapOf<String, Entry>()
    private var overrides: Map<String, String> = emptyMap()

    fun pattern(key: String, fallback: String): ReadOnlyProperty<Any?, Pattern> {
        val entry = entries.getOrPut(key) { Entry(key, fallback) }
        if (entry.defaultRegex != fallback) {
            Kai.logger.warn("RepoPattern key '$key' is used twice with different regexes")
        }
        applyOverride(entry)
        return ReadOnlyProperty { _, _ -> entry.pattern }
    }

    /** Called by the repository loader with the key -> regex map from patterns.json. */
    internal fun setOverrides(newOverrides: Map<String, String>) {
        overrides = newOverrides
        entries.values.forEach(::applyOverride)
    }

    private fun applyOverride(entry: Entry) {
        val override = overrides[entry.key]
        if (override == null) {
            entry.pattern = Pattern.compile(entry.defaultRegex)
            entry.isOverridden = false
            return
        }
        try {
            entry.pattern = Pattern.compile(override)
            entry.isOverridden = true
        } catch (e: PatternSyntaxException) {
            Kai.logger.error("Invalid regex for '${entry.key}' in the repository, using the default", e)
        }
    }
}
