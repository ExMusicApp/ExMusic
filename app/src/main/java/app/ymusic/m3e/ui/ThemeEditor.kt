package app.ymusic.m3e.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Card
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import java.io.OutputStreamWriter

@Composable
internal fun ThemeEditorDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var themeName by remember { mutableStateOf("my-theme") }
    var error by remember { mutableStateOf<String?>(null) }
    var editingColor by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching { context.contentResolver.openOutputStream(uri)?.use { OutputStreamWriter(it).use { w -> w.write(ExthemeCodec.export(context)) } }; AppToast.success("Тема экспортирована") }
            .onFailure { AppToast.error("Не удалось экспортировать тему") }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { context.contentResolver.openInputStream(uri)?.use { readThemeText(it) } ?: "" }
            .mapCatching { ExthemeCodec.import(context, it).getOrThrow() }
            .onSuccess { AppToast.success("Тема импортирована") }
            .onFailure { error = it.message ?: "Не удалось прочитать файл" }
    }
    val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && ThemeSettings.importBackground(uri)) AppToast.success("Фон установлен")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Редактор тем") },
        text = {
            Column {
            ThemePreview()
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Здесь можно собрать тему, сохранить её в .extheme и перенести на другое устройство.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(themeName, { themeName = it }, label = { Text("Имя темы") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { exportLauncher.launch("${themeName.ifBlank { "my-theme" }}.extheme") }) { Text("Экспорт") }
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*")) }) { Text("Импорт") }
                }
                ThemeLibrary(themeName) { error = it }
                Divider()
                Text("Палитра", style = MaterialTheme.typography.titleMedium)
                EditorColorRow("Основной цвет", ThemeSettings.accent ?: MaterialTheme.colorScheme.primary.toArgb()) { editingColor = "accent" }
                AccentSlot.entries.forEach { slot ->
                    EditorColorRow(slot.title, ThemeSettings.slotColors[slot] ?: MaterialTheme.colorScheme.primary.toArgb()) { editingColor = slot.key }
                }
                Divider()
                Text("Геометрия и масштаб", style = MaterialTheme.typography.titleMedium)
                Text("Масштаб интерфейса: ${(ThemeSettings.uiScale * 100).toInt()}%")
                Slider(ThemeSettings.uiScale, { ThemeSettings.updateUiScale(it) }, valueRange = ThemeSettings.MIN_UI_SCALE..ThemeSettings.MAX_UI_SCALE)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Форма элементов", Modifier.weight(1f))
                    TextButton(onClick = { val all = IconShape.entries; ThemeSettings.updateIconShape(all[(all.indexOf(ThemeSettings.iconShape) + 1) % all.size]) }) { Text(ThemeSettings.iconShape.title) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Форма аватаров", Modifier.weight(1f))
                    TextButton(onClick = { val all = AvatarShape.entries; ThemeSettings.updateAvatarShape(all[(all.indexOf(ThemeSettings.avatarShape) + 1) % all.size]) }) { Text(ThemeSettings.avatarShape.title) }
                }
                Divider()
                Text("Текст и значки", style = MaterialTheme.typography.titleMedium)
                StyleColor("Цвет текста", "text") { editingColor = "text" }
                StyleColor("Цвет значков", "icon") { editingColor = "icon" }
                Divider()
                Text("Док-панель", style = MaterialTheme.typography.titleMedium)
                StyleColor("Цвет панели", "dock") { editingColor = "dock" }
                StyleSlider("Непрозрачность островка", "dockOpacity", "${(ThemeStyle.value("dockOpacity") * 100).toInt()}%")
                DockSlider("Скругление", UiStyle.dockCorner, 8f..40f, UiStyle::updateDockCorner)
                DockSlider("Отступ по бокам", UiStyle.dockSide, 0f..48f, UiStyle::updateDockSide)
                DockSlider("Отступ снизу", UiStyle.dockBottom, 0f..64f, UiStyle::updateDockBottom)
                val aligns = listOf("по центру", "слева", "справа")
                TextButton(onClick = { UiStyle.updateDockAlign((UiStyle.dockAlign + 1) % 3) }) { Text("Положение: ${aligns[UiStyle.dockAlign]}") }
                Divider()
                Text("Прозрачность, градиент и размеры", style = MaterialTheme.typography.titleMedium)
                StyleSlider("Непрозрачность панелей", "surfaceAlpha", "${(ThemeStyle.surfaceAlpha * 100).toInt()}%")
                StyleSlider("Сила градиента", "gradient", "${(ThemeStyle.gradient * 100).toInt()}%")
                StyleSlider("Размер кнопок", "buttonScale", "${(ThemeStyle.buttonScale * 100).toInt()}%")
                StyleSlider("Отступы по краям экрана", "screenPadding", "${ThemeStyle.screenPadding.toInt()} dp")
                Divider()
                Text("Фон", style = MaterialTheme.typography.titleMedium)
                Text(if (ThemeSettings.backgroundPath == null) "Фоновая фотография не выбрана" else "Своя фотография используется во всех темах", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { imageLauncher.launch(arrayOf("image/*")) }) { Text("Выбрать фото") }
                    OutlinedButton(onClick = { ThemeSettings.clearBackground() }) { Text("Очистить") }
                }
                if (ThemeSettings.backgroundPath != null) {
                    StyleSlider("Видимость фото", "photoAlpha", "${(ThemeStyle.value("photoAlpha") * 100).toInt()}%")
                    StyleSlider("Затемнение", "photoDim", "${(ThemeStyle.value("photoDim") * 100).toInt()}%")
                    StyleSlider("Размытие (Android 12+)", "photoBlur", "${ThemeStyle.value("photoBlur").toInt()}")
                    StyleSlider("Позиция по горизонтали", "photoX", "${(ThemeStyle.value("photoX") * 100).toInt()}")
                    StyleSlider("Позиция по вертикали", "photoY", "${(ThemeStyle.value("photoY") * 100).toInt()}")
                }
                Divider()
                Text("Поведение и эффекты", style = MaterialTheme.typography.titleMedium)
                EditorToggle("AMOLED", ThemeSettings.amoled, ThemeSettings::updateAmoled)
                EditorToggle("Островная панель", ThemeSettings.dockIsland, ThemeSettings::updateDockIsland)
                EditorToggle("Размытие док-панели", ThemeSettings.dockBlur, ThemeSettings::updateDockBlur)
                EditorToggle("Свечение проигрывателя", ThemeSettings.glowPlayer, ThemeSettings::updateGlowPlayer)
                EditorToggle("Свечение волны", ThemeSettings.glowWave, ThemeSettings::updateGlowWave)
                Divider()
                Text("Свои кнопки", style = MaterialTheme.typography.titleMedium)
                Text("Кнопки сохраняются в теме. Нажмите на значок или команду, чтобы сменить. Кнопки открываются плавающим меню слева внизу.", style = MaterialTheme.typography.bodySmall)
                val buttons = ThemeSettings.customButtons
                fun change(i: Int, b: ExthemeButton?) = ThemeSettings.applyCustomButtons(buttons.toMutableList().also { if (b == null) it.removeAt(i) else it[i] = b })
                buttons.forEachIndexed { index, b ->
                    OutlinedTextField(b.title, { change(index, b.copy(title = it)) }, label = { Text("Название") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val icons = ThemeIcons.keys.toList()
                        androidx.compose.material3.IconButton(onClick = { change(index, b.copy(icon = icons[(icons.indexOf(b.icon) + 1) % icons.size])) }) {
                            Icon(painterResource(themeIcon(b.icon)), AppLang.tr("Сменить значок"))
                        }
                        val all = ThemeCommand.entries
                        val command = all.firstOrNull { it.id == b.action }
                        TextButton(onClick = { change(index, b.copy(action = all[(all.indexOf(command) + 1) % all.size].id)) }, modifier = Modifier.weight(1f)) { Text(command?.title ?: b.action) }
                        TextButton(onClick = { change(index, null) }) { Text("Удалить") }
                    }
                }
                OutlinedButton(onClick = { ThemeSettings.applyCustomButtons(buttons + ExthemeButton("Новая кнопка")) }, modifier = Modifier.fillMaxWidth()) { Text("Добавить кнопку") }
                Spacer(Modifier.height(8.dp))
            }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } },
    )
    error?.let { message ->
        AlertDialog(
            onDismissRequest = { error = null },
            title = { Text("Тема не изменена") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("Понятно") } },
        )
    }
    val own = editingColor?.takeIf { it == "text" || it == "icon" || it == "dock" }
    if (own != null) {
        fun set(argb: Int?) { ThemeStyle.updateColor(own, argb); editingColor = null }
        ColorPickerDialog("Цвет", ThemeStyle.argb(own), { editingColor = null }, { set(it) }, onReset = { set(null) })
    }
    val color = editingColor
    if (color != null && own == null) {
        val current = if (color == "accent") ThemeSettings.accent else AccentSlot.entries.firstOrNull { it.key == color }?.let { ThemeSettings.slotColors[it] }
        ColorPickerDialog("Цвет", current, { editingColor = null }, { picked ->
            if (color == "accent") ThemeSettings.updateAccent(picked) else AccentSlot.entries.firstOrNull { it.key == color }?.let { ThemeSettings.updateSlot(it, picked) }
            editingColor = null
        }, onReset = {
            if (color == "accent") ThemeSettings.updateAccent(null) else AccentSlot.entries.firstOrNull { it.key == color }?.let { ThemeSettings.updateSlot(it, null) }
            editingColor = null
        })
    }
}

@Composable
private fun EditorColorRow(title: String, color: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        FilterChip(selected = false, onClick = onClick, label = { Text("#${colorHex(color)}") }, leadingIcon = { Spacer(Modifier.size(12.dp)) })
    }
}

@Composable
private fun EditorToggle(title: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        androidx.compose.material3.Switch(checked, onChecked)
    }
}

@Composable
internal fun StyleSlider(title: String, key: String, value: String) {
    Text("$title: $value")
    val current = ThemeStyle.value(key)
    Slider(current, { ThemeStyle.update(key, it) }, valueRange = ThemeStyle.ranges.getValue(key))
}

/** Миниатюра приложения: закреплена над настройками и меняется сразу. */
@Composable
private fun ThemePreview() {
    val path = ThemeSettings.backgroundPath
    val photo = remember(path) { path?.let { android.graphics.BitmapFactory.decodeFile(it)?.asImageBitmap() } }
    val brush = themeGradient()
    val strength = ThemeStyle.gradient
    // У диалога своя плотность, поэтому масштаб интерфейса применяем здесь.
    val screen = LocalContext.current.resources.displayMetrics.density
    CompositionLocalProvider(LocalDensity provides Density(screen * ThemeSettings.uiScale, LocalDensity.current.fontScale)) {
        Box(
            Modifier.fillMaxWidth().padding(bottom = 8.dp)
                .drawWithContent { drawContent(); if (strength > 0f) drawRect(brush, alpha = strength) }
                .background(MaterialTheme.colorScheme.background),
        ) {
            if (photo != null) ThemePhoto(photo, Modifier.matchParentSize())
            Card(Modifier.fillMaxWidth().padding(horizontal = ThemeStyle.screenPadding.dp + 8.dp, vertical = 8.dp), shape = MaterialTheme.shapes.large) {
                Column(Modifier.padding(10.dp)) {
                    Text("Предпросмотр", color = MaterialTheme.colorScheme.onSurface)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {}) { Text("Слушать") }
                        ThemeSettings.customButtons.take(4).forEach { Icon(painterResource(themeIcon(it.icon)), it.title, tint = MaterialTheme.colorScheme.primary) }
                    }
                    // Макет док-панели.
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp)
                            .background((ThemeStyle.color("dock") ?: MaterialTheme.colorScheme.surfaceContainerHigh).copy(alpha = ThemeStyle.value("dockOpacity")), androidx.compose.foundation.shape.RoundedCornerShape(UiStyle.dockCorner.dp))
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        listOf("home", "library", "search", "person").forEach { Icon(painterResource(themeIcon(it)), null) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleColor(title: String, key: String, onClick: () -> Unit) {
    val argb = ThemeStyle.argb(key)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        TextButton(onClick = onClick) { Text(if (argb == null) "Из темы" else "#${colorHex(argb)}") }
    }
}

@Composable
internal fun DockSlider(title: String, value: Int, range: ClosedFloatingPointRange<Float>, onChange: (Int) -> Unit) {
    Text("$title: $value dp")
    Slider(value.toFloat(), { onChange(it.toInt()) }, valueRange = range)
}
