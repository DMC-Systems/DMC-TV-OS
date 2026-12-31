package de.dmc.stream

import java.net.URI
import java.net.URLEncoder

object Address {
    /** Nur http und https mit gueltigem Host. */
    fun valid(s: String) = runCatching { URI(s) }.getOrNull()?.let { (it.scheme == "http" || it.scheme == "https") && !it.host.isNullOrEmpty() } ?: false

    /** Macht aus einer Eingabe eine Adresse: vollstaendige URL, Domain oder Suchbegriff. */
    fun fromInput(input: String): String? {
        val s = input.trim()
        if (s.isEmpty()) return null
        if (valid(s)) return s
        if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:(?!\\d).*").matches(s)) return null
        if (!s.contains(' ') && Regex("""^(localhost|[^\s/:]+\.[^\s/:.]{2,}|\d{1,3}(\.\d{1,3}){3})(:\d+)?(/.*)?$""").matches(s)) {
            val local = Regex("""^(localhost|10\.|192\.168\.|127\.|172\.(1[6-9]|2\d|3[01])\.)""").containsMatchIn(s)
            return ((if (local) "http://" else "https://") + s).takeIf(::valid)
        }
        return "https://duckduckgo.com/?q=" + URLEncoder.encode(s, "UTF-8")
    }
}
