package app.ymusic.m3e.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.composed
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import kotlinx.coroutines.delay
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ymusic.m3e.AppViewModel
import app.ymusic.m3e.data.Track

/** Открыта ли очередь внутри glass-плеера. */
internal object AppleQueueUi {
    var open by mutableStateOf(false)
    var version by mutableIntStateOf(0)
}


/** «История» выше, «На очереди» ниже: потяните список вниз, чтобы увидеть историю (как в Apple Music). */
@Composable
internal fun AppleQueue(vm: AppViewModel, modifier: Modifier) {
    val st by vm.state.collectAsStateWithLifecycle()
    val now = st.nowPlaying ?: return
    val next = remember(now.id, AppleQueueUi.version, st.sessionLabel) { vm.upNext() }
    // Старые сверху, недавние — прямо над текущим треком.
    val history = remember(st.sessionHistory, now.id) { st.sessionHistory.filter { it.id != now.id }.asReversed() }
    val header = if (history.isEmpty()) 0 else history.size + 1
    val list = rememberLazyListState(header)

    val born = remember { android.os.SystemClock.uptimeMillis() }
    // Строки «всплывают» снизу одна за другой пружиной; при прокрутке (например, к истории) — без задержки.
    fun Modifier.floating(i: Int): Modifier = composed {
        val p = remember { Animatable(if (ThemeSettings.optimize) 1f else 0f) }
        LaunchedEffect(Unit) {
            if (android.os.SystemClock.uptimeMillis() - born < 400) delay(i.coerceIn(0, 8) * 35L)
            p.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 240f))
        }
        graphicsLayer {
            val v = p.value
            alpha = v.coerceIn(0f, 1f)
            translationY = (1f - v) * 56.dp.toPx()
            scaleX = 0.92f + 0.08f * v
            scaleY = 0.92f + 0.08f * v
        }
    }

    LazyColumn(modifier, state = list) {
        if (history.isNotEmpty()) {
            item(key = "history_title") {
                Row(Modifier.fillMaxWidth().floating(0).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("История", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("Очистить", Modifier.clickable { vm.clearSessionHistory() }.padding(4.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                }
            }
            itemsIndexed(history, key = { _, it -> "h_" + it.id }) { i, t -> QueueRow(t, Modifier.floating(history.size - i).clickable { vm.playFromHistory(t) }) }
        }
        item(key = "now") {
            Column(Modifier.fillMaxWidth()) {
                QueueRow(now, Modifier.padding(vertical = 6.dp), big = true)
                Row(Modifier.fillMaxWidth().floating(1).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("На очереди", color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        if (st.sessionLabel.isNotBlank()) Text("Из: ${st.sessionLabel}", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f), fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
        }
        val seen = HashMap<String, Int>()
        val keys = next.map { t -> val n = seen.merge(t.id, 1, Int::plus); "q_${t.id}_$n" }
        itemsIndexed(next, key = { i, _ -> keys[i] }) { i, t ->
            val index by rememberUpdatedState(i)
            var dy by remember { mutableFloatStateOf(0f) }
            Row(
                Modifier.floating(i + 2).zIndex(if (dy != 0f) 1f else 0f).graphicsLayer { translationY = dy }.clickable { vm.playUpNext(index); AppleQueueUi.version++ },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QueueRow(t, Modifier.weight(1f))
                // Ручка: перетаскивание меняет порядок.
                Text(
                    "≡", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f), fontSize = 26.sp,
                    modifier = Modifier.pointerInput(keys[i]) {
                        detectVerticalDragGestures(onDragEnd = { dy = 0f; AppleQueueUi.version++ }, onDragCancel = { dy = 0f; AppleQueueUi.version++ }) { change, d ->
                            change.consume()
                            dy += d
                            val row = 60.dp.toPx()
                            val shift = (dy / row).toInt()
                            if (shift != 0) {
                                val to = (index + shift).coerceIn(0, vm.upNext().lastIndex)
                                if (to != index) { vm.moveUpNext(index, to); AppleQueueUi.version++ }
                                dy -= shift * row
                            }
                        }
                    }.padding(horizontal = 12.dp, vertical = 14.dp),
                )
            }
        }
    }
}

@Composable
private fun QueueRow(t: Track, modifier: Modifier = Modifier, big: Boolean = false) {
    val size = if (big) 64.dp else 48.dp
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(
            t.cover(200),
            (if (big) Modifier.onGloballyPositioned { QueueFlight.thumb = it.boundsInRoot() }
                .graphicsLayer { alpha = if (QueueFlight.flying) 0f else 1f } else Modifier)
                .size(size).clip(RoundedCornerShape(8.dp)),
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(t.title, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (big) FontWeight.Bold else FontWeight.Normal)
            Text(t.artists, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Pill(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.padding(start = 8.dp).size(36.dp).clip(RoundedCornerShape(50))
            .then(Modifier.clickable(onClick = onClick)),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f), fontSize = 20.sp, fontWeight = if (on) FontWeight.Black else FontWeight.Normal) }
}

/** Перелёт большой обложки в строку «сейчас играет» очереди и обратно. */
internal object QueueFlight {
    var thumb by mutableStateOf(androidx.compose.ui.geometry.Rect.Zero)
    var flying by mutableStateOf(false)
}
