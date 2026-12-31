package app.ymusic.m3e.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ymusic.m3e.AppViewModel
import app.ymusic.m3e.R
import app.ymusic.m3e.data.Track
import app.ymusic.m3e.dlna.DlnaCast

/** Окно выбора DLNA-устройства — одно на всё приложение, открывается из меню «⋮» и из «Вывода звука». */
internal object DlnaDialogHost {
    var open by mutableStateOf(false)
        private set
    /** Трек из меню списка: после выбора устройства включается именно он. */
    var track: Track? = null
        private set

    fun show(t: Track? = null) { track = t; open = true }
    fun close() { open = false; track = null }
}

/** Пункт меню «⋮». */
@Composable
internal fun CastMenuItem(t: Track, close: () -> Unit) {
    DropdownMenuItem(
        text = { Text("Транслировать (DLNA)") },
        leadingIcon = { Icon(painterResource(R.drawable.ms_airplay_like), null) },
        onClick = { close(); DlnaDialogHost.show(t) },
    )
}

@Composable
internal fun DlnaDialog(vm: AppViewModel) {
    val cast by DlnaCast.state.collectAsStateWithLifecycle()
    val ui by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { DlnaCast.scan() }
    AlertDialog(
        onDismissRequest = { DlnaDialogHost.close() },
        title = { Text("Транслировать на устройство") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                cast.devices.forEach { d ->
                    val selected = d.id == cast.active?.id
                    Row(
                        Modifier.fillMaxWidth().clip(containerShape(16)).clickable {
                            val t = DlnaDialogHost.track
                            vm.releaseConnect()
                            if (t != null && t.id != ui.nowPlaying?.id) vm.playFromHistory(t)
                            DlnaCast.connect(d)
                        }.padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val sub = if (selected && cast.loading) "Подключение…" else d.model
                            Text(
                                sub, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (cast.scanning) Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Поиск устройств…", style = MaterialTheme.typography.bodySmall)
                } else {
                    if (cast.devices.isEmpty()) Text(
                        "Устройств не найдено. Телевизор или ресивер должен быть включён и подключён к той же Wi-Fi сети. VPN может мешать поиску.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { DlnaCast.scan() }) { Text("Повторить поиск") }
                }
                cast.error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                val volume = cast.volume
                if (cast.active != null && volume != null) {
                    Text("Громкость устройства", style = MaterialTheme.typography.labelLarge)
                    Slider(value = volume.toFloat(), onValueChange = { DlnaCast.setVolume(it.toInt()) }, valueRange = 0f..100f)
                }
                if (cast.active != null) TextButton(onClick = { DlnaCast.disconnect() }) { Text("Вернуть звук на телефон") }
                TextButton(onClick = {
                    runCatching { ctx.startActivity(Intent(Settings.ACTION_CAST_SETTINGS)) }
                }) { Text("Другие способы (трансляция Android)") }
            }
        },
        confirmButton = { TextButton(onClick = { DlnaDialogHost.close() }) { Text("Закрыть") } },
    )
}
