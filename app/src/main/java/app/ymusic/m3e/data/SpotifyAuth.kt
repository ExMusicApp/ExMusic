package app.ymusic.m3e.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Профиль Spotify: то, что показывается в списке аккаунтов и в профиле. */
data class SpProfile(
    val id: String,
    val name: String,
    val avatarUrl: String?,
)

/**
 * Вход в Spotify через страницу сайта в WebView: после входа Spotify выставляет куки (главная — sp_dc), они и есть сессия.
 * Куки сохраняются в [TokenStore] и по ним при каждом запуске заново берётся профиль (ник и аватар):
 * сначала токен веб-плеера со страницы open.spotify.com, затем /v1/me.
 */
object SpotifyAuth {
    /** Страница входа; после успешного входа Spotify возвращает на open.spotify.com. */
    const val WEB_LOGIN_URL = "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F"

    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private val COOKIE_URLS = listOf("https://open.spotify.com", "https://accounts.spotify.com", "https://www.spotify.com")

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    /** Ключ аккаунта в [TokenStore]: стабильный (по куки sp_dc), настоящие куки хранятся отдельно. */
    fun accountKey(cookies: String): String {
        val dc = cookieValue(cookies, "sp_dc") ?: cookies
        val h = MessageDigest.getInstance("SHA-256").digest(dc.toByteArray(Charsets.UTF_8))
        return "sp_" + h.joinToString("") { "%02x".format(it) }.take(20)
    }

    fun cookieValue(cookies: String, name: String): String? =
        cookies.split(';').map { it.trim() }.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')?.takeIf { it.isNotBlank() }

    /** Есть ли в куках сессия (sp_dc). */
    fun hasSession(cookies: String?): Boolean = !cookies.isNullOrBlank() && cookieValue(cookies, "sp_dc") != null

    /** Куки Spotify из WebView одной строкой «имя=значение; …» (для open.spotify.com и accounts.spotify.com). */
    fun webCookies(): String {
        val cm = android.webkit.CookieManager.getInstance()
        val map = LinkedHashMap<String, String>()
        COOKIE_URLS.forEach { u ->
            cm.getCookie(u)?.split(';')?.forEach { part ->
                val p = part.trim()
                val n = p.substringBefore('=', "")
                if (n.isNotBlank()) map[n] = p.substringAfter('=', "")
            }
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    /** Стирает куки Spotify в WebView: следующий вход начнётся с чистой страницы (и выбор другого аккаунта возможен). */
    fun clearWebCookies() {
        val cm = android.webkit.CookieManager.getInstance()
        COOKIE_URLS.forEach { u ->
            cm.getCookie(u)?.split(';')?.forEach { part ->
                val n = part.trim().substringBefore('=', "")
                if (n.isNotBlank()) {
                    cm.setCookie(u, "$n=; Max-Age=0; Path=/")
                    cm.setCookie(u, "$n=; Max-Age=0; Path=/; Domain=.spotify.com")
                }
            }
        }
        cm.flush()
    }

    /** UA браузера телефона без меток WebView — для видимой страницы входа (десктопный UA ломает её вёрстку). */
    fun mobileUserAgent(platform: String): String =
        platform.replace("; wv", "").replace(Regex("""Version/\d+\.\d+\s*"""), "")

    private fun get(url: String, cookies: String?, bearer: String? = null, accept: String = "application/json"): String {
        val b = Request.Builder().url(url).header("User-Agent", UA).header("Accept", accept).header("Accept-Language", "en")
        // Без этих заголовков api.spotify.com отвечает на токен веб-плеера 429.
        if (url.startsWith("https://api.spotify.com/") || url.startsWith(SPCLIENT)) {
            b.header("app-platform", "WebPlayer").header("Origin", "https://open.spotify.com").header("Referer", "https://open.spotify.com/")
            clientToken()?.let { b.header("Client-Token", it) }
        }
        if (!cookies.isNullOrBlank()) b.header("Cookie", cookies)
        if (!bearer.isNullOrBlank()) b.header("Authorization", "Bearer $bearer")
        http.newCall(b.build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}: ${body.take(160)}")
            return body
        }
    }

    @Volatile private var cached: Triple<String, String, Long>? = null // куки, токен, до какого времени годен
    @Volatile private var clientId: String? = null
    @Volatile private var cachedClientToken: Pair<String, Long>? = null // client-token, до какого времени годен

    fun forgetToken() { cached = null; cachedClientToken = null }

    /** Перехватывает ответ /api/token, которым веб-плеер получает свой токен. */
    private const val TOKEN_HOOK = """(function () {
      if (window.__exTokenHook) return;
      window.__exTokenHook = true;
      var send = function (b) { try { ExTokenBridge.onToken(b); } catch (e) {} };
      var isToken = function (u) { return String(u).indexOf('/api/token') !== -1; };
      var f = window.fetch;
      if (f) window.fetch = function (input) {
        var url = (input && input.url) ? input.url : input;
        var r = f.apply(this, arguments);
        if (isToken(url)) r.then(function (res) { res.clone().text().then(send); }).catch(function () {});
        return r;
      };
      var open = XMLHttpRequest.prototype.open;
      XMLHttpRequest.prototype.open = function (m, u) {
        var x = this;
        if (isToken(u)) x.addEventListener('load', function () { send(x.responseText); });
        return open.apply(this, arguments);
      };
    })();"""

    private class TokenBridge(val onPayload: (String) -> Unit) {
        @android.webkit.JavascriptInterface
        fun onToken(payload: String?) { payload?.let(onPayload) }
    }

    /**
     * Токен веб-плеера: open.spotify.com грузится в скрытом WebView с куками аккаунта, токен берётся из ответа
     * /api/token (запасной вариант — заголовок Authorization запросов страницы). Блокирует поток — не из главного.
     */
    @Synchronized
    fun webToken(cookies: String): String {
        cached?.let { (c, t, until) -> if (c == cookies && System.currentTimeMillis() < until) return t }
        check(android.os.Looper.myLooper() != android.os.Looper.getMainLooper())
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val latch = java.util.concurrent.CountDownLatch(1)
        var token: String? = null
        var fallback: String? = null
        var expiresAt = 0L
        var web: android.webkit.WebView? = null
        main.post {
            runCatching {
                val cm = android.webkit.CookieManager.getInstance()
                cookieValue(cookies, "sp_dc")?.let {
                    listOf("https://open.spotify.com", "https://accounts.spotify.com").forEach { u ->
                        cm.setCookie(u, "sp_dc=$it; Domain=.spotify.com; Path=/; Secure; HttpOnly")
                    }
                    cm.flush()
                }
                // Иначе плеер берёт токен из своего хранилища и /api/token не запрашивает.
                android.webkit.WebStorage.getInstance().deleteOrigin("https://open.spotify.com")
                web = android.webkit.WebView(app.ymusic.m3e.App.instance).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.userAgentString = UA
                    cm.setAcceptThirdPartyCookies(this, true)
                    addJavascriptInterface(TokenBridge { payload ->
                        runCatching {
                            val o = JSONObject(payload)
                            val t = o.optString("accessToken")
                            // Анонимный токен появляется, пока куки не применились, — ждём настоящий.
                            if (t.isNotBlank() && !o.optBoolean("isAnonymous")) {
                                clientId = o.optString("clientId").takeIf { it.isNotBlank() }
                                expiresAt = o.optLong("accessTokenExpirationTimestampMs")
                                token = t
                                latch.countDown()
                            }
                        }
                    }, "ExTokenBridge")
                    webViewClient = object : android.webkit.WebViewClient() {
                        override fun onPageStarted(view: android.webkit.WebView, url: String?, favicon: android.graphics.Bitmap?) {
                            view.evaluateJavascript(TOKEN_HOOK, null)
                        }

                        override fun onPageFinished(view: android.webkit.WebView, url: String?) {
                            view.evaluateJavascript(TOKEN_HOOK, null)
                        }

                        override fun shouldInterceptRequest(
                            view: android.webkit.WebView, request: android.webkit.WebResourceRequest,
                        ): android.webkit.WebResourceResponse? {
                            if (request.url.host.orEmpty().endsWith(".spotify.com")) {
                                val h = request.requestHeaders.entries.firstOrNull { it.key.equals("authorization", true) }?.value
                                if (h != null && h.startsWith("Bearer ") && h.length > 40) fallback = h.removePrefix("Bearer ")
                            }
                            return null
                        }
                    }
                    loadUrl("https://open.spotify.com/")
                }
            }.onFailure { latch.countDown() }
        }
        latch.await(20, TimeUnit.SECONDS)
        main.post { web?.removeJavascriptInterface("ExTokenBridge"); web?.stopLoading(); web?.destroy() }
        val now = System.currentTimeMillis()
        token?.let { t ->
            val until = if (expiresAt > now) expiresAt - 30_000 else now + 50 * 60_000L
            cached = Triple(cookies, t, until)
            return t
        }
        // Запасной токен мог быть анонимным, поэтому не кэшируем.
        return fallback ?: throw IOException("Spotify не отдал токен сессии")
    }

    /** Второй токен веб-плеера (заголовок Client-Token). null — запрос уйдёт без него. */
    @Synchronized
    private fun clientToken(): String? {
        val now = System.currentTimeMillis()
        cachedClientToken?.let { (t, until) -> if (now < until) return t }
        val id = clientId ?: return null
        return runCatching {
            var deviceId: String? = null
            val html = http.newCall(Request.Builder().url("https://open.spotify.com").header("User-Agent", UA).build()).execute().use { r ->
                deviceId = r.headers("Set-Cookie").firstNotNullOfOrNull { Regex("sp_t=([^;]+)").find(it)?.groupValues?.get(1) }
                r.body?.string().orEmpty()
            }
            val config = Regex("""<script id="appServerConfig" type="text/plain">([^<]+)</script>""").find(html)!!.groupValues[1]
            val version = JSONObject(String(android.util.Base64.decode(config, android.util.Base64.DEFAULT))).getString("clientVersion")
            val sdk = JSONObject()
                .put("device_brand", "unknown").put("device_model", "unknown")
                .put("os", "android").put("os_version", android.os.Build.VERSION.RELEASE.orEmpty())
                .put("device_id", deviceId ?: java.util.UUID.randomUUID().toString())
                .put("device_type", "smartphone")
            val payload = JSONObject().put(
                "client_data",
                JSONObject().put("client_version", version).put("client_id", id).put("js_sdk_data", sdk),
            )
            // Именно байты: со строкой OkHttp допишет charset, и clienttoken ответит 400.
            val request = Request.Builder()
                .url("https://clienttoken.spotify.com/v1/clienttoken")
                .post(payload.toString().toByteArray(Charsets.UTF_8).toRequestBody("application/json".toMediaType()))
                .header("Accept", "application/json").header("User-Agent", UA)
                .build()
            http.newCall(request).execute().use { r ->
                val g = JSONObject(r.body?.string().orEmpty()).getJSONObject("granted_token")
                val t = g.getString("token")
                cachedClientToken = t to now + (g.optLong("expires_after_seconds", 3600) - 30) * 1000
                t
            }
        }.getOrNull()
    }

    private const val SPCLIENT = "https://spclient.wg.spotify.com/"

    /** GET к api.spotify.com с токеном аккаунта; на 401 токен берётся заново. */
    fun api(cookies: String, path: String): JSONObject = authorized(cookies, "https://api.spotify.com/v1/$path")

    /** GET к внутреннему API веб-плеера: радио по треку и состав плейлиста. */
    fun spclient(cookies: String, path: String): JSONObject = authorized(cookies, SPCLIENT + path)

    /** Запрос к API веб-плеера по сохранённому хешу операции. */
    fun pathfinder(cookies: String, operation: String, hash: String, variables: JSONObject): JSONObject {
        val body = JSONObject().put("operationName", operation).put("variables", variables).put(
            "extensions", JSONObject().put("persistedQuery", JSONObject().put("version", 1).put("sha256Hash", hash)),
        ).toString()
        val b = Request.Builder().url("https://api-partner.spotify.com/pathfinder/v2/query")
            .post(body.toRequestBody("application/json".toMediaType()))
            .header("User-Agent", UA).header("Accept", "application/json").header("app-platform", "WebPlayer")
            .header("Origin", "https://open.spotify.com").header("Referer", "https://open.spotify.com/")
            .header("Authorization", "Bearer ${webToken(cookies)}")
        clientToken()?.let { b.header("Client-Token", it) }
        http.newCall(b.build()).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}: ${text.take(160)}")
            return JSONObject(text)
        }
    }

    private fun authorized(cookies: String, url: String): JSONObject {
        return JSONObject(
            try {
                get(url, null, bearer = webToken(cookies))
            } catch (e: IOException) {
                if (e.message?.startsWith("HTTP 401") != true) throw e
                forgetToken()
                get(url, null, bearer = webToken(cookies))
            },
        )
    }

    /** Из вставленного пользователем: «sp_dc=…», строка куки или само значение sp_dc. */
    fun parsePasted(text: String): String? {
        val t = text.trim()
        val v = Regex("""sp_dc[=\s:"]+([A-Za-z0-9_\-]{60,})""").find(t)?.groupValues?.get(1)
            ?: t.takeIf { it.matches(Regex("""[A-Za-z0-9_\-]{60,}""")) }
        return v?.let { "sp_dc=$it" }
    }

    /**
     * Профиль по кукам. [presetToken] — токен, который уже достала страница в WebView (если получилось).
     * Ошибка «HTTP 401…» — сессия недействительна (нужно войти заново); любая другая — временная.
     */
    fun fetchProfile(cookies: String, presetToken: String? = null): SpProfile {
        if (!hasSession(cookies)) throw IOException("HTTP 401: в Spotify не выполнен вход")
        // Ник и аватар — из API веб-плеера: /v1/me на этот токен часто отвечает 429.
        runCatching { webProfile(cookies) }.getOrNull()?.let { return it }
        val preset = presetToken?.takeIf { it.isNotBlank() }
        val o = if (preset != null) JSONObject(get("https://api.spotify.com/v1/me", null, bearer = preset)) else api(cookies, "me")
        val id = o.optString("id")
        if (id.isBlank()) throw IOException("Spotify не вернул профиль")
        val images = o.optJSONArray("images")
        // Берём самую большую картинку (обычно последняя в списке).
        var best: String? = null
        var bestW = -1
        if (images != null) for (i in 0 until images.length()) {
            val im = images.optJSONObject(i) ?: continue
            val u = im.optString("url").takeIf { it.isNotBlank() } ?: continue
            val w = im.optInt("width", 0)
            if (best == null || w >= bestW) { best = u; bestW = w }
        }
        val name = if (o.isNull("display_name")) "" else o.optString("display_name")
        return SpProfile(id = id, name = name.ifBlank { id }, avatarUrl = best)
    }

    private fun webProfile(cookies: String): SpProfile? {
        val p = pathfinder(
            cookies, "profileAttributes", "08ffb4730af3746e04a8301396f20875dbbce10c75243803091a9274eacc8ac0", JSONObject(),
        ).optJSONObject("data")?.optJSONObject("me")?.optJSONObject("profile") ?: return null
        val id = p.optString("username").ifBlank { p.optString("uri").substringAfterLast(':') }
        if (id.isBlank()) return null
        val sources = p.optJSONObject("avatar")?.optJSONArray("sources")
        val avatar = (0 until (sources?.length() ?: 0)).mapNotNull { sources?.optJSONObject(it) }
            .maxByOrNull { it.optInt("width") }?.optString("url")?.takeIf { it.isNotBlank() }
        return SpProfile(id = id, name = p.optString("name").ifBlank { id }, avatarUrl = avatar)
    }

    fun friendlyError(e: Throwable): String {
        val m = e.message.orEmpty()
        return when {
            m.startsWith("HTTP 401") || m.startsWith("HTTP 403") -> "Spotify не принял сессию. Войдите ещё раз"
            e is java.net.UnknownHostException || e is java.net.SocketTimeoutException || e is java.net.ConnectException ->
                "Нет связи со Spotify. Проверьте интернет"
            m.isNotBlank() -> m
            else -> "Не удалось войти в Spotify"
        }
    }
}
