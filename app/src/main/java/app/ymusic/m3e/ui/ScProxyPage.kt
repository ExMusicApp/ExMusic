@file:OptIn(ExperimentalMaterial3Api::class)

package app.ymusic.m3e.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.ymusic.m3e.R
import app.ymusic.m3e.data.ScProxy
import app.ymusic.m3e.data.ScProxyConfig
import app.ymusic.m3e.data.ScProxyMode
import app.ymusic.m3e.data.ScProxySettings
import app.ymusic.m3e.data.ScProxyType
import app.ymusic.m3e.data.ScUpstream
import app.ymusic.m3e.data.TlsSplit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Короткая подпись режима для пункта в настройках. */
internal fun scProxySummary(): String {
    val c = ScProxySettings.config
    return when (c.mode) {
        ScProxyMode.OFF -> "Выключен"
        ScProxyMode.BUILTIN -> "Встроенный: DoH и приёмы zapret"
        ScProxyMode.CUSTOM -> when {
            !c.upstream.valid -> "Свой прокси не задан"
            else -> "Свой прокси: ${c.upstream.type.title} ${c.upstream.host}:${c.upstream.port}"
        }
    }
}

/** Обход блокировки SoundCloud: режим, встроенный обход, свой прокси и проверка соединения. */
@Composable
internal fun ScProxyPage(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfg = ScProxySettings.config

    Column(Modifier.fillMaxSize()) {
        SubPageBar("Обход блокировки SoundCloud (BETA)", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberTopScrollState()).padding(bottom = 24.dp + dockInset())) {

            SettingsSection("Режим", R.drawable.ms_cloud_off, startExpanded = true) {
                Text(
                    "Действует только на SoundCloud (soundcloud.com и sndcdn.com): поиск, треки, обложки, скачивание. " +
                        "Остальные сервисы приложения ходят напрямую.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                ListItem(
                    headlineContent = { Text("Включать для Spotify") },
                    supportingContent = { Text("Обход включается сам, когда вы добавляете аккаунт Spotify") },
                    trailingContent = { ExpressiveSwitch(checked = ScProxySettings.autoForSpotify, onCheckedChange = null) },
                    modifier = Modifier.clickable { ScProxySettings.updateAutoForSpotify(!ScProxySettings.autoForSpotify) },
                )
                ModeRow(ScProxyMode.OFF, "Запросы идут напрямую, как обычно", cfg.mode)
                ModeRow(ScProxyMode.BUILTIN, "Адреса через DNS-over-HTTPS, рукопожатие TLS дробится против DPI. Свой сервер не нужен", cfg.mode)
                ModeRow(
                    ScProxyMode.CUSTOM,
                    if (cfg.upstream.valid) "${cfg.upstream.type.title} ${cfg.upstream.host}:${cfg.upstream.port}" else "Свой HTTP- или SOCKS5-прокси (настройте ниже)",
                    cfg.mode,
                )
                if (cfg.mode == ScProxyMode.CUSTOM && !cfg.upstream.valid) {
                    Text(
                        "Прокси не задан, поэтому SoundCloud сейчас ходит напрямую. Заполните данные ниже и сохраните.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            if (cfg.mode == ScProxyMode.BUILTIN) {
                SettingsSection("Встроенный обход", R.drawable.ms_settings, startExpanded = true) {
                    Text(
                        "Первый пакет TLS-рукопожатия (в нём открытым текстом лежит имя сайта) режется на части, чтобы DNS и DPI провайдера " +
                            "не опознали SoundCloud. Шифрование и проверка сертификата не затрагиваются. Если приём не срабатывает, " +
                            "приложение само пробует следующий и запоминает рабочий.\n\n" +
                            "Не помогает, если провайдер блокирует сами IP-адреса SoundCloud: тогда нужен свой прокси. ",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    StrategyPicker()
                    FragRow(-1, "Автоматически", "Подбирать приём самому", cfg.frag)
                    var showSpare by remember { mutableStateOf(cfg.frag >= 0 && cfg.frag !in TlsSplit.WORKING) }
                    val spare = (0 until TlsSplit.STRATEGIES).filter { it !in TlsSplit.WORKING }
                    val row: @Composable (Int) -> Unit = { i ->
                        val hint = when (i) {
                            0 -> "Первый пакет режется надвое посередине имени сайта"
                            1 -> "ClientHello раскладывается по двум TLS-записям"
                            2 -> "Три TLS-записи: до имени, половина имени, остальное"
                            3 -> "Только DNS-over-HTTPS, без дробления"
                            4 -> "Первый кусок уходит с TTL=1 и доходит позже второго (как disorder в ByeByeDPI)"
                            5 -> "Между частями имени вставляется срочный байт: сервер его отбрасывает, DPI сбивается"
                            6 -> "Две TLS-записи, первая доходит позже (TLS-записи и disorder)"
                            7 -> "Разрезы после 1-го байта, перед именем, в середине домена и перед последним символом"
                            8 -> "Разрезы после 1-го байта и в середине домена, начальные части доходят позже"
                            10 -> "Две TLS-записи с границей в самом начале пакета (новый, не проверен)"
                            11 -> "Несколько коротких TLS-записей в начале пакета (новый, не проверен)"
                            12 -> "Пакет уходит тремя частями без изменения TLS (новый, не проверен)"
                            else -> "Несколько TLS-записей с границами на тех же позициях"
                        }
                        FragRow(i, TlsSplit.STRATEGY_NAMES[i].replaceFirstChar { it.uppercase() }, hint, cfg.frag)
                    }
                    TlsSplit.WORKING.forEach { row(it) }
                    ListItem(
                        headlineContent = { Text(if (showSpare) "Скрыть запасные приёмы" else "Запасные приёмы") },
                        supportingContent = { Text("В автоматическом режиме не используются") },
                        modifier = Modifier.clickable { showSpare = !showSpare },
                    )
                    if (showSpare) spare.forEach { row(it) }
                }
            }

            key(cfg.upstream) { UpstreamSection(ctx, cfg.upstream, startExpanded = cfg.mode == ScProxyMode.CUSTOM) }

            SettingsSection("Проверка", R.drawable.ms_check, startExpanded = true) {
                var busy by remember { mutableStateOf(false) }
                var results by remember { mutableStateOf<List<ScProxy.TestResult>?>(null) }
                Text(
                    "Проверка идёт текущим способом: ${scProxySummary().lowercase()}.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                Button(
                    onClick = {
                        if (!busy) {
                            busy = true
                            scope.launch {
                                results = withContext(Dispatchers.IO) { ScProxy.test() }
                                busy = false
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).height(56.dp),
                ) { Text(if (busy) "Проверяем…" else "Проверить соединение") }
                results?.forEach { r ->
                    Text(
                        (if (r.ok) "✓ " else "✕ ") + r.name + ": " + r.detail + ", ${r.ms} мс",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (r.ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                Text(
                    "Любой ответ сервера (даже «HTTP 403») означает, что соединение дошло. «✕» — до SoundCloud достучаться не удалось.\n\n" +
                        "Вход в аккаунт SoundCloud открывается в браузере телефона и этим способом не обходится: если сайт не открывается " +
                        "в браузере, войдите через VPN, дальше приложение работает само.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Как «test zapret»: каждый приём проверяется на настоящих адресах SoundCloud, самый быстрый рабочий закрепляется. */
@Composable
private fun StrategyPicker() {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Button(
        onClick = {
            if (busy) return@Button
            busy = true
            scope.launch {
                val before = ScProxySettings.config.frag
                var best: Pair<Int, Long>? = null
                var finished = false
                try {
                    for ((n, i) in TlsSplit.WORKING.withIndex()) {
                        status = "Проверяю ${n + 1} из ${TlsSplit.WORKING.size}: ${TlsSplit.STRATEGY_NAMES[i]}"
                        ScProxySettings.setFrag(i)
                        val ms = withContext(Dispatchers.IO) { ScProxy.quickCheck() } ?: continue
                        if (best == null || ms < best.second) best = i to ms
                    }
                    finished = true
                } finally {
                    ScProxySettings.setFrag(if (finished) best?.first ?: -1 else before)
                    busy = false
                }
                status = best?.let { "Выбран приём «${TlsSplit.STRATEGY_NAMES[it.first]}», ${it.second} мс" }
                    ?: "Ни один приём не открыл SoundCloud: нужен свой прокси или VPN"
            }
        },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).height(56.dp),
    ) { Text(if (busy) "Подбираем…" else "Подобрать стратегию") }
    if (status.isNotEmpty()) {
        Text(status, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
    }
}

@Composable
private fun ModeRow(mode: ScProxyMode, hint: String, current: ScProxyMode) {
    ListItem(
        headlineContent = { Text(mode.title) },
        supportingContent = { Text(hint) },
        leadingContent = { RadioButton(selected = current == mode, onClick = null) },
        modifier = Modifier.clickable { ScProxySettings.setMode(mode) },
    )
}

@Composable
private fun FragRow(value: Int, title: String, hint: String, current: Int) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(hint) },
        leadingContent = { RadioButton(selected = current == value, onClick = null) },
        modifier = Modifier.clickable { ScProxySettings.setFrag(value) },
    )
}

@Composable
private fun UpstreamSection(ctx: Context, saved: ScUpstream, startExpanded: Boolean) {
    SettingsSection("Свой прокси", R.drawable.ms_cloud_download, startExpanded = startExpanded) {
        var link by remember { mutableStateOf("") }
        var type by remember { mutableStateOf(saved.type) }
        var host by remember { mutableStateOf(saved.host) }
        var port by remember { mutableStateOf(if (saved.port > 0) saved.port.toString() else "") }
        var user by remember { mutableStateOf(saved.user) }
        var pass by remember { mutableStateOf(saved.pass) }
        var linkBad by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

        fun applyLink(text: String) {
            link = text
            status = null
            if (text.isBlank()) { linkBad = false; return }
            val u = ScProxySettings.parseLink(text, type)
            if (u == null) { linkBad = true; return }
            linkBad = false
            type = u.type; host = u.host; port = u.port.toString(); user = u.user; pass = u.pass
        }

        Text(
            "Вставьте ссылку или адрес — поля заполнятся сами. Подходят socks5://логин:пароль@хост:порт, http://хост:порт, " +
                "ссылки Telegram (t.me/socks?…) и хост:порт.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        OutlinedTextField(
            value = link,
            onValueChange = { applyLink(it) },
            label = { Text("Ссылка или хост:порт") },
            isError = linkBad,
            supportingText = if (linkBad) ({ Text("Не удалось разобрать адрес") }) else null,
            singleLine = true,
            shape = containerShape(16),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        FilledTonalButton(
            onClick = {
                val cb = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val t = cb?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                if (t.isNotBlank()) applyLink(t)
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        ) { Text("Вставить из буфера") }

        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            ScProxyType.entries.forEachIndexed { i, t ->
                SegmentedButton(
                    selected = type == t,
                    onClick = { type = t; status = null },
                    shape = segmentShape(i, ScProxyType.entries.size),
                    label = { Text(t.title, maxLines = 1) },
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = host, onValueChange = { host = it; status = null },
                label = { Text("Адрес") }, singleLine = true, shape = containerShape(16),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = port, onValueChange = { port = it.filter(Char::isDigit).take(5); status = null },
                label = { Text("Порт") }, singleLine = true, shape = containerShape(16),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.width(110.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = user, onValueChange = { user = it; status = null },
            label = { Text("Логин (необязательно)") }, singleLine = true, shape = containerShape(16),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = pass, onValueChange = { pass = it; status = null },
            label = { Text("Пароль (необязательно)") }, singleLine = true, shape = containerShape(16),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Button(
            onClick = {
                val u = ScUpstream(type, host.trim(), port.toIntOrNull() ?: 0, user, pass)
                if (u.valid) {
                    ScProxySettings.setUpstream(u)
                    ScProxySettings.setMode(ScProxyMode.CUSTOM)
                    status = "Сохранено, SoundCloud теперь идёт через этот прокси" to true
                } else status = "Укажите адрес и порт от 1 до 65535" to false
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).height(56.dp),
        ) { Text("Сохранить и включить") }
        status?.let { (msg, ok) ->
            Text(
                msg, style = MaterialTheme.typography.bodySmall,
                color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
}
