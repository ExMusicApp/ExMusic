package app.ymusic.m3e.data

/**
 * Партия строки в фите: кто поёт ([singer], null — неизвестно), с какой стороны показывать ([right])
 * и начинается ли с этой строки новая партия ([starts]).
 */
data class LinePart(val singer: String?, val right: Boolean, val starts: Boolean)

private val partHeader = Regex("""^\[(.+)]$""")
private val repeatMark = Regex("""^[xх×]?\s*\d+\s*[xх×]?$""", RegexOption.IGNORE_CASE)
private val singerSplit = Regex("""\s*(?:,|&|\+|\s+и\s+|\s+and\s+)\s*""")

private fun plainKey(s: String) = s.lowercase().replace('ё', 'е').filter { it.isLetterOrDigit() }

private class GeniusLine(val key: String, val singers: List<String>)

/** Разбирает текст Genius: заголовки «[Куплет 1: Артист]» задают, кто поёт следующие строки. */
private fun parseGenius(text: String, artists: List<String>): List<GeniusLine> {
    // Заголовок без имени на фите — это основной исполнитель трека.
    val fallback = if (artists.size > 1) listOf(artists.first()) else emptyList()
    var singers = fallback
    val out = ArrayList<GeniusLine>()
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        val head = partHeader.find(line)?.groupValues?.get(1)?.trim()
        if (head != null) {
            if (repeatMark.matches(head) || head.startsWith("Текст песни", true)) continue
            val names = head.split(':', '—', '–', limit = 2).getOrNull(1).orEmpty()
                .replace("*", "").replace("_", "")
                .split(singerSplit).map { it.trim() }.filter { it.isNotEmpty() }
            singers = names.ifEmpty { fallback }
            continue
        }
        val key = plainKey(line)
        if (key.isNotEmpty()) out += GeniusLine(key, singers)
    }
    return out
}

private fun bigrams(s: String): Set<String> = if (s.length < 2) setOf(s) else s.windowed(2).toHashSet()

private fun similarity(a: String, ag: Set<String>, b: String, bg: Set<String>): Float {
    if (a == b) return 1f
    // Источники режут строки по-разному: одна бывает куском другой.
    if (minOf(a.length, b.length) >= 6 && (a.contains(b) || b.contains(a))) return 0.85f
    return 2f * ag.count { it in bg } / (ag.size + bg.size)
}

/**
 * Находит для каждой строки [lines] (из любого источника) похожую строку на Genius и переносит её партию.
 * Порядок строк сохраняется, поэтому повторяющиеся припевы не путаются.
 * Возвращает пустой список, если поющий один или тексты слишком разные.
 */
fun lyricParts(genius: String?, lines: List<String>, artists: List<String>): List<LinePart?> {
    if (genius.isNullOrBlank()) return emptyList()
    val g = parseGenius(genius, artists)
    val solo = g.filter { it.singers.size == 1 }.map { plainKey(it.singers[0]) }.distinct()
    if (solo.size < 2) return emptyList()

    val keys = lines.map(::plainKey)
    val n = keys.size
    val m = g.size
    val gGrams = g.map { bigrams(it.key) }
    val score = Array(n + 1) { FloatArray(m + 1) }
    val step = Array(n + 1) { IntArray(m + 1) }   // 0 — пропуск строки, 1 — пропуск Genius, 2 и 3 — совпадение
    for (i in 1..n) {
        val key = keys[i - 1]
        val grams = bigrams(key)
        for (j in 1..m) {
            var best = score[i - 1][j]
            var how = 0
            if (score[i][j - 1] > best) { best = score[i][j - 1]; how = 1 }
            val sim = if (key.isEmpty()) 0f else similarity(key, grams, g[j - 1].key, gGrams[j - 1])
            if (sim >= 0.55f) {
                if (score[i - 1][j - 1] + sim > best) { best = score[i - 1][j - 1] + sim; how = 2 }
                // Две строки источника могут быть одной строкой Genius.
                if (score[i - 1][j] + sim > best) { best = score[i - 1][j] + sim; how = 3 }
            }
            score[i][j] = best
            step[i][j] = how
        }
    }
    val found = arrayOfNulls<GeniusLine>(n)
    var i = n
    var j = m
    while (i > 0 && j > 0) {
        when (step[i][j]) {
            0 -> i--
            1 -> j--
            2 -> { found[i - 1] = g[j - 1]; i--; j-- }
            else -> { found[i - 1] = g[j - 1]; i-- }
        }
    }
    val total = keys.count { it.isNotEmpty() }
    if (total == 0 || found.count { it != null } < total * 0.4f) return emptyList()

    val sides = HashMap<String, Boolean>()
    var current = found.firstOrNull { it != null }?.singers.orEmpty()
    var shown: String? = null
    val result = keys.mapIndexed { index, key ->
        found[index]?.let { current = it.singers }
        if (key.isEmpty()) return@mapIndexed null
        val name = current.joinToString(" & ").ifEmpty { null }
        // Первый солист — слева, второй — справа, дальше по очереди; совместные партии — слева.
        val right = current.size == 1 && sides.getOrPut(plainKey(current[0])) { sides.size % 2 == 1 }
        val starts = name != null && name != shown
        shown = name
        LinePart(name, right, starts)
    }
    // Если в найденных строках остался один голос, разделять нечего.
    return if (result.mapNotNull { it?.singer }.distinct().size < 2) emptyList() else result
}
