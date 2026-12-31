package app.ymusic.m3e.data

import org.w3c.dom.Element
import org.w3c.dom.Node
import javax.xml.parsers.DocumentBuilderFactory

// Разбор TTML и расстановка голосов по сторонам. Подход взят из RX Playa (TtmlLyrics, LyricAlignments).

/** Атрибут с префиксом: парсер Android может отдать «ttm:agent» просто как «agent». */
private fun Element.attr(name: String): String =
    getAttribute(name).ifEmpty { getAttribute(name.substringAfter(':')) }

private fun ttmlTime(v: String): Long? {
    if (v.endsWith("ms")) return v.dropLast(2).toDoubleOrNull()?.toLong()
    var sec = 0.0
    for (p in v.removeSuffix("s").split(':')) sec = sec * 60 + (p.toDoubleOrNull() ?: return null)
    return (sec * 1000).toLong()
}

/** Собирает слоги и пробелы строки; перевод и транслитерацию пропускает. */
private fun collectWords(node: Node, words: MutableList<LyricWord>) {
    val kids = node.childNodes
    for (i in 0 until kids.length) {
        val c = kids.item(i)
        if (c is Element) {
            val role = c.attr("ttm:role")
            if (role == "x-translation" || role == "x-roman") continue
            val a = ttmlTime(c.getAttribute("begin"))
            val b = ttmlTime(c.getAttribute("end"))
            val leaf = c.getElementsByTagName("span").length == 0
            if (leaf && a != null && b != null) words += LyricWord(a, b, c.textContent.orEmpty())
            else collectWords(c, words)
        } else if (c.nodeType == Node.TEXT_NODE && words.isNotEmpty()) {
            // Пробел между слогами — граница слова; знаки препинания приклеиваются к слову.
            val last = words.last()
            val t = c.textContent.orEmpty()
            words[words.lastIndex] = last.copy(text = last.text + if (t.isBlank()) " " else t)
        }
    }
}

/**
 * Стороны по голосам: при каждой смене солиста сторона меняется, общие партии («group») всегда слева.
 * Если почти всё оказалось справа, картина зеркалится.
 */
private fun voiceSides(singers: List<String>, types: Map<String, String>): List<Int> {
    var left = true
    var last: String? = null
    val sides = singers.map { s ->
        val type = types[s] ?: when (s) { "v1000" -> "group"; "v2000" -> "other"; else -> "person" }
        if (s.isEmpty() || type == "group") return@map 0
        if (last == null) left = type != "other" else if (s != last) left = !left
        last = s
        if (left) 0 else 1
    }
    val voiced = singers.count { it.isNotEmpty() }
    return if (voiced > 0 && sides.sum() >= voiced * 0.85f) sides.map { 1 - it } else sides
}

fun parseTtml(ttml: String): List<LyricLine> = runCatching {
    if (ttml.isBlank() || ttml.contains("<!DOCTYPE", ignoreCase = true)) return@runCatching emptyList()
    val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ttml.byteInputStream())
    val types = HashMap<String, String>()
    var agents = doc.getElementsByTagName("ttm:agent")
    if (agents.length == 0) agents = doc.getElementsByTagName("agent")
    for (i in 0 until agents.length) {
        val e = agents.item(i) as? Element ?: continue
        if (e.attr("xml:id").isNotEmpty()) types[e.attr("xml:id")] = e.getAttribute("type")
    }
    val ps = doc.getElementsByTagName("p")
    val found = ArrayList<Pair<LyricLine, String>>()
    for (i in 0 until ps.length) {
        val p = ps.item(i) as? Element ?: continue
        val words = ArrayList<LyricWord>()
        collectWords(p, words)
        val text = if (words.isEmpty()) p.textContent.orEmpty().trim() else words.joinToString("") { it.text }
        val begin = ttmlTime(p.getAttribute("begin")) ?: words.firstOrNull()?.startMs ?: continue
        if (text.isBlank()) continue
        found += LyricLine(begin, text, words.ifEmpty { null }) to p.attr("ttm:agent")
    }
    found.sortBy { it.first.timeMs }
    val sides = voiceSides(found.map { it.second }, types)
    found.mapIndexed { i, f -> f.first.copy(side = sides[i]) }
}.getOrDefault(emptyList())

/** Переносит стороны из TTML на строки показываемого источника. Пусто, если поют не на две стороны. */
fun voiceParts(lines: List<LyricLine>, sources: List<LyricsSource>): List<LinePart?> {
    val donor = sources.map { it.synced }.firstOrNull { list -> list.any { it.side == 1 } } ?: return emptyList()
    fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    val byText = donor.groupBy { key(it.text) }
    var right = false
    var matched = 0
    val out = lines.map { l ->
        if (l.text.isBlank()) return@map null
        val d = byText[key(l.text)]?.minByOrNull { kotlin.math.abs(it.timeMs - l.timeMs) }
            ?.takeIf { kotlin.math.abs(it.timeMs - l.timeMs) < 6000 }
            ?: donor.minByOrNull { kotlin.math.abs(it.timeMs - l.timeMs) }
                ?.takeIf { kotlin.math.abs(it.timeMs - l.timeMs) < 1500 }
        if (d != null) { right = d.side == 1; matched++ }
        LinePart(null, right, false)
    }
    // Другая версия трека: совпадений мало — лучше не делить вовсе.
    return if (matched < lines.count { it.text.isNotBlank() } * 0.4f) emptyList() else out
}
