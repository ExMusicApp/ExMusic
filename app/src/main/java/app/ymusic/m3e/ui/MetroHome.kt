package app.ymusic.m3e.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ymusic.m3e.AppViewModel
import app.ymusic.m3e.DEFAULT_WAVE
import app.ymusic.m3e.R
import app.ymusic.m3e.data.Provider

/** Главная в стиле UWP: «Моя волна», станции, недавнее, чарт и новинки на одном экране. */
@Composable
internal fun MetroHome(vm: AppViewModel, onHistory: () -> Unit, onNew: () -> Unit, onChart: () -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(st.loggedIn, st.activeToken) { vm.loadNewReleases(); vm.loadChart() }
    val history = st.syncedHistory.ifEmpty { st.history }.distinctBy { it.id }.take(12)
    val main = st.waveOn && st.waveStation == DEFAULT_WAVE
    val moods = if (st.account?.provider != Provider.YANDEX) emptyList() else listOf(
        Triple("Бодрое", "mood:energetic", 0xFFFF6B4A), Triple("Весёлое", "mood:happy", 0xFFE0538F),
        Triple("Спокойное", "mood:calm", 0xFF4A90E2), Triple("Грустное", "mood:sad", 0xFF7A6FA8),
        Triple("Тренировка", "activity:workout", 0xFFD9443A), Triple("Для работы", "activity:work-background", 0xFF4FA66A),
    )
    val accent = MaterialTheme.colorScheme.primary
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = dockInset() + 16.dp)) {
        item {
            Column(
                // Без indication: иначе подложка всего блока подсвечивается серым.
                Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null) { if (main) vm.togglePlay() else vm.startWave() }.padding(vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(180.dp).border(3.dp, accent, CircleShape), contentAlignment = Alignment.Center) {
                    MetroPlayIcon(main && st.isPlaying, 64.dp, accent)
                }
                Text(ActiveProvider.waveTitle, Modifier.padding(top = 16.dp), fontSize = 34.sp, fontWeight = FontWeight.Light)
            }
        }
        if (moods.isNotEmpty()) item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(moods) { (name, id, color) ->
                    Box(Modifier.size(104.dp).background(Color(color)).clickable { vm.startWave(listOf(id), "${AppLang.tr("Волна")}: ${AppLang.tr(name)}") }.padding(8.dp), contentAlignment = Alignment.BottomStart) {
                        Text(name, color = Color.Black, fontSize = 14.sp)
                    }
                }
            }
        }
        if (st.account?.provider == Provider.YANDEX) item {
            Box(Modifier.padding(16.dp).fillMaxWidth().background(accent).clickable { UnboxingNav.open = true }.padding(20.dp)) {
                Text("Распаковка 2026", color = MaterialTheme.colorScheme.onPrimary, fontSize = 26.sp, fontWeight = FontWeight.Light)
            }
        }
        if (history.isNotEmpty()) {
            item { MetroHead("недавно слушали", onHistory) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(history) { i, t -> MetroTile(t.cover(300), t.title) { vm.play(history, i) } }
                }
            }
        }
        if (st.newReleases.isNotEmpty()) {
            item { MetroHead("новинки", onNew) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(st.newReleases.take(12)) { a -> MetroTile(a.cover(300), a.title) { vm.openAlbum(a) } }
                }
            }
        }
        if (st.chart.isNotEmpty()) {
            item { MetroHead("чарт", onChart) }
            itemsIndexed(st.chart.take(10)) { i, t ->
                Row(Modifier.fillMaxWidth().clickable { vm.play(st.chart, i) }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(t.cover(200), Modifier.size(48.dp))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artists, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetroHead(text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = 26.sp, fontWeight = FontWeight.Light)
        Text("  ›", fontSize = 26.sp, fontWeight = FontWeight.Light, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun MetroTile(cover: String?, title: String, onClick: () -> Unit) {
    Column(Modifier.width(132.dp).clickable(onClick = onClick)) {
        Cover(cover, Modifier.size(132.dp))
        Text(title, Modifier.padding(top = 4.dp), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Управление как в UWP-клиенте: дизлайк, назад, play в кольце, вперёд, лайк. */
@Composable
internal fun MetroPlayRow(vm: AppViewModel, liked: Boolean) {
    val st by vm.state.collectAsStateWithLifecycle()
    val t = st.nowPlaying ?: return
    @Composable
    fun Key(icon: Int, title: String, size: Int, onClick: () -> Unit) {
        Box(Modifier.size(56.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), title, Modifier.size(size.dp))
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        if (t.isLocal || !ActiveProvider.caps.dislikes) Spacer(Modifier.size(56.dp)) else Key(if (t.id in st.dislikedIds) R.drawable.ms_thumb_down else R.drawable.ms_thumb_down_outline, "Не нравится", 24) { vm.toggleDislike(t) }
        Key(R.drawable.ms_skip_previous, "Назад", 36) { vm.previous() }
        Box(
            Modifier.size(80.dp).border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape).clickable { vm.togglePlay() },
            contentAlignment = Alignment.Center,
        ) { MetroPlayIcon(st.isPlaying, 40.dp) }
        Key(R.drawable.ms_skip_next, "Вперёд", 36) { vm.next() }
        if (t.isLocal) Spacer(Modifier.size(56.dp)) else Key(if (liked) R.drawable.ms_favorite else R.drawable.ms_favorite_border, "Нравится", 24) { vm.toggleLike(t) }
    }
}
