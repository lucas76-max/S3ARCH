package com.s3arch.app.data

/**
 * Episode reconnu dans un nom de fichier ou de torrent.
 *
 * `Show.Name.S02E05.1080p` donne `show = "Show Name"`, `season = 2`, `number = 5`.
 * Sert a la fois aux fiches TVMaze (resume de l'episode) et au regroupement par
 * saison dans la bibliotheque.
 */
data class Episode(val show: String, val season: Int, val number: Int) {

    /** Etiquette compacte `S02E05`. */
    val tag: String get() = "S%02dE%02d".format(season, number)

    /** `Saison 2` pour les en-tetes de la bibliotheque. */
    val seasonLabel: String get() = if (season > 0) "Saison $season" else "Sans saison"

    companion object {
        private val SXXEYY = Regex("(?i)(?:^|[^a-z0-9])s(\\d{1,2})[ ._-]?e(\\d{1,3})")
        private val NXNN = Regex("(?i)(?:^|[^a-z0-9])(\\d{1,2})x(\\d{1,3})(?:[^a-z0-9]|$)")

        fun parse(raw: String): Episode? {
            val text = raw.replace('.', ' ').replace('_', ' ')
            val match = SXXEYY.find(text) ?: NXNN.find(text) ?: return null
            val season = match.groupValues[1].toIntOrNull() ?: return null
            val number = match.groupValues[2].toIntOrNull() ?: return null
            if (number <= 0) return null
            // Le titre de la serie s'arrete juste avant la marque de l'episode.
            val head = match.range.first.let { index ->
                val start = if (match.value.first().let { it == ' ' || it == '-' || it == '.' }) index else index
                text.substring(0, start.coerceAtMost(text.length))
            }
            val show = MediaTitle.normalize(head).trim(' ', '-', '(', '[', ']')
            if (show.isBlank()) return null
            return Episode(show = show, season = season, number = number)
        }
    }
}
