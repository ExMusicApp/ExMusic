@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.ymusic.m3e.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.remember
import app.ymusic.m3e.DEFAULT_WAVE
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ymusic.m3e.AppViewModel
import app.ymusic.m3e.R

/** Главная в стиле «Мираж»: обложка и кнопка play сверху, крупное название, две полки квадратных обложек. */
/** Открыть полный плеер. */
internal val LocalOpenPlayer = androidx.compose.runtime.staticCompositionLocalOf<() -> Unit> { {} }

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun MirageHome(vm: AppViewModel, list: String?, onList: (String?) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val sadState by vm.sadTracks.collectAsStateWithLifecycle()
    val sad = if (sadState.first == state.activeToken) sadState.second else emptyList()
    val openSettings = LocalOpenSettings.current
    val openPlayer = LocalOpenPlayer.current
    val bottom = dockInset()
    LaunchedEffect(state.loggedIn, state.activeToken) {
        vm.loadNewReleases()
        vm.loadSadTracks()
        vm.loadChart()
    }
    val now = state.nowPlaying
    val glow = rememberGlowColor(now?.cover(160))
    var recognize by remember { mutableStateOf(false) }
    if (recognize) ModalBottomSheet(onDismissRequest = { recognize = false }) {
        RecognitionContent(
            onClose = { recognize = false }, inApp = true,
            onOpenInApp = { r -> recognize = false; vm.requestRecognizedSearch(r.query); app.ymusic.m3e.recognition.Recognizer.reset() },
        )
    }
    if (list != null) {
        SwipeBack(replaces = { true }, onBack = { onList(null) }) { MirageList(vm, list, sad) { onList(null) } }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = minOf(maxWidth, 600.dp)
        val side = width * 0.36f
        val tile = (width - 24.dp * 2 - 14.dp * 2) / 3
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 20.dp, bottom = bottom + 32.dp),
        ) {
            item(key = "wave") {
                val mine = state.waveOn && state.waveStation == DEFAULT_WAVE
                Box(Modifier.fillMaxWidth().padding(bottom = 20.dp).mirageAppear(0), contentAlignment = Alignment.Center) {
                    val shape = RoundedCornerShape(24.dp)
                    Row(
                        Modifier
                            .mirageBounce(24.dp) { if (!state.waveLoading) { if (mine) vm.togglePlay() else vm.startWave() } }
                            .background(Color.White.copy(alpha = 0.07f))
                            .border(1.dp, Brush.horizontalGradient(listOf(MirageCream.copy(alpha = 0.30f), MirageCream.copy(alpha = 0.06f))), shape)
                            .animateContentSize()
                            .padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(32.dp).clip(CircleShape).background(MirageCream.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                            // Загрузка, эквалайзер или «play».
                            val mode = if (state.waveLoading) 2 else if (mine && state.isPlaying) 1 else 0
                            androidx.compose.animation.AnimatedContent(mode, label = "waveIcon") { m ->
                                when (m) {
                                    2 -> androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), color = MirageCream, strokeWidth = 2.dp)
                                    1 -> MirageBars(MirageCream)
                                    else -> Icon(painterResource(R.drawable.ms_play_arrow), contentDescription = null, tint = MirageCream)
                                }
                            }
                        }
                        Text(if (ActiveProvider.isVk || ActiveProvider.isExWave) ActiveProvider.waveTitle else "моя волна", Modifier.padding(start = 10.dp), color = MirageCream.copy(alpha = 0.9f), fontFamily = GoogleSans, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                    }
                }
            }
            item(key = "head") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val coverScale by animateFloatAsState(if (state.isPlaying) 1f else 0.92f, spring(dampingRatio = 0.5f, stiffness = 200f), label = "mirageCover")
                    Box(
                        Modifier.size(side)
                            .graphicsLayer { scaleX = coverScale; scaleY = coverScale }
                            .playGlow(active = state.isPlaying, enabled = ThemeSettings.glowPlayer, color = glow, cornerRadius = 36.dp, spread = 24.dp, strength = 0.7f)
                            .clip(RoundedCornerShape(36.dp))
                            .clickable(enabled = now != null) { openPlayer() },
                    ) {
                        androidx.compose.animation.Crossfade(now?.cover(400), animationSpec = tween(animMs(450)), label = "mirageArt") { url ->
                            Cover(url, Modifier.fillMaxSize())
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        var taps by remember { mutableStateOf(0) }
                        Box(
                            Modifier.size(side * 0.72f)
                                .mirageBounce(null) { taps++; if (now != null) vm.togglePlay() else vm.startWave() },
                            contentAlignment = Alignment.Center,
                        ) {
                            // «Печенька» крутится и дышит, пока играет музыка; по нажатию делает рывок.
                            val spin = remember { androidx.compose.animation.core.Animatable(0f) }
                            LaunchedEffect(state.isPlaying, ThemeSettings.optimize) {
                                if (state.isPlaying && !ThemeSettings.optimize) while (true) {
                                    spin.animateTo(spin.value + 360f, tween(9000, easing = LinearEasing))
                                } else {
                                    // На паузе доворачиваем до ровного положения (12 граней = шаг 30°), криво не застывает.
                                    spin.animateTo(kotlin.math.round(spin.value / 30f) * 30f, spring(dampingRatio = 0.6f, stiffness = 200f))
                                }
                            }
                            val kick = remember { androidx.compose.animation.core.Animatable(0f) }
                            LaunchedEffect(taps) {
                                if (taps == 0 || ThemeSettings.optimize) return@LaunchedEffect
                                // Целые шаги по 60°: даже прерванный рывок доедет при следующем нажатии.
                                kick.animateTo(taps * 60f, spring(dampingRatio = 0.55f, stiffness = 250f))
                            }
                            val pulse by animateFloatAsState(if (state.isPlaying) 1f else 0.9f, spring(dampingRatio = 0.35f, stiffness = 300f), label = "miragePulse")
                            Box(
                                Modifier.fillMaxSize().graphicsLayer { rotationZ = spin.value + kick.value; scaleX = pulse; scaleY = pulse }
                                    .clip(MaterialShapes.Cookie12Sided.adaptiveShape()).background(mirageTint(Color(0xFF6B4C1C))),
                            )
                            androidx.compose.animation.AnimatedContent(
                                state.isPlaying,
                                transitionSpec = { (scaleIn(spring(dampingRatio = 0.45f)) + fadeIn()) togetherWith (scaleOut() + fadeOut()) },
                                label = "miragePlay",
                            ) { playing ->
                                Icon(
                                    painterResource(if (playing) R.drawable.ms_pause else R.drawable.ms_play_arrow),
                                    contentDescription = if (playing) AppLang.tr("Пауза") else AppLang.tr("Играть"),
                                    modifier = Modifier.size(side * 0.4f),
                                    tint = MirageCream,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row {
                        Box(
                            Modifier.size(40.dp).mirageBounce(20.dp) { openSettings() }.background(Color.Black.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(painterResource(R.drawable.ms_settings), contentDescription = AppLang.tr("Настройки"), tint = MirageCream)
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier.size(40.dp).mirageBounce(20.dp) { recognize = true }.background(Color.Black.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(painterResource(R.drawable.ms_mic), contentDescription = AppLang.tr("Распознать музыку"), tint = MirageCream)
                        }
                        }
                    }
                }
            }
            item(key = "title") {
                Column {
                androidx.compose.animation.AnimatedContent(
                    now,
                    contentKey = { it?.id },
                    transitionSpec = {
                        (slideInVertically(tween(animMs(350))) { it / 2 } + fadeIn(tween(animMs(350)))) togetherWith
                            (slideOutVertically(tween(animMs(200))) { -it / 2 } + fadeOut(tween(animMs(200))))
                    },
                    label = "mirageTitle",
                ) { track ->
                    Text(
                        track?.title?.lowercase() ?: "мираж",
                        color = MirageCream, fontFamily = GoogleSans, fontWeight = FontWeight.Bold,
                        fontSize = 60.sp, lineHeight = 68.sp, maxLines = 1,
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp)
                            .basicMarquee()
                            .clickable(enabled = track?.albumId != null) { track?.albumId?.let { vm.openAlbumAtTrack(it, track.albumTitle, track.id) } },
                    )
                }
                // Исполнители под названием: каждый открывает свою страницу.
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    now?.artistRefs?.forEachIndexed { i, a ->
                        Text(
                            (if (i > 0) ", " else "") + a.name, color = MirageCream.copy(alpha = 0.75f), fontSize = 20.sp,
                            modifier = Modifier.clickable { vm.openArtist(a) }.padding(vertical = 4.dp),
                        )
                    }
                    if (now != null && now.artistRefs.isEmpty()) Text(now.artists, color = MirageCream.copy(alpha = 0.75f), fontSize = 20.sp)
                }
                }
            }
            item(key = "new_title") { MirageTitle("новые релизы") { onList("новые релизы") } }
            item(key = "new_row") {
                Box(Modifier.mirageAppear(1)) {
                when {
                    state.newReleases.isNotEmpty() -> LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(state.newReleases) { _, a ->
                            MirageTile(a.cover(400), tile) { vm.openAlbum(a) }
                        }
                    }
                    else -> MirageNote(if (state.newReleasesLoading) "загружаем…" else "пока ничего нового")
                }
                }
            }
            item(key = "sad_title") { MirageTitle("это если вам грустно") { onList("это если вам грустно") } }
            item(key = "sad_row") {
                if (sad.isEmpty()) MirageNote("подбираем…") else LazyRow(
                    modifier = Modifier.mirageAppear(2),
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(sad) { i, t -> MirageTile(t.cover(400), tile) { vm.play(sad, i) } }
                }
            }
            if (state.chart.isNotEmpty()) {
                item(key = "chart_title") { MirageTitle("чарт") { onList("чарт") } }
                itemsIndexed(state.chart.take(10)) { i, t -> MirageTrack(i + 1, t.title, t.artists, t.cover(160)) { vm.play(state.chart, i) } }
            }
            if (state.playlists.isNotEmpty()) {
                item(key = "pl_title") { MirageTitle("ваши плейлисты") { onList("ваши плейлисты") } }
                item(key = "pl_row") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(state.playlists) { _, p ->
                            Column(Modifier.width(tile)) {
                                MirageTile(p.cover(400), tile) { vm.openPlaylist(p) }
                                Text(p.title, color = MirageCream, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            if (state.history.isNotEmpty()) {
                item(key = "hist_title") { MirageTitle("недавно слушали") { onList("недавно слушали") } }
                item(key = "hist_row") {
                    val recent = state.history.distinctBy { it.id }.take(20)
                    LazyRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(recent) { i, t -> MirageTile(t.cover(400), tile) { vm.play(recent, i) } }
                    }
                }
            }
        }
        // Мягкое растворение списка у нижнего края, за доком.
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottom + 24.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, if (ThemeSettings.amoled || app.ymusic.m3e.data.PluginSystem.themeAmoled) Color.Black else mirageTint(Color(0x99AD7A38))))),
        )
    }
}

@Composable
private fun MirageTrack(place: Int, title: String, artists: String, url: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).mirageBounce(20.dp, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text("$place", Modifier.width(28.dp), color = MirageCream.copy(alpha = 0.7f))
        Cover(url, Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, color = MirageCream, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artists, color = MirageCream.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MirageTitle(text: String, onClick: (() -> Unit)? = null) {
    Text(
        if (onClick != null) "$text  ›" else text, color = MirageCream, fontFamily = GoogleSans, fontWeight = FontWeight.Bold, fontSize = 26.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)
            .then(if (onClick != null) Modifier.mirageBounce(16.dp, onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun MirageNote(text: String) {
    Text(text, color = MirageCream.copy(alpha = 0.7f), modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp))
}

@Composable
private fun MirageTile(url: String?, size: Dp, onClick: () -> Unit) {
    Cover(url, Modifier.size(size).mirageBounce(30.dp, onClick = onClick))
}

/** Нажатие в стиле Material 3 Expressive: пружинное сжатие и морфинг скругления ([corner] = null — форма не меняется). */
@Composable
private fun Modifier.mirageBounce(corner: Dp?, onClick: () -> Unit): Modifier {
    var pressed by remember { mutableStateOf(false) }
    val k by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = 600f), label = "mirageBounce")
    // Нажатие отслеживаем сами: finally сбрасывает его при отпускании, отмене и прерывании жеста.
    val tracked = this.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            pressed = true
            try {
                waitForUpOrCancellation()
            } finally {
                pressed = false
            }
        }
    }.graphicsLayer {
        scaleX = 1f - 0.08f * k
        scaleY = 1f - 0.08f * k
    }
    // Пружина заходит за 0 и 1, поэтому скругление ограничено.
    val shaped = if (corner == null) tracked else tracked.clip(RoundedCornerShape((corner * (1f - 0.55f * k)).coerceAtLeast(0.dp)))
    // Без indication: серый квадрат поверх кнопки не нужен, отклик даёт сжатие.
    return shaped.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
}

/** Плавное появление блока снизу; один раз, при прокрутке не повторяется. */
@Composable
private fun Modifier.mirageAppear(order: Int): Modifier {
    var shown by rememberSaveable { mutableStateOf(false) }
    val v = remember { androidx.compose.animation.core.Animatable(if (shown || ThemeSettings.optimize) 1f else 0f) }
    LaunchedEffect(Unit) {
        shown = true
        v.animateTo(1f, tween(animMs(420), delayMillis = if (v.value < 1f) order * 70 else 0))
    }
    return this.graphicsLayer { alpha = v.value; translationY = (1f - v.value) * 24.dp.toPx() }
}

/** Полный список раздела главной «Миража»; [name] — его заголовок. */
@Composable
private fun MirageList(vm: AppViewModel, name: String, sad: List<app.ymusic.m3e.data.Track>, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val tracks = when (name) {
        "чарт" -> state.chart
        "недавно слушали" -> state.history.distinctBy { it.id }
        "это если вам грустно" -> sad
        else -> emptyList()
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp, bottom = dockInset() + 24.dp)) {
        item { MirageTitle(name) }
        item {
            Text("назад", Modifier.padding(horizontal = 24.dp).mirageBounce(16.dp, onClick = onBack)
                .background(Color.Black.copy(alpha = 0.26f)).padding(horizontal = 16.dp, vertical = 8.dp), color = MirageCream)
        }
        itemsIndexed(tracks) { i, t -> MirageTrack(i + 1, t.title, t.artists, t.cover(160)) { vm.play(tracks, i) } }
        if (name == "новые релизы") itemsIndexed(state.newReleases.chunked(3)) { _, row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { a ->
                    Column(Modifier.weight(1f)) {
                        Cover(a.cover(400), Modifier.fillMaxWidth().aspectRatio(1f).mirageBounce(24.dp) { vm.openAlbum(a) })
                        Text(a.title, color = MirageCream, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (name == "ваши плейлисты") itemsIndexed(state.playlists.chunked(3)) { _, row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { p ->
                    Column(Modifier.weight(1f)) {
                        Cover(p.cover(400), Modifier.fillMaxWidth().aspectRatio(1f).mirageBounce(24.dp) { vm.openPlaylist(p) })
                        Text(p.title, color = MirageCream, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Три прыгающих столбика: «волна играет». */
@Composable
private fun MirageBars(color: Color) {
    val t = rememberInfiniteTransition(label = "bars")
    val h = listOf(420, 300, 520).map { ms -> t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(ms), RepeatMode.Reverse), label = "bar") }
    androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
        val w = size.width / 5
        h.forEachIndexed { i, v ->
            val bar = size.height * 0.8f * v.value
            drawRoundRect(color, androidx.compose.ui.geometry.Offset(w * (i * 2), size.height * 0.9f - bar), androidx.compose.ui.geometry.Size(w, bar), androidx.compose.ui.geometry.CornerRadius(w / 2))
        }
    }
}
