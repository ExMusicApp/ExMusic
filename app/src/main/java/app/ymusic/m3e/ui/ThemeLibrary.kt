package app.ymusic.m3e.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.io.InputStream

private const val MAX_THEME_BYTES = 50 * 1024 * 1024

/** Читает файл темы, не давая огромному файлу занять всю память. */
internal fun readThemeText(input: InputStream): String {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    while (true) {
        val n = input.read(buf)
        if (n < 0) break
        require(out.size() + n <= MAX_THEME_BYTES) { "Файл темы слишком большой" }
        out.write(buf, 0, n)
    }
    return out.toString("UTF-8")
}

private fun themeFile(dir: File, name: String): File {
    val clean = name.replace('/', '_').replace('\\', '_').trim().trim('.').take(50)
    require(clean.isNotBlank()) { "Введите имя темы" }
    return File(dir, "$clean.extheme")
}

/** Пишет через временный файл, чтобы сбой не испортил уже сохранённую тему. */
private fun writeTheme(target: File, text: String) {
    val tmp = File(target.parentFile, "${target.name}.tmp")
    tmp.writeText(text)
    require(tmp.renameTo(target)) { "Не удалось сохранить тему" }
}

private enum class Ask { Overwrite, Rename, Delete, Reset }

@Composable
internal fun ThemeLibrary(name: String, onError: (String) -> Unit) {
    val context = LocalContext.current
    val dir = remember { File(context.filesDir, "themes").apply { mkdirs() } }
    fun scan() = dir.listFiles { f -> f.extension == "extheme" }.orEmpty().sortedBy { it.name.lowercase() }
    var themes by remember { mutableStateOf(scan()) }
    var ask by remember { mutableStateOf<Pair<Ask, File?>?>(null) }
    var newName by remember { mutableStateOf("") }
    fun attempt(block: () -> Unit) {
        runCatching(block).onFailure { onError(it.message ?: "Операция не выполнена") }
        themes = scan()
    }
    fun save(f: File) = attempt { writeTheme(f, ExthemeCodec.export(context)); AppToast.success("Тема сохранена") }

    Text("Мои темы", style = MaterialTheme.typography.titleMedium)
    Row {
        TextButton(onClick = { attempt { val f = themeFile(dir, name); if (f.exists()) { ask = Ask.Overwrite to f } else { save(f) } } }) { Text("Сохранить текущую") }
        TextButton(onClick = { ask = Ask.Reset to null }) { Text("Сбросить") }
    }
    if (themes.isEmpty()) Text("Пока нет сохранённых тем", style = MaterialTheme.typography.bodySmall)
    themes.forEach { f ->
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(f.nameWithoutExtension, Modifier.weight(1f))
                TextButton(onClick = { attempt { ExthemeCodec.import(context, f.inputStream().use(::readThemeText)).getOrThrow() } }) { Text("Применить") }
            }
            Row {
                TextButton(onClick = {
                    attempt {
                        var i = 1
                        var copy = themeFile(dir, "${f.nameWithoutExtension.take(40)} ${AppLang.tr("копия")}")
                        while (copy.exists()) copy = themeFile(dir, "${f.nameWithoutExtension.take(40)} ${AppLang.tr("копия")} ${++i}")
                        f.copyTo(copy)
                    }
                }) { Text("Копия") }
                TextButton(onClick = { newName = f.nameWithoutExtension; ask = Ask.Rename to f }) { Text("Имя") }
                TextButton(onClick = { ask = Ask.Delete to f }) { Text("Удалить") }
            }
        }
    }
    ask?.let { (kind, file) ->
        AlertDialog(
            onDismissRequest = { ask = null },
            title = {
                Text(when (kind) {
                    Ask.Overwrite -> "Заменить сохранённую тему?"
                    Ask.Rename -> "Новое имя"
                    Ask.Delete -> "Удалить тему?"
                    Ask.Reset -> "Сбросить к стандартной теме?"
                })
            },
            text = {
                if (kind == Ask.Rename) OutlinedTextField(newName, { newName = it }, singleLine = true)
                else Text(file?.nameWithoutExtension ?: "Несохранённое оформление и свои кнопки пропадут.")
            },
            confirmButton = {
                TextButton(onClick = {
                    ask = null
                    when (kind) {
                        Ask.Overwrite -> save(file!!)
                        Ask.Rename -> attempt {
                            val to = themeFile(dir, newName)
                            if (to != file) {
                                require(!to.exists()) { "Тема с таким именем уже есть" }
                                require(file!!.renameTo(to)) { "Не удалось переименовать тему" }
                            }
                        }
                        Ask.Delete -> attempt { require(file!!.delete()) { "Не удалось удалить тему" } }
                        Ask.Reset -> attempt { ExthemeCodec.reset(context).getOrThrow() }
                    }
                }) { Text("Да") }
            },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Отмена") } },
        )
    }
}
