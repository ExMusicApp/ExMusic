package app.ymusic.m3e.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import android.os.SystemClock
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ymusic.m3e.AppViewModel
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ymusic.m3e.R

// Оболочка UWP: шапка с «гамбургером» и боковая панель разделов, как в версии для Windows.

private val BarHeight = 48.dp

/** Свайп вправо от левой части экрана открывает боковую панель, влево — закрывает. */
internal fun Modifier.metroSwipe(open: Boolean, onOpen: (Boolean) -> Unit): Modifier = pointerInput(open) {
    val zone = 72.dp.toPx()
    val need = 48.dp.toPx()
    awaitEachGesture {
        // Initial: жест разбираем раньше списков и листания вкладок.
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!open && (down.position.x > zone || down.position.y > size.height - 120.dp.toPx())) return@awaitEachGesture
        var fired = false
        while (true) {
            val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            if (!c.pressed) break
            val d = c.position - down.position
            val dx = if (open) -d.x else d.x
            if (!fired && kotlin.math.abs(d.y) > need && kotlin.math.abs(d.y) > dx) break
            if (!fired && dx > need && dx > kotlin.math.abs(d.y) * 1.5f) { fired = true; onOpen(!open) }
            if (fired || (dx > 8.dp.toPx() && dx > kotlin.math.abs(d.y))) c.consume()
        }
    }
}

@Composable
internal fun MetroTopBar(title: String, onMenu: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(cs.background).statusBarsPadding().height(BarHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Значок «три полоски» рисуем сами: так он такой же тонкий, как в Windows.
        Column(
            Modifier.size(BarHeight).clickable(onClickLabel = "Меню", onClick = onMenu),
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            repeat(3) { Box(Modifier.size(18.dp, 1.5.dp).background(cs.onBackground)) }
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = cs.onBackground)
    }
}

@Composable
internal fun MetroPane(
    visible: Boolean, tabs: List<Tab>, tab: Tab, bottomPx: Int,
    onSelect: (Tab) -> Unit, onSettings: () -> Unit, onDismiss: () -> Unit,
) {
    // 0 — панель спрятана за левым краем, 1 — открыта. Быстрый разгон и мягкое торможение, как в Windows.
    val shown by animateFloatAsState(
        if (visible) 1f else 0f, tween(animMs(250), easing = CubicBezierEasing(0.1f, 0.9f, 0.2f, 1f)), label = "metroPane",
    )
    if (!visible && shown == 0f) return
    val bottom = with(LocalDensity.current) { bottomPx.toDp() }
    // Мини-плеер внизу остаётся открытым и доступным.
    Box(
        Modifier.fillMaxSize().statusBarsPadding().padding(top = BarHeight, bottom = bottom)
            .metroSwipe(true) { onDismiss() }
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
    ) {
        Column(
            Modifier.width(252.dp).fillMaxHeight().graphicsLayer { translationX = -size.width * (1f - shown) }.background(MaterialTheme.colorScheme.surfaceContainer)
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            tabs.forEach { t -> PaneItem(t.title, t.icon, t == tab) { onSelect(t) } }
            Spacer(Modifier.weight(1f))
            PaneItem("Настройки", R.drawable.ms_settings, false, onSettings)
        }
    }
}

@Composable
private fun PaneItem(title: String, icon: Int, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().height(BarHeight)
            .background(if (selected) cs.onSurface.copy(alpha = 0.07f) else cs.surfaceContainer)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(24.dp).background(if (selected) cs.primary else androidx.compose.ui.graphics.Color.Transparent))
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(20.dp))
        }
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Нижняя панель плеера во всю ширину: тонкая полоса прогресса, обложка, название и кнопки. */
@Composable
internal fun MetroMiniBar(vm: AppViewModel, onOpen: () -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()
    val pos by vm.positionMs.collectAsStateWithLifecycle()
    val t = st.nowPlaying ?: return
    val cs = MaterialTheme.colorScheme
    var drag by remember { mutableFloatStateOf(0f) }
    val shift by animateFloatAsState(drag, label = "metroMiniSwipe")
    Column(
        Modifier.fillMaxWidth().background(cs.surfaceContainer)
            .pointerInput(Unit) {
                var sum = 0f
                var start = 0L
                detectHorizontalDragGestures(
                    onDragStart = { sum = 0f; start = SystemClock.uptimeMillis() },
                    onDragEnd = {
                        val flick = SystemClock.uptimeMillis() - start < 250 && kotlin.math.abs(sum) > 24.dp.toPx()
                        if (flick || kotlin.math.abs(sum) > size.width * 0.2f) {
                            Haptics.click()
                            if (sum < 0f) vm.next() else vm.skipPrevious()
                        }
                        drag = 0f
                    },
                    onDragCancel = { drag = 0f },
                ) { change, d -> change.consume(); sum += d; drag = sum }
            }
            .clickable(onClick = onOpen),
    ) {
        val part = if (st.durationMs > 0) (pos.toFloat() / st.durationMs).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height(2.dp).background(cs.onSurface.copy(alpha = 0.08f))) {
            Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(cs.primary))
        }
        Row(Modifier.fillMaxWidth().height(64.dp).graphicsLayer { translationX = shift * 0.35f }, verticalAlignment = Alignment.CenterVertically) {
            Cover(t.cover(200), Modifier.size(64.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                Text(t.artists, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            BarKey(R.drawable.ms_skip_previous, "Предыдущий") { vm.previous() }
            Box(Modifier.size(44.dp).border(1.5.dp, Color(0xFF777777), CircleShape).clip(CircleShape).clickable { vm.togglePlay() }, contentAlignment = Alignment.Center) {
                MetroPlayIcon(st.isPlaying, 24.dp)
            }
            BarKey(R.drawable.ms_skip_next, "Следующий") { vm.next() }
        }
    }
}

@Composable
private fun BarKey(icon: Int, title: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(painterResource(icon), title) }
}

/** Радио: станции кругами в сетке. */
@Composable
internal fun MetroRadio(vm: AppViewModel) {
    val st by vm.state.collectAsStateWithLifecycle()
    val moods = if (st.account?.provider != app.ymusic.m3e.data.Provider.YANDEX) emptyList() else listOf(
        "Бодрое" to "mood:energetic", "Весёлое" to "mood:happy", "Спокойное" to "mood:calm",
        "Грустное" to "mood:sad", "Тренировка" to "activity:workout", "Для работы" to "activity:work-background",
    )
    val stations: List<Pair<String, () -> Unit>> = listOf<Pair<String, () -> Unit>>(ActiveProvider.waveTitle to { vm.startWave() }) +
        moods.map { (name, id) -> name to { vm.startWave(listOf(id), "Волна: $name") } }
    val colors = listOf(0xFFFFCC00, 0xFFFF6B4A, 0xFFE0538F, 0xFF4A90E2, 0xFF7A6FA8, 0xFFD9443A, 0xFF4FA66A)
    LazyVerticalGrid(GridCells.Adaptive(140.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = dockInset() + 16.dp)) {
        itemsIndexed(stations) { i, (name, play) ->
            Column(Modifier.padding(8.dp).clickable(onClick = play), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape).background(Color(colors[i % colors.size])), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ms_apple_radio), null, Modifier.size(48.dp), tint = Color.Black)
                }
                Text(name, Modifier.padding(top = 8.dp), maxLines = 2)
            }
        }
    }
}
