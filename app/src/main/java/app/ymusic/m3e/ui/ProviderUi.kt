package app.ymusic.m3e.ui

import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import app.ymusic.m3e.DEFAULT_WAVE
import app.ymusic.m3e.data.ScWaveSource
import app.ymusic.m3e.data.ScWaveSources
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ymusic.m3e.AppViewModel
import app.ymusic.m3e.data.ApiCaps
import app.ymusic.m3e.data.Provider

/** Сервис активного аккаунта для интерфейса: подписи и скрытие того, чего сервис не умеет. Обновляется из AppRoot. */
object ActiveProvider {
    var value by mutableStateOf(Provider.YANDEX)
    var caps by mutableStateOf(ApiCaps())

    val isVk: Boolean get() = value == Provider.VK
    val isSc: Boolean get() = value == Provider.SOUNDCLOUD
    val isSp: Boolean get() = value == Provider.SPOTIFY
    /** Волна — ExWave: своя сборка из источников (SoundCloud и Spotify). */
    val isExWave: Boolean get() = isSc || isSp

    /** Название «волны»: у VK — VK Микс, у SoundCloud — ExWave. */
    val waveTitle: String get() = if (isVk) "VK Микс" else if (isExWave) "ExWave" else "Моя волна"
}

/** Прокрутка списка не должна дёргать саму шторку: остаток жеста гасится здесь, а закрывается она за ручку. */
private val KeepSheetStill = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
    override fun onPostScroll(
        consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset,
        source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
    ): androidx.compose.ui.geometry.Offset = available.copy(x = 0f)

    override suspend fun onPostFling(
        consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity,
    ): androidx.compose.ui.unit.Velocity = available
}

/** Настройки VK Микса: категории (настроение, занятие, жанры…) с вариантами из ответа сервера. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MixSettingsSheet(vm: AppViewModel, onDismiss: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadMixSettings() }
    val settings = state.mixSettings
    var draft: Map<String, Set<String>> by remember(settings) {
        mutableStateOf<Map<String, Set<String>>>(
            settings?.categories?.associate { c -> c.id to c.options.filter { it.selected }.map { it.id }.toSet() }
                ?: emptyMap<String, Set<String>>()
        )
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().nestedScroll(KeepSheetStill).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
        ) {
            Text("Настройки VK Микса", style = MaterialTheme.typography.headlineSmall)
            settings?.subtitle?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (settings == null) {
                Spacer(Modifier.height(24.dp))
                if (state.mixSettingsLoading) CircularProgressIndicator()
                else Text("Не удалось загрузить настройки. Закройте и откройте снова", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                settings.categories.forEach { cat ->
                    Text(
                        cat.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        cat.options.forEach { o ->
                            val on = o.id in (draft[cat.id] ?: emptySet<String>())
                            FilterChip(
                                selected = on,
                                onClick = {
                                    val cur: Set<String> = draft[cat.id] ?: emptySet()
                                    val next = when {
                                        on -> cur - o.id
                                        settings.multiSelect -> cur + o.id
                                        else -> setOf(o.id)
                                    }
                                    draft = draft + (cat.id to next)
                                },
                                label = { Text(o.title) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { vm.saveMixSelection(draft); onDismiss() },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) { Text("Применить") }
            }
        }
    }
}

/** Настройки ExWave (SoundCloud): откуда брать музыку. Источники включаются и отключаются; хотя бы один должен остаться. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScWaveSourcesSheet(vm: AppViewModel, onDismiss: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val hasAccount = state.account != null
    var draft by remember { mutableStateOf(ScWaveSources.enabled) }
    val provider = ActiveProvider.value
    var artists by remember { mutableStateOf(app.ymusic.m3e.data.WaveArtists.list(provider)) }
    var strict by remember { mutableStateOf(app.ymusic.m3e.data.WaveArtists.strict) }
    var query by remember { mutableStateOf("") }
    var found by remember { mutableStateOf(emptyList<app.ymusic.m3e.data.ArtistInfo>()) }
    var searchError by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        searchError = false
        if (query.isBlank()) { found = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(400)
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { app.ymusic.m3e.App.instance.api.searchArtists(query) }
        }
        found = result.getOrDefault(emptyList()).take(6)
        searchError = result.isFailure
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().nestedScroll(KeepSheetStill).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text("Источники ExWave", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Выберите, откуда ExWave берёт музыку. Треки из включённых источников чередуются.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
            // У Spotify «Новое от подписок» нет: вместо лайков/плейлистов SoundCloud берутся из Spotify.
            ScWaveSource.entries.filter { !ActiveProvider.isSp || it != ScWaveSource.Followings }.forEach { src ->
                val on = src in draft
                val locked = on && draft.size == 1
                val toggle = { if (!locked) draft = if (on) draft - src else draft + src }
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = toggle).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 16.dp)) {
                        Text(src.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(if (ActiveProvider.isSp) spHint(src) else src.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (src.needsAccount && !hasAccount) {
                            Text(if (ActiveProvider.isSp) "Нужен вход в аккаунт Spotify" else "Нужен вход в аккаунт SoundCloud", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    ExpressiveSwitch(checked = on, onCheckedChange = { toggle() })
                }
            }
            if (draft.size == 1) {
                Text(
                    "Хотя бы один источник должен остаться включённым",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Text(
                "Любимые артисты", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 20.dp),
            )
            Text(
                "Если выбрать артистов, ExWave будет собираться из их треков и похожих",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                artists.forEach { a ->
                    FilterChip(selected = true, onClick = { artists = artists - a }, label = { Text(a.name + "  ✕") })
                }
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text("Найти артиста") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            if (searchError) Text("Поиск не удался", color = MaterialTheme.colorScheme.error)
            found.filter { f -> artists.none { it.id == f.id } }.forEach { f ->
                Text(
                    "♡  " + f.name, style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable {
                        artists = artists + app.ymusic.m3e.data.WaveArtist(provider.id, f.id, f.name, f.coverUri)
                        query = ""
                    }.padding(vertical = 12.dp),
                )
            }
            if (artists.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Только они и похожие", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    ExpressiveSwitch(checked = strict, onCheckedChange = { strict = it })
                }
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = {
                    val store = app.ymusic.m3e.data.WaveArtists
                    val artistsChanged = artists != store.list(provider) || strict != store.strict
                    store.save(store.all.filter { it.provider != provider.id } + artists, strict)
                    val changed = draft != ScWaveSources.enabled || artistsChanged
                    ScWaveSources.update(draft)
                    onDismiss()
                    // Если ExWave уже играет — собираем её заново из новых источников.
                    if (changed && state.waveOn && state.waveStation == DEFAULT_WAVE) vm.restartWave()
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text("Применить") }
        }
    }
}

private fun spHint(src: app.ymusic.m3e.data.ScWaveSource): String = when (src) {
    app.ymusic.m3e.data.ScWaveSource.Likes -> "Ваши «Любимые треки» в Spotify"
    app.ymusic.m3e.data.ScWaveSource.Related -> "Похожие на ваши лайки из радио Spotify"
    app.ymusic.m3e.data.ScWaveSource.History -> "Недавно прослушанное в Spotify, если сервис его отдаёт"
    app.ymusic.m3e.data.ScWaveSource.Playlists -> "Треки из ваших плейлистов Spotify"
    else -> "Рекомендации Spotify по вашим лайкам"
}
