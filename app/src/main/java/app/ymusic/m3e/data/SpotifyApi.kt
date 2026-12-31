package app.ymusic.m3e.data

import org.json.JSONArray
import org.json.JSONObject

import java.io.IOException

object SpIds {
    const val PREFIX = "sp_"
    fun isSp(id: String?): Boolean = id != null && id.startsWith(PREFIX)
    fun raw(id: String): String = id.removePrefix(PREFIX).substringBefore(':')
}

/**
 * Spotify: профиль, «Любимые треки», плейлисты и поиск (только чтение). Звук Spotify защищён DRM, поэтому
 * каждый трек играет через найденный такой же трек SoundCloud.
 */
class SpotifyApi(private val tokens: TokenStore, private val soundCloud: SoundCloudApi) : MusicApi {
    override val caps = ApiCaps(
        dislikes = false, podcasts = false, chart = true, previewLimit = false, connect = false,
        mixSettings = false, recommendations = false, nativeNewReleases = false, waveByEntity = false,
        playlistVisibility = false,
    )
    override var highQuality: () -> Boolean = { false }
    override val plusConfirmedByStream: Boolean = false

    private val known = java.util.concurrent.ConcurrentHashMap<String, Track>()
    private val matches = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Куки активного аккаунта Spotify, а если активен другой сервис — первого сохранённого. */
    private fun cookies(): String =
        (tokens.active?.takeIf { it.provider == Provider.SPOTIFY } ?: tokens.accounts.firstOrNull { it.provider == Provider.SPOTIFY })
            ?.spCookies ?: error("Аккаунт Spotify не выбран")

    private fun api(path: String) = SpotifyAuth.api(cookies(), path)

    private fun toTrack(o: JSONObject?): Track? {
        val raw = o?.optString("id")?.takeIf { it.isNotBlank() && it != "null" } ?: return null
        val album = o.optJSONObject("album")
        val artists = o.optJSONArray("artists")
        val names = (0 until (artists?.length() ?: 0)).mapNotNull { artists?.optJSONObject(it)?.optString("name") }
        return Track(
            id = SpIds.PREFIX + raw,
            albumId = null,
            title = o.optString("name"),
            artists = names.joinToString(", "),
            coverUri = album?.optJSONArray("images")?.optJSONObject(0)?.optString("url"),
            durationMs = o.optLong("duration_ms"),
            albumTitle = album?.optString("name"),
            explicit = o.optBoolean("explicit"),
            artistRefs = (0 until (artists?.length() ?: 0)).mapNotNull { i ->
                val a = artists?.optJSONObject(i) ?: return@mapNotNull null
                a.optString("id").takeIf { it.isNotBlank() }?.let { ArtistRef(SpIds.PREFIX + it, a.optString("name")) }
            },
        ).also { known[it.id] = it }
    }

    /** Постранично, по 50 элементов; [key] — поле с треком внутри элемента. */
    private fun pagedTracks(path: String, key: String, limit: Int): List<Track> {
        val out = ArrayList<Track>()
        var offset = 0
        while (out.size < limit) {
            val items = api("$path?limit=50&offset=$offset").optJSONArray("items") ?: break
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                toTrack(item.optJSONObject(key) ?: item.optJSONObject("item"))?.let { out.add(it) }
            }
            if (items.length() < 50) break
            offset += 50
        }
        return out.take(limit)
    }

    /** Тот же трек на SoundCloud (правила — в [SpotifyMatch]). */
    fun remember(t: Track) { known.putIfAbsent(t.id, t) }

    /** Загрузки SoundCloud, закрытые для этого региона: при подборе они пропускаются. */
    private val regionBlocked: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    private fun match(id: String): String = matches.getOrPut(id) {
        val t = known[id] ?: toTrack(api("tracks/${SpIds.raw(id)}")) ?: error("Spotify: трек не найден")
        val artist = t.artists.substringBefore(',')
        // Пометки «(feat. …)» и «- Remastered» сбивают поиск SoundCloud: пробуем и без них, и с обратным порядком слов.
        val clean = t.title.substringBefore(" - ").replace(Regex("""[(\[].*?[)\]]"""), "").trim().ifEmpty { t.title }
        listOf("$artist ${t.title}", "$artist $clean", "$clean $artist", clean).distinct()
            .firstNotNullOfOrNull { q -> SpotifyMatch.best(t, soundCloud.search(q).filterNot { it.id in regionBlocked }) }
            ?.id ?: error("Spotify: на SoundCloud нет такого трека")
    }

    private fun unsupported(): Nothing = throw UnsupportedOperationException("Spotify: это действие пока недоступно")

    override fun resetSession() { SpotifyAuth.forgetToken(); known.clear() }

    /**
     * Профиль активного аккаунта Spotify. Сессия (куки) берётся из хранилища; профиль обновляется по ней.
     * Если сессия недействительна — ошибка «HTTP 401» (приложение выйдет из аккаунта), если сети нет или Spotify
     * ответил иначе — показывается сохранённый профиль.
     */
    override fun account(): Account {
        val stored = tokens.active?.takeIf { it.provider == Provider.SPOTIFY } ?: error("Аккаунт Spotify не выбран")
        val profile = try {
            SpotifyAuth.fetchProfile(stored.spCookies).also { tokens.updateSpotifyProfile(stored.token, it) }
        } catch (e: IOException) {
            if (e.message?.startsWith("HTTP 401") == true) throw e
            null
        }
        val cur = tokens.accounts.firstOrNull { it.token == stored.token } ?: stored
        return Account(
            uid = 0L,
            login = profile?.id ?: cur.login,
            name = profile?.name ?: cur.name.ifBlank { "Spotify" },
            hasPlus = false,
            avatarUrl = profile?.avatarUrl ?: cur.avatarUrl,
            provider = Provider.SPOTIFY,
        )
    }

    // API веб-плеера идёт первым: api.spotify.com на токен веб-плеера часто отвечает 429/403.
    override fun likedTracks(uid: String, limit: Int): List<Track> =
        orRest({ pathfinderTracks(null, limit) }) { pagedTracks("me/tracks", "track", limit) }

    private fun <T> orRest(web: () -> T, rest: () -> T): T = try {
        web()
    } catch (e: Exception) {
        runCatching(rest).getOrElse { throw e }
    }

    /** Запрос pathfinder: хеши пробуются по очереди (Spotify их время от времени меняет). Возвращает объект data. */
    private fun pf(operation: String, variables: JSONObject, vararg hashes: String): JSONObject {
        var last: Exception? = null
        for (h in hashes) {
            try {
                val o = SpotifyAuth.pathfinder(cookies(), operation, h, variables)
                o.optJSONObject("data")?.let { return it }
                last = IOException("Spotify: пустой ответ $operation: ${o.optJSONArray("errors")?.optJSONObject(0)?.optString("message")}")
            } catch (e: IOException) {
                last = e
                val m = e.message.orEmpty()
                if (!m.startsWith("HTTP 400") && !m.startsWith("HTTP 412")) break
            }
        }
        throw last ?: IOException("Spotify: запрос $operation не выполнен")
    }

    /** Треки плейлиста, а без [playlist] — «Любимые треки». */
    private fun pathfinderTracks(playlist: String?, limit: Int): List<Track> {
        val out = ArrayList<Track>()
        var offset = 0
        while (out.size < limit) {
            val vars = JSONObject().put("offset", offset).put("limit", 100)
            val page = if (playlist == null) {
                pf("fetchLibraryTracks", vars, "087278b20b743578a6262c2b0b4bcd20d879c503cc359a2285baf083ef944240")
                    .getJSONObject("me").getJSONObject("library").getJSONObject("tracks")
            } else {
                vars.put("uri", "spotify:playlist:$playlist").put("enableWatchFeedEntrypoint", false)
                pf(
                    "fetchPlaylist", vars,
                    "21ea11a6ac75a5f3e01fd365d29c18e0a4a8b7dc09f89bbb5d73910190c6acaf",
                    "346811f856fb0b7e4f6c59f8ebea78dd081c6e2fb01b77c954b26259d5fc6763",
                ).getJSONObject("playlistV2").getJSONObject("content")
            }
            val items = page.optJSONArray("items") ?: break
            for (i in 0 until items.length()) {
                val wrap = items.optJSONObject(i)?.optJSONObject(if (playlist == null) "track" else "itemV2") ?: continue
                val data = wrap.optJSONObject("data") ?: continue
                pathfinderTrack(data, wrap.optString("_uri").ifBlank { data.optString("uri") })?.let { out.add(it) }
            }
            offset += 100
            if (items.length() == 0 || offset >= page.optInt("totalCount")) break
        }
        return out.take(limit)
    }

    private fun pathfinderTrack(d: JSONObject, uri: String): Track? {
        if (!uri.startsWith("spotify:track:")) return null
        val album = d.optJSONObject("albumOfTrack")
        val artists = d.optJSONObject("artists")?.optJSONArray("items")
        val names = (0 until (artists?.length() ?: 0))
            .mapNotNull { artists?.optJSONObject(it)?.optJSONObject("profile")?.optString("name") }
        return Track(
            id = SpIds.PREFIX + uri.substringAfterLast(':'),
            albumId = null,
            title = d.optString("name"),
            artists = names.joinToString(", "),
            coverUri = album?.optJSONObject("coverArt")?.optJSONArray("sources")?.optJSONObject(0)?.optString("url"),
            durationMs = (d.optJSONObject("trackDuration") ?: d.optJSONObject("duration"))?.optLong("totalMilliseconds") ?: 0L,
            albumTitle = album?.optString("name"),
            explicit = d.optJSONObject("contentRating")?.optString("label") == "EXPLICIT",
            artistRefs = artistRefs(d.optJSONObject("artists")),
        ).also { known[it.id] = it }
    }

    // ---- разбор ответов веб-плеера ----

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun image(o: JSONObject?): String? =
        o?.optJSONArray("sources").objects().maxByOrNull { it.optInt("width") }?.optString("url")?.takeIf { it.isNotBlank() }

    private fun artistRefs(artists: JSONObject?): List<ArtistRef> = artists?.optJSONArray("items").objects().mapNotNull { a ->
        val id = a.optString("uri").substringAfterLast(':')
        val name = a.optJSONObject("profile")?.optString("name").orEmpty()
        if (id.isBlank() || name.isBlank()) null else ArtistRef(SpIds.PREFIX + id, name)
    }

    private fun albumOf(d: JSONObject?, uri: String = d?.optString("uri").orEmpty()): AlbumInfo? {
        if (d == null) return null
        val id = uri.ifBlank { "spotify:album:" + d.optString("id") }.substringAfterLast(':')
        val title = d.optString("name")
        if (id.isBlank() || title.isBlank()) return null
        val date = d.optJSONObject("date")
        val year = date?.optInt("year") ?: 0
        val iso = date?.optString("isoString").orEmpty().ifBlank {
            val m = date?.optInt("month") ?: 0
            val day = date?.optInt("day") ?: 0
            if (year > 0 && m > 0 && day > 0) "%04d-%02d-%02d".format(java.util.Locale.ROOT, year, m, day) else ""
        }
        val refs = artistRefs(d.optJSONObject("artists"))
        return AlbumInfo(
            id = SpIds.PREFIX + id, title = title, artists = refs.joinToString(", ") { it.name }, artistRefs = refs,
            coverUri = image(d.optJSONObject("coverArt")), year = if (year > 0) year else iso.take(4).toIntOrNull() ?: 0,
            trackCount = d.optJSONObject("tracks")?.optInt("totalCount") ?: 0, releaseDate = iso,
        )
    }

    private fun searchVars(query: String) = JSONObject()
        .put("searchTerm", query.trim()).put("offset", 0).put("limit", 30).put("numberOfTopResults", 30)
        .put("includePreReleases", true).put("includeArtistHasConcertsField", false).put("includeAudiobooks", true)
        .put("includeAuthors", true).put("includeEpisodeContentRatingsV2", false)

    private fun searchItems(operation: String, hash: String, key: String, query: String): List<JSONObject> =
        pf(operation, searchVars(query), hash).optJSONObject("searchV2")?.optJSONObject(key)?.optJSONArray("items").objects()
            .mapNotNull { it.optJSONObject("data") ?: it.optJSONObject("item")?.optJSONObject("data") }

    private val overviews = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, JSONObject>>()

    private fun overview(id: String): JSONObject {
        val raw = SpIds.raw(id)
        overviews[raw]?.let { (at, o) -> if (System.currentTimeMillis() - at < 10 * 60_000L) return o }
        val vars = JSONObject().put("uri", "spotify:artist:$raw").put("locale", "").put("offset", 0).put("limit", 100)
        val o = pf(
            "queryArtistOverview", vars,
            "eafb1620d783ece118e72fbfede2b0064483e029d3c1aafafa1c2de0e25a89e7",
            "7f86ff63e38c24973a2842b672abe44c910c1973978dc8a4a0cb648edef34527",
        ).getJSONObject("artistUnion")
        overviews[raw] = System.currentTimeMillis() to o
        return o
    }

    private fun topTracks(o: JSONObject): List<Track> =
        o.optJSONObject("discography")?.optJSONObject("topTracks")?.optJSONArray("items").objects().mapNotNull {
            val t = it.optJSONObject("track") ?: return@mapNotNull null
            pathfinderTrack(t, t.optString("uri"))
        }

    private fun releases(o: JSONObject): List<AlbumInfo> {
        val disco = o.optJSONObject("discography") ?: return emptyList()
        val refs = listOf(ArtistRef(SpIds.PREFIX + o.optString("id"), o.optJSONObject("profile")?.optString("name").orEmpty()))
        return listOf("latest", "albums", "singles", "compilations").flatMap { key ->
            val box = disco.optJSONObject(key) ?: return@flatMap emptyList<AlbumInfo>()
            if (key == "latest") listOfNotNull(albumOf(box))
            else box.optJSONArray("items").objects().mapNotNull { albumOf(it.optJSONObject("releases")?.optJSONArray("items")?.optJSONObject(0)) }
        }.distinctBy { it.id }.map { if (it.artistRefs.isEmpty()) it.copy(artists = refs[0].name, artistRefs = refs) else it }
    }

    private fun setSaved(uri: String, on: Boolean) {
        val data = pf(
            if (on) "addToLibrary" else "removeFromLibrary",
            JSONObject().put("libraryItemUris", JSONArray().put(uri)),
            "896ebcb47815681340860d121cb5d494e157e2a78d3950385cd54e0393c67148",
            "7c5a69420e2bfae3da5cc4e14cbc8bb3f6090f80afc00ffc179177f19be3f33d",
        )
        val result = data.optJSONObject(if (on) "addLibraryItems" else "removeLibraryItems")
        val type = result?.optString("__typename").orEmpty()
        if (type.isNotBlank() && !type.endsWith("LibraryItemsResponse")) throw IOException("Spotify не сохранил изменение: $type")
    }

    private fun pathfinderPlaylists(): List<PlaylistInfo> {
        val vars = JSONObject()
            .put("filters", JSONArray().put("Playlists")).put("order", JSONObject.NULL).put("textFilter", "")
            .put("features", JSONArray().put("LIKED_SONGS").put("YOUR_EPISODES_V2"))
            .put("limit", 50).put("offset", 0).put("flatten", true).put("expandedFolders", JSONArray())
            .put("folderUri", JSONObject.NULL).put("includeFoldersWhenFlattening", false)
        val items = pf(
            "libraryV3", vars,
            "390c78e5b951029bad359785e69b07b536a509c581cbcd0aded5e5067f187455",
            "973e511ca44261fda7eebac8b653155e7caee3675abb4fb110cc1b8c78b091c3",
        ).getJSONObject("me").getJSONObject("libraryV3").getJSONArray("items")
        return (0 until items.length()).mapNotNull { i ->
            val wrap = items.optJSONObject(i)?.optJSONObject("item") ?: return@mapNotNull null
            val data = wrap.optJSONObject("data")?.takeIf { it.optString("__typename") == "Playlist" } ?: return@mapNotNull null
            val id = wrap.optString("_uri").substringAfterLast(':')
            PlaylistInfo(
                kind = id.hashCode(), ownerUid = id, title = data.optString("name"), trackCount = 0,
                coverUri = data.optJSONObject("images")?.optJSONArray("items")?.optJSONObject(0)
                    ?.optJSONArray("sources")?.optJSONObject(0)?.optString("url"),
            )
        }
    }
    override fun tracksByIds(keys: List<String>): List<Track> {
        val missing = keys.map { SpIds.raw(it) }.filter { !known.containsKey(SpIds.PREFIX + it) }
        // Если REST ответил отказом — отдаём то, что уже знаем по прежним ответам.
        runCatching {
            missing.chunked(50).forEach { ids ->
                api("tracks?ids=${ids.joinToString(",")}").optJSONArray("tracks").objects().forEach { toTrack(it) }
            }
        }
        return keys.mapNotNull { known[SpIds.PREFIX + SpIds.raw(it)] }
    }
    override fun likeTrack(uid: String, t: Track) = setSaved("spotify:track:${SpIds.raw(t.id)}", true)
    override fun unlikeTrack(uid: String, t: Track) = setSaved("spotify:track:${SpIds.raw(t.id)}", false)
    override fun dislikeTrack(uid: String, t: Track) { unsupported() }
    override fun undislikeTrack(uid: String, t: Track) { unsupported() }
    override fun dislikedTrackIds(uid: String): Set<String> = emptySet()

    override fun playlists(uid: String): List<PlaylistInfo> = orRest({ pathfinderPlaylists() }) { restPlaylists() }

    private fun restPlaylists(): List<PlaylistInfo> {
        val items = api("me/playlists?limit=50").optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val p = items.optJSONObject(i) ?: return@mapNotNull null
            val id = p.optString("id")
            // ownerUid хранит id плейлиста Spotify: по нему потом берутся треки.
            PlaylistInfo(
                kind = id.hashCode(), ownerUid = id, title = p.optString("name"),
                trackCount = (p.optJSONObject("tracks") ?: p.optJSONObject("items"))?.optInt("total") ?: 0,
                coverUri = p.optJSONArray("images")?.optJSONObject(0)?.optString("url"),
            )
        }
    }
    override fun playlistInfo(ownerUid: String, kind: Int): PlaylistInfo =
        playlists(ownerUid).firstOrNull { it.ownerUid == ownerUid } ?: unsupported()
    override fun playlistInfoByUuid(uuid: String): PlaylistInfo = unsupported()
    override fun setPlaylistVisibility(ownerUid: String, kind: Int, isPublic: Boolean) { unsupported() }
    override fun playlistTracks(ownerUid: String, kind: Int): List<Track> =
        orRest({ pathfinderTracks(ownerUid, 2000) }) { pagedTracks("playlists/$ownerUid/tracks", "track", 2000) }
    override fun createPlaylist(uid: String, title: String, isPublic: Boolean): PlaylistInfo = unsupported()
    override fun renamePlaylist(ownerUid: String, kind: Int, title: String) { unsupported() }
    override fun deletePlaylist(ownerUid: String, kind: Int) { unsupported() }
    override fun addTrackToPlaylist(ownerUid: String, kind: Int, track: Track) { unsupported() }
    override fun removeTrackFromPlaylist(ownerUid: String, kind: Int, track: Track) { unsupported() }

    override fun waveTracks(afterTrackId: String?, station: String): WaveBatch =
        WaveBatch(if (station.startsWith("track:")) similar(station.removePrefix("track:")) else exWave(afterTrackId), null)

    /** Похожие треки из радио Spotify; если оно пустое или недоступно — из SoundCloud. */
    private fun similar(id: String): List<Track> {
        if (SpIds.isSp(id)) {
            val radio = runCatching { spotifyRadio(SpIds.raw(id)) }.getOrDefault(emptyList())
            if (radio.isNotEmpty()) return radio.shuffled()
        }
        return runCatching {
            soundCloud.related(if (SpIds.isSp(id)) match(id) else id).shuffled()
        }.getOrDefault(emptyList())
    }

    /** Радио по треку: Spotify отдаёт плейлист-микс, из него берутся до 50 треков без исходного. */
    private fun spotifyRadio(raw: String): List<Track> {
        val mix = SpotifyAuth.spclient(cookies(), "inspiredby-mix/v2/seed_to_playlist/spotify:track:$raw?response-format=json")
        val playlist = mix.optJSONArray("mediaItems")?.optJSONObject(0)?.optString("uri")
            ?.substringAfterLast(':')?.takeIf { it.isNotBlank() } ?: return emptyList()
        return pathfinderTracks(playlist, 51).filter { it.id != SpIds.PREFIX + raw }
    }

    /** ExWave для Spotify: та же логика и те же переключатели источников, что у SoundCloud. */
    private fun exWave(after: String?): List<Track> {
        val src = ScWaveSources.enabled
        val picked = WaveArtists.list(Provider.SPOTIFY)
        if (picked.isNotEmpty()) {
            val wave = artistWave(picked, src)
            if (wave.isNotEmpty()) return wave
        }
        if (after != null && ScWaveSource.Related in src) {
            val r = similar(after)
            if (r.isNotEmpty()) return r
        }
        val likes = if (ScWaveSource.Likes in src || ScWaveSource.Related in src)
            runCatching { likedTracks("", 150) }.getOrDefault(emptyList()).shuffled() else emptyList()
        val mine = if (ScWaveSource.Likes in src) likes.take(12) else emptyList()
        val rel = if (ScWaveSource.Related in src) likes.take(3).flatMap { similar(it.id).take(10) }.shuffled() else emptyList()
        val hist = if (ScWaveSource.History in src) runCatching {
            val items = api("me/player/recently-played?limit=50").optJSONArray("items")
            (0 until (items?.length() ?: 0)).mapNotNull { toTrack(items?.optJSONObject(it)?.optJSONObject("track")) }
        }.getOrDefault(emptyList()).shuffled().take(12) else emptyList()
        val lists = if (ScWaveSource.Playlists in src) runCatching {
            playlists("").shuffled().take(3).flatMap { playlistTracks(it.ownerUid, it.kind).take(100).shuffled().take(8) }
        }.getOrDefault(emptyList()).shuffled() else emptyList()

        val groups = listOf(mine, rel, hist, lists).filter { it.isNotEmpty() }.map { it.iterator() }
        val out = ArrayList<Track>()
        while (groups.any { it.hasNext() }) groups.forEach { if (it.hasNext()) out += it.next() }
        if (ScWaveSource.Popular in src || out.isEmpty()) {
            // Рекомендации — радио Spotify по случайному лайку; чарт SoundCloud только запасной вариант.
            val seed = likes.ifEmpty { runCatching { likedTracks("", 50) }.getOrDefault(emptyList()) }.randomOrNull()
            val top = seed?.let { runCatching { spotifyRadio(SpIds.raw(it.id)) }.getOrNull() }.orEmpty()
                .ifEmpty { runCatching { chart() }.getOrDefault(emptyList()) }
                .shuffled()
            if (out.isEmpty()) out += top.take(30)
            else top.take(6).forEachIndexed { i, t -> out.add(minOf(out.size, 2 + i * 4), t) }
        }
        return out.distinctBy { it.id }
    }
    /** Волна по выбранным артистам: их популярные треки и треки похожих исполнителей. */
    private fun artistWave(picked: List<WaveArtist>, src: Set<ScWaveSource>): List<Track> {
        val own = ArrayList<Track>()
        val similar = ArrayList<Track>()
        picked.shuffled().take(6).forEach { a ->
            val o = runCatching { overview(a.id) }.getOrNull() ?: return@forEach
            own += topTracks(o).shuffled().take(6)
            o.optJSONObject("relatedContent")?.optJSONObject("relatedArtists")?.optJSONArray("items").objects()
                .shuffled().take(2).forEach { r ->
                    similar += runCatching { topTracks(overview(r.optString("uri").substringAfterLast(':'))) }
                        .getOrDefault(emptyList()).shuffled().take(3)
                }
        }
        val likes = if (!WaveArtists.strict && ScWaveSource.Likes in src)
            runCatching { likedTracks("", 100) }.getOrDefault(emptyList()).shuffled().take(10) else emptyList()
        return WaveArtists.mix(own, similar, likes)
    }

    override fun waveSettings(): WaveSettings = WaveSettings()
    override fun saveWaveSettings(s: WaveSettings) {}
    override fun waveTrackStarted(trackId: String, batchId: String?, station: String) {}
    override fun waveStarted(station: String) {}

    override fun search(query: String): List<Track> {
        if (query.isBlank()) return emptyList()
        return orRest({
            searchItems("searchTracks", "b02683192a98dde7966b5e6655a79eeb62713eab703eda9902c932818dd52751", "tracksV2", query)
                .mapNotNull { pathfinderTrack(it, it.optString("uri")) }
        }) {
            val q = java.net.URLEncoder.encode(query.trim(), "UTF-8")
            api("search?type=track&limit=30&q=$q").optJSONObject("tracks")?.optJSONArray("items").objects().mapNotNull { toTrack(it) }
        }
    }

    override fun searchArtists(query: String): List<ArtistInfo> {
        if (query.isBlank()) return emptyList()
        return searchItems("searchArtists", "7bf95d754fdbe32c8b161fbbe54d1ae50974900df4dce4c8f1afcbcad153224d", "artists", query)
            .mapNotNull { a ->
                val id = a.optString("uri").substringAfterLast(':')
                val name = a.optJSONObject("profile")?.optString("name").orEmpty()
                if (id.isBlank() || name.isBlank()) null
                else ArtistInfo(SpIds.PREFIX + id, name, image(a.optJSONObject("visuals")?.optJSONObject("avatarImage")))
            }
    }

    override fun searchAlbums(query: String): List<AlbumInfo> {
        if (query.isBlank()) return emptyList()
        return searchItems("searchAlbums", "202cb3305e31e5a0767ba7925f28bd728cf8f8b0217e6da43909056071cd70e9", "albumsV2", query)
            .mapNotNull { albumOf(it) }
    }
    override fun searchPodcasts(query: String): List<AlbumInfo> = emptyList()
    override fun podcastsLanding(): List<AlbumInfo> = emptyList()

    override fun streamUrl(trackId: String): String {
        // Найденная загрузка может быть закрыта в регионе: тогда берётся следующая подходящая (до 6 попыток).
        repeat(6) {
            val sc = match(trackId)
            try {
                return soundCloud.streamUrl(sc)
            } catch (e: IOException) {
                if (e.message?.contains("not available in your area") != true) throw e
                regionBlocked.add(sc)
                matches.remove(trackId)
            }
        }
        error("Spotify: все найденные версии трека закрыты в вашем регионе")
    }
    override fun downloadUrl(trackId: String): String = unsupported()

    override fun artist(id: String): ArtistInfo {
        val o = overview(id)
        val profile = o.optJSONObject("profile")
        val stats = o.optJSONObject("stats")
        return ArtistInfo(
            id = SpIds.PREFIX + SpIds.raw(id),
            name = profile?.optString("name").orEmpty(),
            coverUri = image(o.optJSONObject("visuals")?.optJSONObject("avatarImage")),
            tracks = topTracks(o),
            albums = releases(o),
            monthlyListeners = stats?.optLong("monthlyListeners") ?: 0L,
            followers = stats?.optLong("followers") ?: 0L,
            description = profile?.optJSONObject("biography")?.optString("text").orEmpty().replace(Regex("<[^>]+>"), ""),
        )
    }
    override fun artistRecentAlbums(id: String): List<AlbumInfo> = releases(overview(id))
    override fun artistAllTracks(id: String): List<Track> = topTracks(overview(id))

    override fun album(id: String): AlbumInfo {
        val raw = SpIds.raw(id)
        val vars = JSONObject().put("uri", "spotify:album:$raw").put("locale", "").put("offset", 0).put("limit", 300)
        val d = pf("getAlbum", vars, "0b6ce3511e1b02e4a40fa95440f992acbe85080eb308af9194322d708fc1914f").getJSONObject("albumUnion")
        val info = albumOf(d, "spotify:album:$raw") ?: error("Spotify: альбом не найден")
        val tracks = d.optJSONObject("tracksV2")?.optJSONArray("items").objects().mapNotNull { item ->
            val t = item.optJSONObject("track") ?: return@mapNotNull null
            pathfinderTrack(t, t.optString("uri"))
                ?.copy(albumId = info.id, albumTitle = info.title, coverUri = info.coverUri, year = info.year)
                ?.also { known[it.id] = it }
        }
        return info.copy(tracks = tracks, trackCount = tracks.size)
    }

    override fun likedAlbums(uid: String): List<AlbumInfo> {
        val vars = JSONObject()
            .put("filters", JSONArray().put("Albums")).put("order", JSONObject.NULL).put("textFilter", "")
            .put("features", JSONArray()).put("limit", 50).put("offset", 0).put("flatten", true)
            .put("expandedFolders", JSONArray()).put("folderUri", JSONObject.NULL).put("includeFoldersWhenFlattening", false)
        return pf("libraryV3", vars, "390c78e5b951029bad359785e69b07b536a509c581cbcd0aded5e5067f187455", "973e511ca44261fda7eebac8b653155e7caee3675abb4fb110cc1b8c78b091c3")
            .getJSONObject("me").getJSONObject("libraryV3").optJSONArray("items").objects()
            .mapNotNull { val w = it.optJSONObject("item"); albumOf(w?.optJSONObject("data"), w?.optString("_uri").orEmpty()) }
    }
    override fun likeAlbum(uid: String, albumId: String) = setSaved("spotify:album:${SpIds.raw(albumId)}", true)
    override fun unlikeAlbum(uid: String, albumId: String) = setSaved("spotify:album:${SpIds.raw(albumId)}", false)

    /** Чарт — официальный плейлист «Top 50 — Global». */
    override fun chart(): List<Track> = pathfinderTracks("37i9dQZEVXbMDoHDwVN2tF", 50)
    override fun trackLyrics(trackId: String, synced: Boolean): String? = null
    override fun musicHistory(limit: Int): List<Track> = emptyList()
    override fun musicHistoryFull(limit: Int): RemoteHistory = RemoteHistory(emptyList(), emptyList())
    override fun trackInfo(t: Track): TrackInfo = unsupported()
}
