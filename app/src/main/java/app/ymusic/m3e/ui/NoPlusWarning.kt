package app.ymusic.m3e.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

private const val PLUS_URL = "https://plus.yandex.ru/"
private const val SEEN_KEY = "no_plus_warning_accepted"

/**
 * Предупреждение для аккаунта Яндекса без Плюса. Закрывается только кнопкой «Закрыть» после галочки
 * и после этого больше не показывается.
 */
@Composable
internal fun NoPlusWarning() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("no_plus", Context.MODE_PRIVATE) }
    var show by remember { mutableStateOf(!prefs.getBoolean(SEEN_KEY, false)) }
    var accepted by rememberSaveable { mutableStateOf(false) }
    if (!show) return

    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text("У вас нет Яндекс Плюса") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Сервер Яндекс Музыки может отдавать полные версии треков и без активного Плюса. Доступность Lossless и скачивания зависит от ответа сервера и может измениться.")
                Text("Приложение не является официальным клиентом Яндекс Музыки. Использование стороннего клиента может быть связано с ограничениями со стороны сервиса. Статус подписки определяется отдельно и не гарантирует доступность всех функций.")
                Row(
                    Modifier.fillMaxWidth()
                        .toggleable(accepted, role = Role.Checkbox) { accepted = it }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = accepted, onCheckedChange = null)
                    Text("Я прочитал и согласен", Modifier.padding(start = 12.dp))
                }
                Button(
                    onClick = {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PLUS_URL))) }
                            .onFailure { AppToast.error("Не удалось открыть ссылку") }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Купить Яндекс Плюс") }
            }
        },
        confirmButton = {
            TextButton(
                enabled = accepted,
                onClick = { prefs.edit().putBoolean(SEEN_KEY, true).apply(); show = false },
            ) { Text("Закрыть") }
        },
    )
}
