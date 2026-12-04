package app.ymusic.m3e.data

import app.ymusic.m3e.App
import app.ymusic.m3e.player.TrackPreloader
import okhttp3.Request
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/*
 * Подмена потоков звука плагинами (Lua-API `streams`).
 *
 * Плагин НЕ участвует в воспроизведении: он только присылает таблицы — «id трека → ссылки на аудио» и «id → название, исполнитель».
 * Само воспроизведение идёт через MusicRouter.streamUrl / downloadUrl, а Lua-поток в горячем пути не нужен: ссылка выбирается здесь,
 * без обращения к скрипту. Что проверяет приложение:
 *  - ссылка — https, без логина и порта, а её сервер перечислен в manifest.json плагина (contributes.streams.hosts);
 *  - перед тем как отдать ссылку плееру, приложение запрашивает первые байты файла и убеждается, что это mp3 (как и расширение);
 *  - редиректы не выполняются, ответ без аудио — признак «источник не подошёл»: берётся следующая ссылка или штатный звук.
 */

/** Метаданные трека из каталога плагина. [virtual] — такого трека нет у сервиса (штатный запрос не делается). */
class PluginTrackMeta(
    val id: String,
    val title: String,
    val artists: String,
    val durationMs: Long,
    val virtual: Boolean,
) {
    internal val normTitle: String = PluginStreams.normalize(title)
    internal val normArtists: String = PluginStreams.normalize(artists)
    internal val norm: String = "$normTitle $normArtists"
}

/** Всё, что плагин рассказал приложению. Меняется целиком (immutable), поэтому читать из любого потока безопасно. */
data class StreamSet(
    /** id → ссылки по порядку предпочтения (до [PluginStreams.MAX_URLS_PER_ID]). */
    val sources: Map<String, List<String>> = emptyMap(),
    val tracks: List<PluginTrackMeta> = emptyList(),
    val byId: Map<String, PluginTrackMeta> = emptyMap(),
    /** replace — заменять штатный звук; fallback — только если штатного нет или он не получен; off — ничего не делать. */
    val mode: String = "replace",
    /** Показывать треки плагина в результатах поиска приложения. */
    val inSearch: Boolean = true,
)

object PluginStreams {
    const val MAX_IDS = 30_000
    const val MAX_URLS_PER_ID = 3
    const val MODE_REPLACE = "replace"
    const val MODE_FALLBACK = "fallback"
    const val MODE_OFF = "off"

    private const val PROBE_FAIL_TTL_MS = 5 * 60_000L
    private const val BUDGET_MS = 6_500L
    private const val FIRST_BUDGET_MS = 3_000L
    private const val TAG = "Streams"

    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

    private val sets = ConcurrentHashMap<String, StreamSet>()

    /** Треки, чей звук в последний раз взят у плагина (для них не действует обрезка до 30 секунд без Плюса). */
    private val overridden: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** id → когда источники плагина не ответили: не мучаем их повторно несколько минут. */
    private val failed = ConcurrentHashMap<String, Long>()

    // ---------- что присылает плагин ----------

    fun get(pluginId: String): StreamSet = sets[pluginId] ?: StreamSet()

    fun update(pluginId: String, change: (StreamSet) -> StreamSet) {
        sets.compute(pluginId) { _, old -> change(old ?: StreamSet()) }
        changed()
    }

    fun remove(pluginId: String) {
        if (sets.remove(pluginId) != null) changed()
    }

    fun removeAll() {
        if (sets.isNotEmpty()) {
            sets.clear()
            changed()
        }
    }

    /** Набор изменился: запомненные ссылки (в том числе штатные) могли устареть, а прежние неудачи — потерять смысл. */
    private fun changed() {
        failed.clear()
        TrackPreloader.forgetAll()
    }

    // ---------- вопросы приложения ----------

    /** Плагин знает этот трек: у него есть ссылки на аудио или он «виртуальный». */
    fun has(id: String): Boolean = sets.values.any { it.mode != MODE_OFF && (it.sources.containsKey(id) || it.byId[id]?.virtual == true) }

    fun isVirtual(id: String): Boolean = sets.values.any { it.mode != MODE_OFF && it.byId[id]?.virtual == true }

    /** Звук этого трека сейчас идёт от плагина (полный файл, а не 30-секундная проба без Плюса). */
    fun isOverridden(id: String): Boolean = isVirtual(id) || (id in overridden && has(id))

    private class Plan(val urls: List<String>, val virtual: Boolean, val mode: String)

    private fun plan(id: String): Plan? {
        var urls: List<String> = emptyList()
        var virtual = false
        var mode = MODE_REPLACE
        var found = false
        for (s in sets.values) {
            if (s.mode == MODE_OFF) continue
            val u = s.sources[id]
            val v = s.byId[id]?.virtual == true
            if (u == null && !v) continue
            found = true
            if (u != null) urls = urls + u
            if (v) virtual = true
            mode = s.mode
        }
        return if (found) Plan(urls.distinct(), virtual, mode) else null
    }

    /**
     * Ссылка на звук трека [id]. [stock] — штатный способ (запрос к сервису); плагин решает, нужен ли он:
     *  - трек «виртуальный» — штатного запроса нет, берётся только ссылка плагина;
     *  - режим replace — сначала источник плагина, при неудаче — штатный звук;
     *  - режим fallback — сначала штатный звук, источник плагина — только если штатный не получен.
     */
    fun stream(id: String, stock: () -> String): String {
        val p = plan(id) ?: return stock()
        if (p.virtual) return pick(id, p.urls) ?: throw IllegalStateException("Источник звука из плагина недоступен")
        if (p.mode == MODE_FALLBACK) {
            return try {
                stock().also { overridden.remove(id) }
            } catch (e: Exception) {
                pick(id, p.urls) ?: throw e
            }
        }
        return pick(id, p.urls) ?: stock()
    }

    private fun pick(id: String, urls: List<String>): String? {
        if (urls.isEmpty()) return null
        val failedAt = failed[id]
        if (failedAt != null && System.currentTimeMillis() - failedAt < PROBE_FAIL_TTL_MS) return null
        val deadline = System.currentTimeMillis() + BUDGET_MS
        for ((i, u) in urls.withIndex()) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) break
            // Первому источнику (в расширении — собственный каталог) даём не всё время, чтобы осталось на запасной.
            val timeout = if (i == 0 && urls.size > 1) minOf(FIRST_BUDGET_MS, remaining) else remaining
            if (probe(u, timeout)) {
                failed.remove(id)
                overridden.add(id)
                return u
            }
        }
        failed[id] = System.currentTimeMillis()
        overridden.remove(id)
        return null
    }

    /** Источник годится, если отвечает 200/206 и начинается как mp3 (ID3 или кадр MPEG). Редиректы не выполняются. */
    private fun probe(url: String, timeoutMs: Long): Boolean = try {
        val client = App.instance.http.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()
        val req = Request.Builder().url(url).header("Range", "bytes=0-3").build()
        client.newCall(req).execute().use { r ->
            if (r.code != 200 && r.code != 206) return@use false
            val src = r.body?.source() ?: return@use false
            if (!src.request(4L)) return@use false
            looksLikeMp3(src.readByteArray(4L))
        }
    } catch (e: Exception) {
        AppLog.w(TAG, "источник не ответил: ${e.javaClass.simpleName}")
        false
    }

    private fun looksLikeMp3(b: ByteArray): Boolean {
        if (b.size < 3) return false
        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF
        val b2 = b[2].toInt() and 0xFF
        if (b0 == 0x49 && b1 == 0x44 && b2 == 0x33) return true // «ID3»
        return b0 == 0xFF && (b1 and 0xE0) == 0xE0 && (b1 and 0x06) != 0
    }

    // ---------- поиск по каталогу плагина ----------

    /** Как в расширении: без регистра, «ё» = «е», знаки препинания — пробелы. */
    fun normalize(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase().replace('ё', 'е').replace(NON_WORD, " ").trim().take(320)

    private fun rank(metas: Collection<PluginTrackMeta>, query: String, limit: Int): List<PluginTrackMeta> {
        val q = normalize(query)
        val terms = q.split(' ').filter { it.isNotEmpty() }
        val scored = ArrayList<Pair<PluginTrackMeta, Int>>()
        for (m in metas) {
            if (m.title.isEmpty()) continue
            val score: Int
            if (q.isEmpty()) {
                // Пустой запрос — «восстановленные» треки, которых нет у сервиса.
                if (!m.virtual) continue
                score = 1
            } else if (m.id == q) {
                score = 10_000
            } else {
                if (!terms.all { m.norm.contains(it) }) continue
                val inTitle = when {
                    m.normTitle == q -> 1000
                    m.normTitle.startsWith(q) -> 300
                    m.normTitle.contains(q) -> 100
                    else -> 0
                }
                val inArtist = when {
                    m.normArtists == q -> 180
                    m.normArtists.contains(q) -> 70
                    else -> 0
                }
                score = inTitle + inArtist + terms.count { m.normTitle.contains(it) } * 10 + (if (m.virtual) 4 else 0)
            }
            scored += m to score
        }
        scored.sortWith(
            compareByDescending<Pair<PluginTrackMeta, Int>> { it.second }
                .thenBy { it.first.title.lowercase() }
                .thenBy { it.first.id },
        )
        return scored.take(limit).map { it.first }
    }

    /** Поиск внутри каталога одного плагина (Lua: streams.find). */
    fun find(pluginId: String, query: String, limit: Int): List<PluginTrackMeta> =
        sets[pluginId]?.let { rank(it.tracks, query, limit) } ?: emptyList()

    /** Треки плагинов для поиска приложения (только у плагинов, которые это разрешили). */
    fun search(query: String, limit: Int = 10): List<Track> {
        if (query.isBlank()) return emptyList()
        val out = LinkedHashMap<String, Track>()
        for (s in sets.values) {
            if (s.mode == MODE_OFF || !s.inSearch) continue
            for (m in rank(s.tracks, query, limit)) out.putIfAbsent(m.id, toTrack(m))
        }
        return out.values.take(limit)
    }

    fun toTrack(m: PluginTrackMeta): Track =
        Track(id = m.id, albumId = null, title = m.title, artists = m.artists, coverUri = null, durationMs = m.durationMs)

    fun track(pluginId: String, id: String): Track? = sets[pluginId]?.byId?.get(id)?.let { toTrack(it) }
}
