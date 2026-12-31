package de.dmc.common

object MediaNames {
    private val episode = Regex("""(?i)(\bS\d{1,2}[ ._-]?E\d{1,3}\b|\b\d{1,2}x\d{2,3}\b|\b(staffel|folge|episode|season)[ ._-]?\d+)""")
    private val folder = Regex("""(?i)(^|/)(serien|series|tv ?shows?|staffel ?\d+|season ?\d+)(/|$)""")
    /** true, wenn Dateiname oder Ordner auf eine Serienfolge hindeuten. */
    fun isEpisode(name: String, path: String) = episode.containsMatchIn(name.replace('_', ' ')) || folder.containsMatchIn(path)
}
