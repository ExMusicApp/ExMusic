package app.ymusic.m3e.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/** Артист, выбранный для настройки ExWave. */
data class WaveArtist(val provider: String, val id: String, val name: String, val cover: String?)

/** «Любимые артисты» ExWave (SharedPreferences «wave_artists»): по ним собирается волна SoundCloud и Spotify. */
object WaveArtists {
    private var prefs: SharedPreferences? = null

    var all: List<WaveArtist> by mutableStateOf(emptyList())
        private set

    /** Только выбранные артисты и похожие на них, без примеси лайков и истории. */
    var strict: Boolean by mutableStateOf(false)
        private set

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("wave_artists", Context.MODE_PRIVATE)
        prefs = p
        strict = p.getBoolean("strict", false)
        all = runCatching {
            val a = JSONArray(p.getString("list", "[]"))
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                WaveArtist(o.getString("p"), o.getString("id"), o.getString("name"), o.optString("cover").ifBlank { null })
            }
        }.getOrDefault(emptyList())
    }

    fun list(provider: Provider): List<WaveArtist> = all.filter { it.provider == provider.id }

    fun save(artists: List<WaveArtist>, onlyThem: Boolean) {
        all = artists
        strict = onlyThem
        val a = JSONArray()
        artists.forEach { a.put(JSONObject().put("p", it.provider).put("id", it.id).put("name", it.name).put("cover", it.cover ?: "")) }
        prefs?.edit()?.putString("list", a.toString())?.putBoolean("strict", onlyThem)?.apply()
    }

    /** Два трека выбранных артистов, один похожий; изредка — лайк. */
    fun mix(own: List<Track>, similar: List<Track>, likes: List<Track>): List<Track> {
        val a = own.shuffled().iterator()
        val b = similar.shuffled().iterator()
        val c = likes.iterator()
        val out = ArrayList<Track>()
        while (a.hasNext() || b.hasNext()) {
            if (a.hasNext()) out += a.next()
            if (a.hasNext()) out += a.next()
            if (b.hasNext()) out += b.next()
            if (c.hasNext()) out += c.next()
        }
        return out.distinctBy { it.id }.take(50)
    }
}
