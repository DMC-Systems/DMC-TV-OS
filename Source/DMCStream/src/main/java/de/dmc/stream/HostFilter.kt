package de.dmc.stream

/** Domainfilter. Versteht reine Domainlisten, hosts-Dateien und die Form `||domain^` aus EasyList. */
class HostFilter(lines: Sequence<String>) {
    private val hosts: HashSet<String> = lines.mapNotNull(::parse).toHashSet()
    val size get() = hosts.size

    fun blocked(host: String?): Boolean {
        var h = host?.lowercase()?.trimEnd('.') ?: return false
        while (true) {
            if (h in hosts) return true
            val dot = h.indexOf('.')
            if (dot < 0) return false
            h = h.substring(dot + 1)
        }
    }

    companion object {
        private val domain = Regex("""[a-z0-9_-]+(\.[a-z0-9_-]+)+""")
        fun parse(line: String): String? {
            val s = line.trim().lowercase()
            if (s.isEmpty() || s[0] == '#' || s[0] == '!' || s[0] == '[' || s.startsWith("@@")) return null
            val d = when {
                // Nur Regeln ohne Zusatzoptionen, sonst wuerden Ausnahmen der Liste uebergangen.
                s.startsWith("||") -> s.removePrefix("||").let { if (it.endsWith("^")) it.dropLast(1) else return null }
                s.startsWith("0.0.0.0 ") || s.startsWith("127.0.0.1 ") -> s.substringAfter(' ').substringBefore('#').trim()
                else -> s
            }
            return d.takeIf { domain.matches(it) && it != "localhost.localdomain" && !it.all { c -> c.isDigit() || c == '.' } }
        }
    }
}
