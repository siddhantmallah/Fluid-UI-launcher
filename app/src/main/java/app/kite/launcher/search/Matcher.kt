package app.kite.launcher.search

import java.text.Normalizer
import java.util.Locale

/** Forgiving name matching: "wa" → WhatsApp, "gm" → Google Maps, "cafe" → Café. */
object Matcher {
    private val marks = Regex("\\p{Mn}+")
    private val separators = Regex("[\\s\\-_.:/]+")

    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase(Locale.ROOT).trim()

    /** 0 = no match, higher = better. Both arguments must already be normalized. */
    fun score(label: String, query: String): Int {
        if (query.isEmpty()) return 0
        if (label == query) return 100
        if (label.startsWith(query)) return 90
        val words = label.split(separators).filter { it.isNotEmpty() }
        if (words.any { it.startsWith(query) }) return 80
        if (query.length >= 2 && words.size > 1 && words.joinToString("") { it.take(1) }.startsWith(query)) return 70
        if (label.contains(query)) return 60
        if (query.length >= 3 && isSubsequence(query, label.replace(" ", ""))) return 30
        return 0
    }

    fun <T> rank(items: List<T>, query: String, label: (T) -> String, boost: (T) -> Int = { 0 }): List<T> {
        val q = normalize(query)
        if (q.isEmpty()) return items
        return items.mapNotNull { item ->
            val s = score(normalize(label(item)), q)
            if (s > 0) Triple(item, s, boost(item)) else null
        }.sortedWith(compareByDescending<Triple<T, Int, Int>> { it.second }.thenByDescending { it.third })
            .map { it.first }
    }

    private fun isSubsequence(needle: String, haystack: String): Boolean {
        var i = 0
        for (c in haystack) {
            if (i < needle.length && needle[i] == c) i++
        }
        return i == needle.length
    }
}
