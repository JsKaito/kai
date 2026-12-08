package com.kai.utils

import com.google.gson.JsonParser
import com.kai.Kai

/**
 * The language of the mod. Texts are written in English in the code; [tr] gives them in the language picked in
 * General → Language, from assets/kai/lang/<code>.json:
 * - an entry whose key is the whole English text ("Enabled" → "Activado")
 * - an entry with numbered gaps, for texts with values in them ("{0} was matched" → "{0} se ha completado"): each gap
 *   takes any text, and goes to the same gap of the translation
 * Color codes are part of the text. A text with no entry stays in English.
 */
object Lang {
    enum class Language(private val displayName: String, val code: String?) {
        ENGLISH("English", null),
        SPANISH("Español", "es"),
        ;

        override fun toString() = displayName
    }

    private class Template(val regex: Regex, val prefix: String, val translation: String)

    private class Table(val exact: Map<String, String>, val templates: List<Template>)

    private val tables = HashMap<String, Table>()

    /** Texts already translated, so drawing the same text every frame looks it up once. */
    private val cache = HashMap<String, String>()
    private var cacheLanguage: Language? = null
    private const val CACHE_SIZE = 8192

    private val gap = Regex("""\{(\d+)}""")

    val language: Language get() = runCatching { Kai.config.general.language }.getOrNull() ?: Language.ENGLISH

    /** [text] in the language of the mod. */
    @JvmStatic
    fun tr(text: String): String {
        if (text.isEmpty()) return text
        val language = language
        val code = language.code ?: return text
        synchronized(cache) {
            if (cacheLanguage != language) {
                cache.clear()
                cacheLanguage = language
            }
            cache[text]?.let { return it }
        }
        val table = synchronized(tables) { tables.getOrPut(code) { load(code) } }
        val result = table.exact[text] ?: templateOf(table, text) ?: text
        synchronized(cache) {
            if (cache.size >= CACHE_SIZE) cache.clear()
            cache[text] = result
        }
        return result
    }

    private fun templateOf(table: Table, text: String): String? {
        for (template in table.templates) {
            if (!text.startsWith(template.prefix)) continue
            val match = template.regex.matchEntire(text) ?: continue
            return gap.replace(template.translation) { found ->
                val index = found.groupValues[1].toInt()
                match.groups[index + 1]?.value?.let(::tr) ?: found.value
            }
        }
        return null
    }

    private fun load(code: String): Table {
        val exact = HashMap<String, String>()
        val templates = mutableListOf<Template>()
        runCatching {
            val stream = Lang::class.java.getResourceAsStream("/assets/kai/lang/$code.json") ?: return@runCatching
            val json = stream.reader(Charsets.UTF_8).use { JsonParser.parseReader(it).asJsonObject }
            for ((key, value) in json.entrySet()) {
                val translation = value.asString
                if (!gap.containsMatchIn(key)) {
                    exact[key] = translation
                    continue
                }
                // Gaps in order of their number; the text around them is literal
                val pattern = StringBuilder("^")
                var last = 0
                val order = mutableListOf<Int>()
                for (found in gap.findAll(key)) {
                    pattern.append(Regex.escape(key.substring(last, found.range.first)))
                    pattern.append("(.+?)")
                    order += found.groupValues[1].toInt()
                    last = found.range.last + 1
                }
                pattern.append(Regex.escape(key.substring(last))).append("$")
                // The translation names gaps by number; the regex finds them in the order they appear
                var renumbered = translation
                if (order != order.indices.toList()) {
                    renumbered = gap.replace(translation) { "{" + order.indexOf(it.groupValues[1].toInt()) + "}" }
                }
                val prefix = key.substring(0, gap.find(key)!!.range.first)
                templates += Template(Regex(pattern.toString(), RegexOption.DOT_MATCHES_ALL), prefix, renumbered)
            }
            // Longer literal starts first, so the most precise template wins
            templates.sortByDescending { it.prefix.length }
        }.onFailure { Kai.logger.warn("Could not load the language $code", it) }
        return Table(exact, templates)
    }
}
