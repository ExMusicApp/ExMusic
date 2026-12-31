package app.ymusic.m3e.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

internal object LiveTheme {
    var open by mutableStateOf(false)
}

/** Панель поверх настоящего приложения: любое изменение сразу видно на самих экранах, между ними можно ходить. */
@Composable
internal fun LiveThemePanel(onOpen: () -> Unit) {
    if (!LiveTheme.open) return
    val context = LocalContext.current
    // Оформление на момент открытия — для «Отменить».
    val before = remember { runCatching { ExthemeCodec.export(context, embed = false) }.getOrNull() }
    var tab by remember { mutableStateOf("Цвета") }
    var onTop by remember { mutableStateOf(false) }
    var collapsed by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !ThemeSettings.importBackground(uri)) AppToast.error("Не удалось открыть фото")
    }
    LaunchedEffect(Unit) { onOpen() }
    BackHandler { LiveTheme.open = false }

    fun set(key: String, argb: Int?) = if (key == "accent") ThemeSettings.updateAccent(argb) else ThemeStyle.updateColor(key, argb)

    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(8.dp)) {
        Surface(
            Modifier.align(if (onTop) Alignment.TopCenter else Alignment.BottomCenter).fillMaxWidth(),
            shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp,
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                Row {
                    TextButton(onClick = { onTop = !onTop }) { Text(if (onTop) "Вниз" else "Вверх") }
                    TextButton(onClick = { collapsed = !collapsed }) { Text(if (collapsed) "Развернуть" else "Свернуть") }
                    TextButton(onClick = {
                        before?.let { ExthemeCodec.import(context, it).onFailure { AppToast.error("Не удалось отменить") } }
                        LiveTheme.open = false
                    }) { Text("Отменить") }
                    TextButton(onClick = { LiveTheme.open = false }) { Text("Готово") }
                }
                if (!collapsed) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Цвета", "Размеры", "Док", "Фон").forEach { t -> FilterChip(selected = tab == t, onClick = { tab = t }, label = { Text(t) }) }
                    }
                    Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                        when (tab) {
                            "Цвета" -> listOf("accent" to "Основной", "text" to "Текст", "icon" to "Значки", "dock" to "Док-панель").forEach { (key, title) ->
                                Text(title)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    listOf(Color.White, Color.Black, Color(0xFFE53935), Color(0xFFFB8C00), Color(0xFF43A047), Color(0xFF1E88E5), Color(0xFF6B4EFF), Color(0xFFD81B60)).forEach { c ->
                                        Box(Modifier.size(32.dp).clip(CircleShape).background(c).clickable { set(key, c.toArgb()) })
                                    }
                                    TextButton(onClick = { picking = key }) { Text("Свой") }
                                    TextButton(onClick = { set(key, null) }) { Text("Сброс") }
                                }
                            }
                            "Размеры" -> {
                                // Масштаб применяем после отпускания, иначе ползунок уезжает из-под пальца.
                                var scale by remember(ThemeSettings.uiScale) { mutableStateOf(ThemeSettings.uiScale) }
                                Text("Масштаб интерфейса: ${(scale * 100).toInt()}%")
                                Slider(scale, { scale = it }, valueRange = ThemeSettings.MIN_UI_SCALE..ThemeSettings.MAX_UI_SCALE, onValueChangeFinished = { ThemeSettings.updateUiScale(scale) })
                                StyleSlider("Размер кнопок", "buttonScale", "${(ThemeStyle.buttonScale * 100).toInt()}%")
                                StyleSlider("Отступы по краям", "screenPadding", "${ThemeStyle.screenPadding.toInt()} dp")
                                StyleSlider("Непрозрачность панелей", "surfaceAlpha", "${(ThemeStyle.surfaceAlpha * 100).toInt()}%")
                                StyleSlider("Градиент", "gradient", "${(ThemeStyle.gradient * 100).toInt()}%")
                                TextButton(onClick = {
                                    LiveTheme.open = false
                                    UiLayout.updateEditMode(true)
                                    LayoutEdit.start(LScreen.HOME)
                                }) { Text("Двигать и менять кнопки на экране") }
                            }
                            "Док" -> {
                                DockSlider("Скругление", UiStyle.dockCorner, 8f..40f, UiStyle::updateDockCorner)
                                DockSlider("Отступ по бокам", UiStyle.dockSide, 0f..48f, UiStyle::updateDockSide)
                                DockSlider("Отступ снизу", UiStyle.dockBottom, 0f..64f, UiStyle::updateDockBottom)
                                StyleSlider("Непрозрачность", "dockOpacity", "${(ThemeStyle.value("dockOpacity") * 100).toInt()}%")
                            }
                            else -> {
                                TextButton(onClick = { photoPicker.launch(arrayOf("image/*")) }) { Text("Выбрать фото") }
                                StyleSlider("Видимость фото", "photoAlpha", "${(ThemeStyle.value("photoAlpha") * 100).toInt()}%")
                                StyleSlider("Затемнение", "photoDim", "${(ThemeStyle.value("photoDim") * 100).toInt()}%")
                                StyleSlider("Размытие", "photoBlur", "${ThemeStyle.value("photoBlur").toInt()}")
                            }
                        }
                    }
                }
            }
        }
    }
    picking?.let { key ->
        val current = if (key == "accent") ThemeSettings.accent else ThemeStyle.argb(key)
        ColorPickerDialog("Цвет", current, { picking = null }, { set(key, it); picking = null }, onReset = { set(key, null); picking = null })
    }
}
