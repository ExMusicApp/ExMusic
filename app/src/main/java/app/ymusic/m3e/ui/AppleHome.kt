package app.ymusic.m3e.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.PopupProperties


import androidx.compose.foundation.background
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ymusic.m3e.AppViewModel
import app.ymusic.m3e.DEFAULT_WAVE
import app.ymusic.m3e.R
import app.ymusic.m3e.data.ArtistInfo
import app.ymusic.m3e.data.LocalFilesSettings
import app.ymusic.m3e.data.Provider
import app.ymusic.m3e.data.Track
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState

// Главная, категории поиска и шапка артиста в стиле Apple Music.

/** Крупный заголовок экрана с кружком аккаунта (открывает настройки). */
@Composable
internal fun AppleTitle(title: String, account: String?) {
    val openSettings = LocalOpenSettings.current
    val acc = LocalAppleAccount.current
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 34.sp, fontWeight = appleHeavy())
        Box {
            val photo = acc?.avatar ?: acc?.accounts?.firstOrNull { it.token == acc.activeToken }?.avatarUrl
            // Удержание: меню открывается, палец ведём к пункту и отпускаем — он выбирается.
            var holding by remember { mutableStateOf(false) }
            var hovered by remember { mutableStateOf<String?>(null) }
            val bounds = remember { HashMap<String, Rect>() }
            val actions = HashMap<String, () -> Unit>()
            var avatarAt by remember { mutableStateOf<LayoutCoordinates?>(null) }
            val runHovered by rememberUpdatedState {
                val key = hovered
                holding = false
                hovered = null
                if (key != null) { menu = false; actions[key]?.invoke() }
            }
            fun Modifier.target(key: String, action: () -> Unit): Modifier {
                actions[key] = action
                return onGloballyPositioned { bounds[key] = Rect(it.positionOnScreen(), it.size.toSize()) }
                    .background(if (hovered == key) Color.Gray.copy(alpha = 0.28f) else Color.Transparent)
            }
            Avatar(
                photo, account, 40.dp,
                Modifier
                    .onGloballyPositioned { avatarAt = it }
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { menu = true }, onDoubleTap = { openSettings() }, onLongPress = {})
                    }
                    .pointerInput(Unit) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { Haptics.tick(); bounds.clear(); holding = true; menu = true },
                            onDrag = { change, _ ->
                                change.consume()
                                val at = avatarAt?.takeIf { it.isAttached }?.localToScreen(change.position)
                                val key = at?.let { p -> bounds.entries.firstOrNull { it.value.contains(p) }?.key }
                                if (key != hovered) { hovered = key; if (key != null) Haptics.tick() }
                            },
                            onDragEnd = { runHovered() },
                            onDragCancel = { holding = false; hovered = null },
                        )
                    },
            )
            DropdownMenu(
                menu, { menu = false },
                // Пока палец на экране, меню не забирает фокус, иначе жест оборвётся.
                properties = PopupProperties(focusable = !holding),
                shape = RoundedCornerShape(24.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f), modifier = Modifier.width(260.dp),
            ) {
                acc?.accounts?.forEach { a ->
                    val pick = { if (a.token != acc.activeToken) acc.switch(a.token) }
                    DropdownMenuItem(
                        text = { Text(a.name.ifBlank { a.login }, maxLines = 1) },
                        leadingIcon = { Avatar(a.avatarUrl, a.name.ifBlank { a.login }, 28.dp, Modifier) },
                        trailingIcon = { if (a.token == acc.activeToken) Text("✓") },
                        onClick = { menu = false; pick() },
                        modifier = Modifier.target("acc_" + a.token, pick),
                    )
                }
                if (acc != null) {
                    DropdownMenuItem(text = { Text("Добавить аккаунт") }, trailingIcon = { Text("+", fontSize = 20.sp) }, onClick = { menu = false; acc.add() }, modifier = Modifier.target("add") { acc.add() })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("Профиль") }, onClick = { menu = false; acc.profile() }, modifier = Modifier.target("profile") { acc.profile() })
                }
                DropdownMenuItem(text = { Text("Настройки") }, onClick = { menu = false; openSettings() }, modifier = Modifier.target("settings") { openSettings() })
            }
        }
    }
}

@Composable
private fun Avatar(url: String?, name: String?, size: androidx.compose.ui.unit.Dp, modifier: Modifier) {
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).then(modifier), contentAlignment = Alignment.Center) {
        Text(name?.take(1)?.uppercase() ?: "•", fontWeight = appleHeavy())
        if (!url.isNullOrBlank()) Cover(url, Modifier.fillMaxSize())
    }
}

internal class AppleAccountActions(
    val accounts: List<app.ymusic.m3e.data.StoredAccount>, val activeToken: String?, val avatar: String?,
    val switch: (String) -> Unit, val add: () -> Unit, val profile: () -> Unit,
)

internal val LocalAppleAccount = androidx.compose.runtime.compositionLocalOf<AppleAccountActions?> { null }

private class Wave(val title: String, val sub: String, val art: WaveArt, val playing: Boolean = false, val run: () -> Unit)

@Composable
internal fun AppleHome(
    vm: AppViewModel,
    onChart: () -> Unit, onNew: () -> Unit, onHistory: () -> Unit, onPodcasts: () -> Unit,
    onRecognize: () -> Unit, onWaveSettings: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.loggedIn, state.activeToken) {
        vm.loadNewReleases()
        vm.loadChart()
        if (state.loggedIn) vm.loadShelves()
    }
    val history = state.syncedHistory.ifEmpty { state.history }.distinctBy { it.id }.take(20)

    // Все волны: главная, по последнему треку, по недавним исполнителям и (в Яндексе) по настроению и занятию.
    val waves = buildList {
        val main = state.waveOn && state.waveStation == DEFAULT_WAVE
        add(Wave(ActiveProvider.waveTitle, if (main && state.isPlaying) "Сейчас играет" else "Подобрано для вас", WaveArt.Mine, main && state.isPlaying) {
            if (main) vm.togglePlay() else vm.startWave()
        })
        if (state.account?.provider == Provider.YANDEX) {
            moodWaves(state.waveStation.takeIf { state.waveOn && state.isPlaying }) { id, name -> vm.startWave(listOf(id), "Волна: $name") }
                .forEach { add(it) }
        }
        if (state.account?.provider == Provider.YANDEX) {
            history.firstOrNull()?.takeIf { !it.isLocal }?.let { t ->
                add(Wave(t.title, "Волна по треку", WaveArt.Track) { vm.startWaveByTrack(t) })
            }
            history.flatMap { it.artistRefs.take(1) }.distinctBy { it.id }.take(4).forEach { a ->
                add(Wave(a.name, "Волна по исполнителю", WaveArt.Artist) { vm.startWaveByArtist(a) })
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = dockInset() + 24.dp)) {
        item { AppleTitle("Главная", state.account?.name) }
        item { Head("Волны для вас", "Настроить", onWaveSettings) }
        item {
            val row = rememberLazyListState()
            LazyRow(state = row, flingBehavior = rememberSnapFlingBehavior(row, SnapPosition.Start), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(waves) { w ->
                    InfoCard(w, "Волна", Modifier.width(220.dp))
                }
            }
        }
        if (history.isNotEmpty()) {
            item { Head("Недавно прослушанные  ›", null, onHistory) }
            item { Shelf(history.map { Tile(it.title, it.artists, it.cover(400)) { vm.play(listOf(it), 0) } }) }
        }
        if (state.chart.isNotEmpty()) {
            item { Head("Топ-треки  ›", null, onChart) }
            item { SongPager(state.chart.take(20)) { i -> vm.play(state.chart, i) } }
        }
        if (state.playlists.isNotEmpty()) {
            item { Head("Ваши плейлисты", null) {} }
            item { Shelf(state.playlists.map { p -> Tile(p.title, "", p.cover(400)) { vm.openPlaylist(p) } }) }
        }
        state.shelves.forEach { shelf ->
            item(key = "shelf_" + shelf.id) {
                Column {
                    Head(shelf.title, null) {}
                    Shelf(shelf.playlists.map { p -> Tile(p.title, "", p.cover(400)) { vm.openPlaylist(p) } })
                }
            }
        }
        if (state.newReleases.isNotEmpty()) {
            item { Head("Новые релизы  ›", null, onNew) }
            item { Featured(state.newReleases.take(10).map { a -> Tile(a.title, a.artists, a.cover(800)) { vm.openAlbum(a) } }) }
        }
        item { Head("Ещё", null) {} }
        item { More("Чарт", R.drawable.ms_leaderboard, onChart) }
        item { More("Новинки", R.drawable.ms_new_releases, onNew) }
        item { More("История треков", R.drawable.ms_schedule, onHistory) }
        item { More("Подкасты", R.drawable.ms_podcasts, onPodcasts) }
        item { More("Распознать музыку", R.drawable.ms_mic, onRecognize) }
        if (state.account?.provider == Provider.YANDEX) item { More("Распаковка 2026", R.drawable.ms_new_releases) { UnboxingNav.open = true } }
    }
}

private class Tile(val title: String, val sub: String, val cover: String?, val run: () -> Unit)

@Composable
private fun Head(text: String, action: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).clickable(onClick = onClick), fontSize = 22.sp, fontWeight = appleHeavy())
        if (action != null) Text(action, Modifier.clickable(onClick = onClick), color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun Shelf(tiles: List<Tile>) {
    val row = rememberLazyListState()
    LazyRow(state = row, flingBehavior = rememberSnapFlingBehavior(row, SnapPosition.Start), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(tiles) { t ->
            Column(Modifier.width(160.dp).clickable(onClick = t.run)) {
                Cover(t.cover, Modifier.size(160.dp).clip(RoundedCornerShape(10.dp)))
                Text(t.title, Modifier.padding(top = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (t.sub.isNotBlank()) Text(t.sub, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Крупные редакционные карточки, как на вкладке «Новое» в Apple Music. */
@Composable
private fun Featured(tiles: List<Tile>) {
    val pager = rememberPagerState { tiles.size }
    HorizontalPager(pager, contentPadding = PaddingValues(start = 20.dp, end = 36.dp), pageSpacing = 12.dp, verticalAlignment = Alignment.Top) { p ->
        val t = tiles[p]
        Column(Modifier.fillMaxWidth().clickable(onClick = t.run)) {
            Text("Новый релиз", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            Text(t.title, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.sub, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Cover(t.cover, Modifier.padding(top = 8.dp).fillMaxWidth().aspectRatio(1.4f).clip(RoundedCornerShape(12.dp)))
        }
    }
}

/** Треки столбиками по четыре, листаются постранично. */
@Composable
private fun SongPager(tracks: List<Track>, onPlay: (Int) -> Unit) {
    val pages = tracks.chunked(4)
    val pager = rememberPagerState { pages.size }
    HorizontalPager(pager, contentPadding = PaddingValues(start = 20.dp, end = 36.dp), pageSpacing = 12.dp, verticalAlignment = Alignment.Top) { p ->
        Column {
            pages[p].forEachIndexed { i, t ->
                Row(Modifier.fillMaxWidth().clickable { onPlay(p * 4 + i) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(t.cover(200), Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artists, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun More(title: String, icon: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
        Text(title, Modifier.padding(start = 16.dp), fontSize = 18.sp)
    }
}

/** Цветная сетка категорий на пустом экране поиска. */
@Composable
internal fun AppleCategories(onPick: (String) -> Unit) {
    val all = listOf(
        "Хиты" to 0xFFF2C200, "Поп" to 0xFFF4517B, "Хип-хоп" to 0xFF4F7BE8, "Альтернатива" to 0xFFB9B500,
        "Рок" to 0xFFE8463C, "Электроника" to 0xFF12A36B, "Танцевальная" to 0xFF00A878, "R&B" to 0xFF9B5DE5,
        "Кантри" to 0xFFD97B29, "Латина" to 0xFFD93A7C, "Джаз" to 0xFF2A7F9E, "Классика" to 0xFF6D5A8C,
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        all.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (name, color) ->
                    Box(
                        Modifier.weight(1f).height(104.dp).clip(RoundedCornerShape(12.dp))
                            .background(Brush.linearGradient(listOf(Color(color), Color(color).copy(alpha = 0.65f)))).clickable { onPick(name) },
                    ) { Text(name, Modifier.align(Alignment.BottomStart).padding(12.dp), color = Color.White, fontWeight = appleHeavy()) }
                }
            }
        }
    }
}

/** Шапка артиста: фото во всю ширину, имя поверх и ряд круглых кнопок. */
@Composable
internal fun AppleArtistHeader(
    artist: ArtistInfo, onBack: () -> Unit, onPlay: () -> Unit, onShuffle: () -> Unit,
    onWave: (() -> Unit)?, onShare: (() -> Unit)?, onPhoto: () -> Unit,
) {
    val surface = MaterialTheme.colorScheme.surface
    Box(Modifier.fillMaxWidth().aspectRatio(0.85f)) {
        Cover(artist.cover(1000), Modifier.fillMaxSize().clickable(enabled = artist.coverUri != null, onClick = onPhoto))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to surface)))
        Round(R.drawable.ms_arrow_back, "Назад", Modifier.align(Alignment.TopStart).padding(12.dp), onBack)
        if (onShare != null) Round(R.drawable.ms_share, "Поделиться", Modifier.align(Alignment.TopEnd).padding(12.dp), onShare)
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(artist.name.uppercase(), fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                Round(R.drawable.ms_shuffle, "Вперемешку", Modifier, onShuffle)
                Box(Modifier.size(64.dp).clip(CircleShape).background(Color.White).clickable(onClick = onPlay), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ms_play_arrow), AppLang.tr("Играть"), Modifier.size(36.dp), tint = Color.Black)
                }
                if (onWave != null) Round(R.drawable.ms_ap_star_line, "Волна по исполнителю", Modifier, onWave)
            }
        }
    }
}

@Composable
private fun Round(icon: Int, label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, tint = Color.White)
    }
}

@Composable
internal fun AppleNew(vm: AppViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.activeToken) { vm.loadNewReleases(); vm.loadChart() }
    val albums = s.newReleases.map { a -> Tile(a.title, a.artists, a.cover(800)) { vm.openAlbum(a) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = dockInset() + 24.dp)) {
        item { AppleTitle("Новое", s.account?.name) }
        item { Featured(albums.take(6)) }
        if (albums.size > 6) {
            item { Head("Новые альбомы", null) {} }
            item { Shelf(albums.drop(6)) }
        }
        if (s.chart.isNotEmpty()) {
            item { Head("Лучшие песни", null) {} }
            item { SongPager(s.chart.take(40)) { i -> vm.play(s.chart, i) } }
        }
    }
}

@Composable
internal fun AppleRadio(vm: AppViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val yandex = s.account?.provider == Provider.YANDEX
    val main = s.waveOn && s.waveStation == DEFAULT_WAVE
    val stations = listOf(
        Wave(ActiveProvider.waveTitle, if (main && s.isPlaying) "Сейчас играет" else "Подобрано для вас", WaveArt.Mine, main && s.isPlaying) {
            if (main) vm.togglePlay() else vm.startWave()
        },
    ) + if (!yandex) emptyList() else
        moodWaves(s.waveStation.takeIf { s.waveOn && s.isPlaying }) { id, name -> vm.startWave(listOf(id), "Волна: $name") }
    val big = rememberPagerState { stations.size }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = dockInset() + 24.dp)) {
        item { AppleTitle("Радио", s.account?.name) }
        items(stations.chunked(3)) { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { w -> StationCard(w, Modifier.weight(1f).aspectRatio(0.82f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        item { Head("Эфир ваших волн", null) {} }
        item {
            HorizontalPager(big, contentPadding = PaddingValues(start = 20.dp, end = 72.dp), pageSpacing = 12.dp) { p ->
                InfoCard(stations[p], "Радио", Modifier.fillMaxWidth())
            }
        }
    }
}

/** Станции по настроению и занятию — общие для «Главной» и «Радио», чтобы выглядели одинаково. */
private fun moodWaves(playingStation: String?, start: (id: String, name: String) -> Unit): List<Wave> = listOf(
    Triple("Бодрое", "mood:energetic", WaveArt.Energetic),
    Triple("Весёлое", "mood:happy", WaveArt.Happy),
    Triple("Спокойное", "mood:calm", WaveArt.Calm),
    Triple("Грустное", "mood:sad", WaveArt.Sad),
    Triple("Тренировка", "activity:workout", WaveArt.Workout),
    Triple("Для работы", "activity:work-background", WaveArt.Work),
).map { (name, id, art) ->
    val playing = id == playingStation
    Wave(name, if (playing) "Сейчас играет" else "Волна по настроению", art, playing) { start(id, name) }
}

/** Плитка станции: обложка с рисунком и название в левом нижнем углу. */
@Composable
private fun StationCard(w: Wave, modifier: Modifier) {
    val shape = RoundedCornerShape(16.dp)
    val phase = rememberWavePhase(w.playing && !ThemeSettings.optimize)
    Box(
        modifier.clip(shape)
            .drawBehind {
                drawWaveArt(w.art, phase.value)
                drawRect(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.45f)))
            }
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .clickable(onClick = w.run).padding(10.dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(w.title, color = Color.White, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun AppleLibrary(vm: AppViewModel, onPlaylists: () -> Unit, onAlbums: () -> Unit, onSongs: () -> Unit, onDownloaded: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }
    val recent = s.playlists.map { p -> Tile(p.title, "", p.cover(400)) { vm.openPlaylist(p) } } +
        s.likedAlbums.map { a -> Tile(a.title, a.artists, a.cover(400)) { vm.openAlbum(a) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = dockInset() + 24.dp)) {
        item { AppleTitle("Медиатека", s.account?.name) }
        item { Head("Любимое  ›", "${s.liked.size}", onSongs) }
        items(s.liked.take(6).withIndex().chunked(3)) { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (_, t) ->
                    Column(Modifier.weight(1f).clickable(onClick = onSongs)) {
                        Cover(t.cover(300), Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)))
                        Text(t.title, Modifier.padding(top = 4.dp), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        listOfNotNull(
            Triple("Плейлисты", R.drawable.ms_library_music, onPlaylists), Triple("Альбомы", R.drawable.ms_new_releases, onAlbums),
            Triple("С устройства", R.drawable.ms_smartphone, onDownloaded).takeIf { LocalFilesSettings.enabled },
            Triple("Новый плейлист", R.drawable.ms_add, { showCreate = true }),
        ).forEach { (title, icon, go) ->
            item {
                More(title, icon, go)
                Box(Modifier.padding(start = 60.dp, end = 20.dp).fillMaxWidth().height(0.5.dp).background(MaterialTheme.colorScheme.outlineVariant))
            }
        }
        if (recent.isNotEmpty()) item { Head("Недавно добавленные", null) {} }
        items(recent.chunked(2)) { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { t ->
                    Column(Modifier.weight(1f).clickable(onClick = t.run)) {
                        Cover(t.cover, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)))
                        Text(t.title, Modifier.padding(top = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    if (showCreate) {
        CreatePlaylistDialog(
            onDismiss = { showCreate = false },
            onCreate = { title, isPublic -> vm.createPlaylist(title, isPublic, openAfter = true); showCreate = false },
        )
    }
}

/** Карточка волны: рисунок во всю высоту, крупное название и стеклянный блок описания снизу. */
@Composable
private fun InfoCard(w: Wave, label: String, modifier: Modifier) {
    val shape = RoundedCornerShape(18.dp)
    val phase = rememberWavePhase(w.playing && !ThemeSettings.optimize)
    Box(
        modifier.clip(shape).drawBehind { drawWaveArt(w.art, phase.value) }
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape).clickable(onClick = w.run),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(1.2f).padding(14.dp), contentAlignment = Alignment.Center) {
                Text(
                    w.title, color = Color.White, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.copy(shadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 3f), 18f)),
                )
            }
            Box(Modifier.fillMaxWidth().height(96.dp).clipToBounds()) {
                // Матовое стекло: та же обложка, размытая (Android 12+), под тонированной плёнкой.
                Box(
                    Modifier.matchParentSize().blur(24.dp).drawBehind {
                        val full = size.width / 1.2f + size.height
                        inset(0f, size.height - full, 0f, 0f) { drawWaveArt(w.art, phase.value) }
                    },
                )
                Box(Modifier.matchParentSize().background(w.art.base.copy(alpha = 0.62f)))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.22f)))
                Column(Modifier.padding(14.dp)) {
                    Text(label, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                    Text(w.title, color = Color.White, fontWeight = appleHeavy(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(w.sub, color = Color.White.copy(alpha = 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
