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
    /** Альбом трека: по нему удалённый трек возвращается в треклист. */
    val albumId: String? = null,
    val albumTitle: String? = null,
    val cover: String? = null,
    val artistIds: List<String> = emptyList(),
    /** Добавлять на страницу исполнителя: сервис этот трек там не показывает. */
    val insert: Boolean = false,
    /** Место в списке (с 0); -1 — в конец. */
    val index: Int = -1,
) {
    internal val normTitle: String = PluginStreams.normalize(title)
    internal val normArtists: String = PluginStreams.normalize(artists)
    internal val norm: String = "$normTitle $normArtists"
}

/** Альбом из каталога плагина: полный треклист (вместе с удалёнными треками) или альбом, которого у сервиса нет. */
class PluginAlbumMeta(
    val id: String,
    val title: String,
    val artists: String,
    val artistIds: List<String>,
    val cover: String?,
    val year: Int,
    val trackIds: List<String>,
    val insert: Boolean,
    val index: Int,
)

/** Всё, что плагин рассказал приложению. Меняется целиком (immutable), поэтому читать из любого потока безопасно. */
data class StreamSet(
    /** id → ссылки по порядку предпочтения (до [PluginStreams.MAX_URLS_PER_ID]). */
    val sources: Map<String, List<String>> = emptyMap(),
    val tracks: List<PluginTrackMeta> = emptyList(),
    val byId: Map<String, PluginTrackMeta> = emptyMap(),
    val albums: Map<String, PluginAlbumMeta> = emptyMap(),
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

    /** Скачивание по явной просьбе: прежние неудачи забываются, а ждать источник можно дольше, чем при воспроизведении. */
    fun download(id: String, stock: () -> String): String {
        failed.remove(id)
        val p = plan(id) ?: return stock()
        if (!p.virtual && p.mode == MODE_FALLBACK) {
            try { return stock() } catch (e: Exception) { return pick(id, p.urls, 25_000L) ?: throw e }
        }
        pick(id, p.urls, 25_000L)?.let { return it }
        if (p.virtual) throw IllegalStateException("Источник звука из плагина недоступен")
        return stock()
    }

    private fun pick(id: String, urls: List<String>, budget: Long = BUDGET_MS): String? {
        if (urls.isEmpty()) return null
        val failedAt = failed[id]
        if (failedAt != null && System.currentTimeMillis() - failedAt < PROBE_FAIL_TTL_MS) return null
        val deadline = System.currentTimeMillis() + budget
        for ((i, u) in urls.withIndex()) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) break
            // Первому источнику (в расширении — собственный каталог) даём не всё время, чтобы осталось на запасной.
            val timeout = if (i == 0 && urls.size > 1) minOf(if (budget > BUDGET_MS) budget / 2 else FIRST_BUDGET_MS, remaining) else remaining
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
        val req = Request.Builder().url(url).header("Range", "bytes=0-7").build()
        client.newCall(req).execute().use { r ->
            if (r.code != 200 && r.code != 206) return@use false
            val src = r.body?.source() ?: return@use false
            if (!src.request(4L)) return@use false
            // Range мог быть проигнорирован: для m4a нужны байты 4..7.
            src.request(8L)
            looksLikeAudio(src.readByteArray(minOf(8L, src.buffer.size)))
        }
    } catch (e: Exception) {
        AppLog.w(TAG, "источник не ответил: ${e.javaClass.simpleName}")
        false
    }

    /** В каталогах под видом mp3 встречаются m4a (а также flac и ogg): плеер их играет, значит и отсеивать нельзя. */
    private fun looksLikeAudio(b: ByteArray): Boolean {
        val text = String(b, Charsets.ISO_8859_1)
        return looksLikeMp3(b) || text.startsWith("fLaC") || text.startsWith("OggS") || (b.size >= 8 && text.substring(4, 8) == "ftyp")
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
        Track(
            id = m.id, albumId = m.albumId, title = m.title, artists = m.artists, coverUri = m.cover, durationMs = m.durationMs,
            albumTitle = m.albumTitle, artistRefs = artistRefs(m.artistIds, m.artists),
        )

    // ---------- удалённые треки ----------

    /** Имена сопоставляются с id по порядку; если их число не сходится, ссылок на исполнителей нет. */
    private fun artistRefs(ids: List<String>, names: String): List<ArtistRef> {
        val list = if (ids.size == 1) listOf(names) else names.split(", ")
        return if (names.isNotBlank() && list.size == ids.size) ids.zip(list) { i, n -> ArtistRef(i, n) } else emptyList()
    }

    private fun active(): List<StreamSet> = sets.values.filter { it.mode != MODE_OFF }

    private fun albumMeta(id: String): PluginAlbumMeta? = active().firstNotNullOfOrNull { it.albums[id] }

    /** Трек плагина, который можно и показать (есть название), и включить (есть звук). */
    private fun playable(id: String): Track? =
        active().firstNotNullOfOrNull { it.byId[id] }?.takeIf { it.title.isNotEmpty() && has(id) }?.let { toTrack(it) }

    /** Сервис вернул удалённый трек «пустым»: недостающее берётся из каталога. */
    fun complete(t: Track, unavailable: Boolean): Track {
        if (!unavailable && t.title.isNotBlank()) return t
        val m = playable(t.id) ?: return t
        return t.copy(
            albumId = t.albumId ?: m.albumId,
            title = t.title.ifBlank { m.title },
            artists = t.artists.ifBlank { m.artists },
            coverUri = t.coverUri ?: m.coverUri,
            durationMs = if (t.durationMs > 0) t.durationMs else m.durationMs,
            artistRefs = t.artistRefs.ifEmpty { m.artistRefs },
            albumTitle = t.albumTitle ?: m.albumTitle,
        )
    }

    /** Треки, которые сервис вообще не вернул на запрос по id: встают на свои места в списке. */
    fun addMissing(ids: List<String>, stock: List<Track>): List<Track> {
        if (sets.isEmpty()) return stock
        val have = stock.mapTo(HashSet()) { it.id }
        val out = stock.toMutableList()
        ids.forEachIndexed { i, id ->
            if (id !in have) playable(id)?.let { out.add(minOf(i, out.size), it); have.add(id) }
        }
        return out
    }

    /** Треклист альбома вместе с удалёнными треками. */
    fun restoreAlbum(albumId: String, stock: List<Track>): List<Track> {
        if (sets.isEmpty()) return stock
        val album = albumMeta(albumId)
        val order = album?.trackIds.orEmpty()
        val out: MutableList<Track>
        if (order.isNotEmpty()) {
            // Каталог знает порядок: идём по нему, а чего в нём нет — оставляем в конце.
            val byId = stock.associateByTo(LinkedHashMap()) { it.id }
            out = order.mapNotNullTo(ArrayList()) { byId.remove(it) ?: playable(it) }
            out.addAll(byId.values)
        } else {
            out = stock.toMutableList()
        }
        val have = out.mapTo(HashSet()) { it.id }
        active().flatMap { s -> s.tracks.filter { it.albumId == albumId && it.id !in have } }
            .sortedBy { if (it.index < 0) Int.MAX_VALUE else it.index }
            .forEach { m ->
                if (have.add(m.id)) playable(m.id)?.let { out.add(if (m.index in 0..out.size) m.index else out.size, it) }
            }
        return out.map { it.copy(albumId = it.albumId ?: albumId, albumTitle = it.albumTitle ?: album?.title, coverUri = it.coverUri ?: album?.cover) }
    }

    /** Треки исполнителя, которых сервис у него не показывает. */
    fun restoreArtistTracks(artistId: String, stock: List<Track>): List<Track> {
        if (sets.isEmpty()) return stock
        val out = stock.toMutableList()
        val have = stock.mapTo(HashSet()) { it.id }
        active().flatMap { s -> s.tracks.filter { it.insert && artistId in it.artistIds } }
            .sortedBy { if (it.index < 0) Int.MAX_VALUE else it.index }
            .forEach { m ->
                if (have.add(m.id)) playable(m.id)?.let { out.add(if (m.index in 0..out.size) m.index else out.size, it) }
            }
        return out
    }

    fun restoreArtistAlbums(artistId: String, stock: List<AlbumInfo>): List<AlbumInfo> {
        if (sets.isEmpty()) return stock
        val out = stock.toMutableList()
        val have = stock.mapTo(HashSet()) { it.id }
        active().flatMap { s -> s.albums.values.filter { it.insert && artistId in it.artistIds } }
            .sortedBy { if (it.index < 0) Int.MAX_VALUE else it.index }
            .forEach { a ->
                if (have.add(a.id)) albumInfo(a.id)?.let { out.add(if (a.index in 0..out.size) a.index else out.size, it.copy(tracks = emptyList())) }
            }
        return out
    }

    /** Альбом целиком из каталога — когда у сервиса его нет. */
    fun albumInfo(id: String): AlbumInfo? {
        val a = albumMeta(id) ?: return null
        if (a.title.isEmpty()) return null
        val tracks = restoreAlbum(id, emptyList())
        if (tracks.isEmpty()) return null
        return AlbumInfo(
            id = id, title = a.title, artists = a.artists, artistRefs = artistRefs(a.artistIds, a.artists),
            coverUri = a.cover, year = a.year, trackCount = tracks.size, tracks = tracks,
        )
    }

    fun track(pluginId: String, id: String): Track? = sets[pluginId]?.byId?.get(id)?.let { toTrack(it) }
}
