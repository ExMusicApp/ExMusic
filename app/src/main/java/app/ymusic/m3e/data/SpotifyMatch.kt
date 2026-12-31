package app.ymusic.m3e.data

/** Подбор того же трека на SoundCloud для трека Spotify. */
object SpotifyMatch {
    private val versions = listOf(
        "remix", "ремикс", "live", "acoustic", "instrumental", "karaoke", "cover", "кавер", "минус",
        "slowed", "sped up", "speed up", "nightcore", "reverb", "8d", "bass boosted", "mashup",
    ).map { it to Regex("(?<![\\p{L}\\p{N}])$it(?![\\p{L}\\p{N}])") }

    private fun markers(s: String): Set<String> {
        val low = s.lowercase()
        return versions.filter { it.second.containsMatchIn(low) }.map { it.first }.toSet()
    }

    /** Без скобок и «feat.», только буквы и цифры. */
    private fun norm(s: String) = s.lowercase()
        .replace(Regex("""[\(\[][^\)\]]*[\)\]]"""), " ")
        .replace(Regex("""\s(feat|ft)\.? .*$"""), " ")
        .replace(Regex("""[^\p{L}\p{N}]+"""), "")

    fun best(track: Track, candidates: List<Track>): Track? {
        // У Spotify после « - » идёт пометка версии (Remastered, Live…), а на SoundCloud — часто «Исполнитель - Название».
        val title = norm(track.title.substringBefore(" - ")).ifEmpty { norm(track.title) }
        if (title.isEmpty()) return null
        val artists = track.artists.split(',').map { norm(it) }.filter { it.isNotEmpty() }
        val wanted = markers(track.title)
        fun exact(c: Track): Boolean {
            val t = norm(c.title)
            return t == title || artists.any { t == it + title || t == title + it }
        }
        return candidates
            .filter { c ->
                val t = norm(c.title)
                val who = norm(c.artists)
                t.contains(title) && artists.any { who.contains(it) || t.contains(it) } &&
                    markers(c.title) == wanted &&
                    kotlin.math.abs(c.durationMs - track.durationMs) <= 7_000L
            }
            .minWithOrNull(
                compareBy<Track> { !exact(it) }
                    .thenBy { c -> artists.firstOrNull()?.let { !norm(c.artists).contains(it) } ?: false }
                    .thenBy { kotlin.math.abs(it.durationMs - track.durationMs) },
            )
    }
}
