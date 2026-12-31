package app.ymusic.m3e.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ymusic.m3e.AppViewModel
import app.ymusic.m3e.R
import app.ymusic.m3e.data.SpotifyAuth
import androidx.compose.foundation.verticalScroll

/**
 * Вход в Spotify: страница входа Spotify открывается прямо в приложении (WebView). Когда вход пройден, Spotify выставляет куки сессии —
 * они забираются из WebView, сохраняются, и по ним загружается профиль (ник и аватар). Пароль приложение не видит.
 */
@Composable
internal fun SpotifyLoginPage(vm: AppViewModel, onBack: () -> Unit) {
    var accepted by rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (!accepted) {
        SpotifyDisclaimer { accepted = true }
        return
    }
    val ui by vm.spLogin.collectAsStateWithLifecycle()
    // Номер попытки: «Войти снова» пересоздаёт страницу. Куки прежней сессии стираются один раз на попытку (и не при повороте экрана).
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    @Suppress("UNUSED_VARIABLE")
    val started = rememberSaveable(attempt) { vm.spBeginLogin(); true }

    var browser by rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    fun back() { vm.spResetLogin(); onBack() }
    BackHandler { back() }

    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        when {
            ui.busy -> Column(
                Modifier.fillMaxSize().padding(horizontal = 28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text("Завершаем вход…", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            ui.error != null -> Column(
                Modifier.fillMaxSize().padding(horizontal = 28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Вход через Spotify", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(ui.error.orEmpty(), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { attempt++ },
                    modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().height(56.dp),
                    shape = rounded(28),
                ) { Text("Войти снова") }
            }

            browser -> SpotifyBrowserLogin(onCookies = { vm.spSubmitSession(it, null) }, onEmbedded = { browser = false })

            else -> SpotifyWebLogin(key = attempt, onSession = { cookies, token -> vm.spSubmitSession(cookies, token) })
        }
        if (!browser && !ui.busy && ui.error == null) {
            androidx.compose.material3.TextButton(onClick = { browser = true }, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                Text("Через браузер")
            }
        }
        IconButton(onClick = { back() }, modifier = Modifier.align(Alignment.TopStart).padding(4.dp)) {
            Icon(painterResource(R.drawable.ms_arrow_back), contentDescription = AppLang.tr("Назад"))
        }
    }
}

/** Вход через обычный браузер: человек копирует значение куки sp_dc и вставляет сюда. */
@Composable
private fun SpotifyBrowserLogin(onCookies: (String) -> Unit, onEmbedded: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var text by rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    val cookies = SpotifyAuth.parsePasted(text)
    Column(
        Modifier.fillMaxSize().padding(top = 56.dp).padding(horizontal = 28.dp)
            .verticalScroll(androidx.compose.foundation.rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Вход через браузер", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Text(
            "1. Откройте Spotify в браузере и войдите.\n" +
                "2. В инструментах разработчика (удобнее на компьютере) найдите куки open.spotify.com.\n" +
                "3. Скопируйте значение sp_dc и вставьте ниже. Никому его не передавайте: это доступ к аккаунту.",
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = {
            runCatching {
                ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(SpotifyAuth.WEB_LOGIN_URL)))
            }
        }) { Text("Открыть Spotify в браузере") }
        androidx.compose.material3.OutlinedTextField(
            value = text, onValueChange = { text = it }, label = { Text("sp_dc") },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp), maxLines = 3,
        )
        androidx.compose.material3.TextButton(onClick = { text = clipboard.getText()?.text.orEmpty() }) { Text("Вставить") }
        Button(onClick = { cookies?.let(onCookies) }, enabled = cookies != null) { Text("Войти") }
        androidx.compose.material3.TextButton(onClick = onEmbedded) { Text("Встроенное окно входа") }
    }
}

private val LOGIN_HOSTS = listOf("spotify.com", "scdn.co", "google.com", "gstatic.com", "facebook.com", "apple.com", "recaptcha.net")

/** WebView со страницей входа Spotify. Как только на open.spotify.com появилась сессия (куки sp_dc), отдаёт куки наружу. */
@Composable
private fun SpotifyWebLogin(key: Int, onSession: (cookies: String, token: String?) -> Unit) {
    androidx.compose.runtime.key(key) {
        AndroidView(
            modifier = Modifier.fillMaxSize().padding(top = 48.dp),
            factory = { ctx ->
                android.webkit.WebView(ctx).apply {
                    // Без MATCH_PARENT у страницы нулевая высота окна, и вёрстка Spotify схлопывается.
                    layoutParams = android.view.ViewGroup.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    setBackgroundColor(0xFF121212.toInt())
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    // Без меток WebView: некоторые страницы входа иначе считают WebView «не настоящим браузером».
                    settings.userAgentString = SpotifyAuth.mobileUserAgent(settings.userAgentString)
                    applyOplusRenderFix() // ColorOS: тот же баг пустой отрисовки WebView, что и при входе в VK
                    val cm = android.webkit.CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.setAcceptThirdPartyCookies(this, true)
                    var done = false
                    webViewClient = object : android.webkit.WebViewClient() {
                        // Только Spotify и его провайдеры входа; ссылки вида intent:// и чужие сайты не открываются.
                        override fun shouldOverrideUrlLoading(
                            view: android.webkit.WebView, request: android.webkit.WebResourceRequest,
                        ): Boolean {
                            if (!request.isForMainFrame) return false
                            val host = request.url.host.orEmpty().lowercase()
                            return request.url.scheme != "https" || LOGIN_HOSTS.none { host == it || host.endsWith(".$it") }
                        }

                        override fun onPageFinished(view: android.webkit.WebView, url: String?) {
                            view.kickRepaintOnOplus()
                            if (done) return
                            val host = runCatching { android.net.Uri.parse(url).host }.getOrNull().orEmpty()
                            if (host != "open.spotify.com") return
                            val cookies = SpotifyAuth.webCookies()
                            if (!SpotifyAuth.hasSession(cookies)) return
                            done = true
                            cm.flush()
                            view.visibility = android.view.View.GONE // чтобы веб-плеер не мелькал
                            onSession(cookies, null)
                        }
                    }
                    loadUrl(SpotifyAuth.WEB_LOGIN_URL)
                }
            },
            onRelease = { it.stopLoading(); it.destroy() },
        )
    }
}

/** Предупреждение перед входом: не закрывается ни «Назад», ни тапом мимо; галочка открывается через 3 секунды. */
@Composable
private fun SpotifyDisclaimer(onAccept: () -> Unit) {
    var left by rememberSaveable { mutableIntStateOf(3) }
    var checked by rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (left > 0) {
            kotlinx.coroutines.delay(1000)
            left--
        }
    }
    BackHandler {}
    androidx.compose.material3.AlertDialog(
        onDismissRequest = {},
        properties = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text("Прежде чем войти в Spotify") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "ExMusic — неофициальное приложение. Оно не связано со Spotify AB, не одобрено и не поддерживается ею.\n\n" +
                        "• Способ входа неофициальный и может нарушать Условия использования Spotify.\n" +
                        "• Spotify может ограничить, заблокировать или удалить ваш аккаунт, в том числе с платной подпиской.\n" +
                        "• Приложение получает куки вашей сессии (sp_dc). Это доступ к аккаунту: не передавайте их никому.\n" +
                        "• Музыка играет не из Spotify, а через найденные треки SoundCloud; часть треков может не найтись.\n" +
                        "• Вход может перестать работать в любой момент. Приложение предоставляется «как есть», без гарантий.\n\n" +
                        "Вы используете вход на свой страх и риск. В пределах, допустимых законом, разработчики не несут " +
                        "ответственности за блокировку аккаунта, потерю подписки, данных и другие последствия."
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = left == 0) { checked = !checked },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = { checked = it }, enabled = left == 0)
                    Text(if (left > 0) "Прочитайте… $left" else "Я прочитал(а) и принимаю риски")
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onAccept, enabled = checked) { Text("Подтвердить") }
        },
    )
}
