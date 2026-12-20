package com.ali.browser

import java.net.URLEncoder

data class BangShortcut(
    val prefix: String,
    val name: String,
    val urlTemplate: String
)

object CustomSearchEngines {

    val defaultBangs = listOf(
        BangShortcut("!g", "Google", "https://www.google.com/search?q="),
        BangShortcut("!yt", "YouTube", "https://www.youtube.com/results?search_query="),
        BangShortcut("!gh", "GitHub", "https://github.com/search?q="),
        BangShortcut("!fa", "Wikipedia FA", "https://fa.wikipedia.org/wiki/Special:Search?search="),
        BangShortcut("!en", "Wikipedia EN", "https://en.wikipedia.org/wiki/Special:Search?search="),
        BangShortcut("!tr", "Google Translate", "https://translate.google.com/?sl=auto&tl=fa&text="),
        BangShortcut("!ddg", "DuckDuckGo", "https://duckduckgo.com/?q="),
        BangShortcut("!so", "StackOverflow", "https://stackoverflow.com/search?q=")
    )

    /**
     * Resolves !bang shortcuts in omnibox input.
     * Example: "!yt kotlin tutorial" -> YouTube search URL.
     * Returns null if input does not start with a known bang.
     */
    fun resolveBangOrNull(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (!trimmed.startsWith("!")) return null
        val parts = trimmed.split(Regex("\\s+"), limit = 2)
        if (parts.size < 2) return null
        val bang = parts[0].lowercase()
        val query = parts[1].trim()
        if (query.isEmpty()) return null
        val match = defaultBangs.firstOrNull { it.prefix == bang } ?: return null
        return match.urlTemplate + URLEncoder.encode(query, "UTF-8")
    }
}
