package app.ymusic.m3e.data

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/*
 * «Распаковка 2026» — персональные итоги года Яндекс Музыки.
 *
 * Страница итогов у Яндекса получает слайды одним запросом `recap-slides/special/unboxing2026` и сама рисует их из JSON.
 * Здесь тот же JSON разбирается в простую модель, а экран (ui/Unboxing.kt) рисует её своими средствами в Material 3 Expressive.
 * Видеофоны и картинки-маски Яндекса не используются: у каждого слайда свой цвет и выразительные формы M3E.
 */

/** Где стоит содержимое слайда по вертикали (как в оформлении Яндекса). */
internal enum class UnboxAlign { Top, Center, Bottom }

/** Кусок составного слайда: текст, счётчик или картинки, в том порядке, в каком они идут в слайде. */
internal sealed interface UnboxBlock {
    /** [size] — кегль из оформления Яндекса (sp): по нему выбирается ступень шкалы M3. [headline] — шрифт заголовков, а не подписи. */
    data class Text(val text: String, val size: Float, val headline: Boolean) : UnboxBlock

    /** Число, которое «набегает» при показе слайда (минуты прослушивания). */
    data class Counter(val value: Long) : UnboxBlock

    /** Одна картинка (обложка трека, подкаста, фото артиста). [wide] — прямоугольная, а не вырезанная в фигуру. */
    data class Photo(val image: String, val wide: Boolean) : UnboxBlock

    /** Несколько картинок рядом. */
    data class Photos(val images: List<String>) : UnboxBlock
}

/** Строка рейтинга: название, подпись (исполнитель) и обложка. */
internal data class UnboxEntry(val title: String, val subtitle: String?, val image: String?)

/** Пара «заголовок — крупная подпись» на итоговом слайде. */
internal data class UnboxTextPair(val title: String, val subtitle: String)

internal sealed interface UnboxContent {
    /** Составной слайд: тексты, счётчик, обложки. */
    data class Blocks(val align: UnboxAlign, val blocks: List<UnboxBlock>) : UnboxContent

    /** Топ-5: артисты, треки. [numbered] — показывать места. */
    data class Ranking(val header: String, val items: List<UnboxEntry>, val numbered: Boolean) : UnboxContent

    /** «Грин флаг» и «но есть нюанс». */
    data class Flags(val header: String, val items: List<UnboxEntry>) : UnboxContent

    /** Один артист на весь экран. [name] — имя под фото. */
    data class Entity(val title: String, val name: String?, val image: String?) : UnboxContent

    /** Итоговая «обложка года»: три строки и картинки героев. */
    data class Collage(val lines: List<UnboxTextPair>, val images: List<String>) : UnboxContent
}

internal enum class UnboxActionKind { Share, Link }

/** Кнопка слайда: «Поделиться» или ссылка («Слушать», «Забрать кешбэк»). */
internal data class UnboxAction(val kind: UnboxActionKind, val title: String, val message: String? = null, val url: String? = null)

internal data class UnboxSlide(
    val id: String,
    val content: UnboxContent,
    val action: UnboxAction?,
    /** Треки «трейлера» слайда: те, что Яндекс играет под слайдом. Их можно включить в плеере приложения. */
    val tracks: List<Track>,
    /** Мелкий юридический текст (реклама) внизу слайда. */
    val disclaimer: String?,
)

internal data class UnboxStory(val slides: List<UnboxSlide>)

/** JSON-строка, если она есть и не «null». */
private fun JSONObject.str(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() && it != "null" }

/**
 * Адрес картинки Яндекса с нужным размером. В JSON вместо размера стоит `%%`, а набор допустимых размеров у каждого
 * хранилища свой (get-music-content, get-music-misc, get-yapic), поэтому берётся ближайший допустимый.
 */
internal fun unboxImageUrl(raw: String, px: Int): String {
    val full = if (raw.startsWith("http")) raw else "https://" + raw.removePrefix("//")
    if (!full.contains("%%")) return full
    fun near(list: List<Int>): Int = list.minByOrNull { abs(it - px) } ?: px
    fun sq(n: Int) = "${n}x$n"
    val ns = Regex("^https://[^/]+/([^/]+)/").find(full)?.groupValues?.get(1)
    val token = when (ns) {
        "get-music-content" -> "m" + sq(near(listOf(30, 40, 50, 70, 75, 80, 100, 150, 160, 200, 260, 300, 400, 460, 520, 600, 700, 800, 1000)))
        "get-music-misc" -> "m" + sq(near(listOf(30, 40, 50, 75, 80, 100, 150, 160, 200, 300, 400, 460, 600, 700, 800, 1000)))
        "get-yapic" -> sq(near(listOf(24, 40, 44, 48, 60, 80, 88, 100, 108, 120, 132, 144, 200, 210, 216, 240, 288, 300, 320, 360, 432, 576)))
        else -> "m" + sq(near(listOf(100, 200, 400, 600, 800)))
    }
    return full.replace("%%", token)
}

internal object UnboxingParser {
    /** Разбирает ответ `recap-slides/special/unboxing2026`. Слайды, которые не удалось разобрать, пропускаются. */
    fun parse(json: String): UnboxStory {
        val top = JSONObject(json)
        // Мобильный API оборачивает ответ в {"result": …}, веб-версия отдаёт его как есть.
        val root = top.optJSONObject("result") ?: top
        val arr = root.optJSONArray("slides") ?: error("В ответе нет слайдов")
        val slides = (0 until arr.length()).mapNotNull { i -> runCatching { slide(arr.getJSONObject(i)) }.getOrNull() }
        if (slides.isEmpty()) error("Итоги пусты: ${describe(arr)}")
        return UnboxStory(slides)
    }

    /** Коротко о том, что пришло: сколько слайдов, какие у них типы содержимого и поля первого слайда (для диагностики). */
    private fun describe(arr: JSONArray): String {
        val types = (0 until arr.length()).map { i ->
            val c = arr.optJSONObject(i)?.optJSONObject("content")
            c?.optString("type")?.ifBlank { "?" } ?: "нет content"
        }.groupingBy { it }.eachCount().entries.joinToString { "${it.key}×${it.value}" }
        val keys = arr.optJSONObject(0)?.keys()?.asSequence()?.joinToString(",").orEmpty()
        return "слайдов ${arr.length()} ($types); поля 1-го: $keys"
    }

    private fun slide(o: JSONObject): UnboxSlide? {
        val content = o.optJSONObject("content") ?: return null // слайды только с видео в нативном виде пустые — пропускаем
        val data = content.optJSONObject("data") ?: return null
        val parsed: UnboxContent = when (content.optString("type")) {
            "COMPOSITE_CONTENT_STORIES" -> blocks(data)
            "STATS_STORIES" -> ranking(data)
            "FLAGS_STORIES" -> flags(data)
            "FULLSCREEN_ENTITY_STORIES" -> entity(data)
            "COLLAGE_STORIES" -> collage(data)
            else -> null
        } ?: return null
        return UnboxSlide(
            id = o.optString("id"),
            content = parsed,
            action = action(o.optJSONObject("button")),
            tracks = trailerTracks(o),
            disclaimer = data.optJSONObject("disclaimer")?.str("text") ?: content.optJSONObject("disclaimer")?.str("text"),
        )
    }

    private fun blocks(data: JSONObject): UnboxContent? {
        val arr = data.optJSONArray("blocks") ?: return null
        val list = (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { block(it) } }
        if (list.isEmpty()) return null
        val align = when (data.optString("verticalAlignment")) {
            "TOP" -> UnboxAlign.Top
            "BOTTOM" -> UnboxAlign.Bottom
            else -> UnboxAlign.Center
        }
        return UnboxContent.Blocks(align, list)
    }

    private fun block(b: JSONObject): UnboxBlock? {
        when (b.optString("type")) {
            "TEXT" -> {
                val text = b.str("text")?.trim() ?: return null
                val st = b.optJSONObject("textStyle")
                val fs = st?.optJSONObject("fontSize")
                val size = if (fs != null && fs.optString("type") == "AUTO") fs.optDouble("max", 24.0) else (fs?.optDouble("value", 18.0) ?: 18.0)
                return UnboxBlock.Text(text, size.toFloat(), headline = st?.optString("font") != "YS_MEDIUM")
            }
            "COUNTER" -> return UnboxBlock.Counter(b.optLong("value"))
            "IMAGE" -> {
                val img = b.optJSONObject("image") ?: return null
                val cover = img.str("cover") ?: return null
                return UnboxBlock.Photo(cover, wide = img.optString("shape") == "RECTANGLE")
            }
            "IMAGE_GROUP" -> {
                val arr = b.optJSONArray("images") ?: return null
                val covers = (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.str("cover") }
                return if (covers.isEmpty()) null else UnboxBlock.Photos(covers)
            }
        }
        return null
    }

    private fun entries(arr: JSONArray?): List<UnboxEntry> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val it = arr.optJSONObject(i) ?: return@mapNotNull null
            val title = it.str("title") ?: return@mapNotNull null
            // В «рейтингах» image — объект {cover, …}, в «флагах» — просто адрес.
            val image = it.optJSONObject("image")?.str("cover") ?: it.str("image")
            UnboxEntry(title, it.str("subtitle"), image)
        }
    }

    private fun ranking(data: JSONObject): UnboxContent? {
        val items = entries(data.optJSONArray("items")).take(5)
        if (items.isEmpty()) return null
        return UnboxContent.Ranking(data.str("header").orEmpty(), items, numbered = data.optBoolean("showOrder", true))
    }

    private fun flags(data: JSONObject): UnboxContent? {
        val items = entries(data.optJSONArray("items"))
        if (items.isEmpty()) return null
        return UnboxContent.Flags(data.str("header").orEmpty(), items)
    }

    private fun entity(data: JSONObject): UnboxContent? {
        val title = data.str("title") ?: return null
        return UnboxContent.Entity(title, data.str("subtitle"), data.optJSONObject("image")?.str("cover"))
    }

    private fun collage(data: JSONObject): UnboxContent? {
        val texts = data.optJSONArray("texts")
        val lines = if (texts == null) emptyList() else (0 until texts.length()).mapNotNull { i ->
            val t = texts.optJSONObject(i) ?: return@mapNotNull null
            val title = t.str("title") ?: return@mapNotNull null
            UnboxTextPair(title, t.str("subtitle").orEmpty())
        }
        if (lines.isEmpty()) return null
        // Слои-картинки Яндекса (SINGLE) — его оформление; героев года (трек и артист) в JSON отличает маска.
        val imgs = data.optJSONArray("images")
        val covers = if (imgs == null) emptyList() else (0 until imgs.length()).mapNotNull { i ->
            val img = imgs.optJSONObject(i)?.optJSONObject("image") ?: return@mapNotNull null
            if (img.optString("type") == "WITH_MASK") img.str("cover") else null
        }
        return UnboxContent.Collage(lines, covers.distinct())
    }

    private fun action(b: JSONObject?): UnboxAction? {
        if (b == null) return null
        val d = b.optJSONObject("data") ?: return null
        val title = d.str("title") ?: return null
        return when (b.optString("type")) {
            "SHARE" -> UnboxAction(UnboxActionKind.Share, title, message = d.str("message"))
            "SIMPLE" -> {
                val link = d.optJSONObject("action")?.str("weblink") ?: return null
                UnboxAction(UnboxActionKind.Link, title, url = link)
            }
            else -> null
        }
    }

    private fun trailerTracks(o: JSONObject): List<Track> {
        val arr = o.optJSONObject("trailer")?.optJSONArray("tracks") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i -> runCatching { track(arr.getJSONObject(i)) }.getOrNull() }
    }

    /** Трек в обычном формате API Яндекс Музыки (так же, как в списках треков приложения). */
    private fun track(t: JSONObject): Track? {
        if (!t.optBoolean("available", true) && !t.optBoolean("availableForPremiumUsers", false)) return null
        val id = t.opt("id")?.toString()?.takeIf { it.isNotBlank() } ?: return null
        val arts = t.optJSONArray("artists")
        val refs = if (arts == null) emptyList() else (0 until arts.length()).mapNotNull { i ->
            val a = arts.optJSONObject(i) ?: return@mapNotNull null
            val name = a.str("name") ?: return@mapNotNull null
            ArtistRef(a.opt("id")?.toString().orEmpty(), name, a.optJSONObject("cover")?.str("uri"))
        }
        val alb = t.optJSONArray("albums")?.optJSONObject(0)
        return Track(
            id = id,
            albumId = alb?.opt("id")?.toString(),
            title = t.optString("title"),
            artists = refs.joinToString(", ") { it.name },
            coverUri = t.str("coverUri") ?: alb?.str("coverUri") ?: t.str("ogImage"),
            durationMs = t.optLong("durationMs"),
            artistRefs = refs,
            albumTitle = alb?.str("title"),
            explicit = t.optString("contentWarning") == "explicit",
            year = alb?.optInt("year") ?: 0,
            genre = alb?.str("genre"),
            version = t.str("version"),
        )
    }
}

internal object UnboxingRepo {
    private const val PATH = "/recap-slides/special/unboxing2026"

    // Формат слайдов зависит от клиента, который назвался в заголовке: веб-страница Яндекса получает тот, что описан в парсере.
    // Пробуем по очереди веб-клиент и мобильный на обоих хостах API и берём первый ответ, из которого получились слайды.
    private val ATTEMPTS = listOf(
        "https://api.music.yandex.net" to "YandexMusicWebNext/1.0.0",
        "https://api.music.yandex.ru" to "YandexMusicWebNext/1.0.0",
        "https://api.music.yandex.net" to "YandexMusicAndroid/24023621",
    )

    // Итоги за год не меняются от открытия к открытию, поэтому свежие данные хранятся до выхода из приложения (для своего токена).
    @Volatile private var cache: Pair<String?, UnboxStory>? = null

    fun forget() { cache = null }

    /** Итоги аккаунта с сервера. Если сервер их не отдал (нет сети, токен без доступа, формат изменился) — исключение. Вызывать не из главного потока. */
    fun load(http: OkHttpClient, token: String?): UnboxStory {
        cache?.takeIf { it.first == token }?.let { return it.second }
        val story = runCatching { fetch(http, token ?: error("Нет токена")) }
            .onFailure { AppLog.w("Unboxing", "итоги с сервера не получены", it) }
            .getOrThrow()
        cache = token to story
        return story
    }

    private fun fetch(http: OkHttpClient, token: String): UnboxStory {
        val errors = ArrayList<String>()
        for ((host, client) in ATTEMPTS) {
            val label = host.removePrefix("https://api.music.") + " " + client.substringBefore('/')
            val r = runCatching {
                val req = Request.Builder().url(host + PATH)
                    .header("Authorization", "OAuth $token")
                    .header("X-Yandex-Music-Client", client)
                    .header("X-Yandex-Music-Without-Invocation-Info", "1")
                    .header("Accept-Language", "ru")
                    .build()
                http.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("HTTP ${resp.code}: ${text.take(120)}")
                    runCatching { UnboxingParser.parse(text) }.getOrElse {
                        AppLog.w("Unboxing", "$label: ответ не разобран, начало: ${text.take(600)}", it)
                        throw it
                    }
                }
            }
            r.getOrNull()?.let { return it }
            errors += "$label — ${r.exceptionOrNull()?.message}"
        }
        error(errors.joinToString("\n"))
    }
}
