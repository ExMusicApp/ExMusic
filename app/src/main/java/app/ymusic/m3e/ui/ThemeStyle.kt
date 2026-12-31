package app.ymusic.m3e.ui

import android.content.Context
import android.content.SharedPreferences
import app.ymusic.m3e.R
import androidx.compose.foundation.background
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import org.json.JSONObject
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/** Прозрачность, градиент, размер кнопок и отступы темы. */
internal object ThemeStyle {
    private var prefs: SharedPreferences? = null
    private val defaults = mapOf("surfaceAlpha" to 1f, "gradient" to 0f, "buttonScale" to 1f, "screenPadding" to 0f,
        "dockOpacity" to 1f, "photoAlpha" to 0.32f, "photoDim" to 0f, "photoBlur" to 0f, "photoX" to 0f, "photoY" to 0f)
    val ranges = mapOf("surfaceAlpha" to 0.4f..1f, "gradient" to 0f..0.3f, "buttonScale" to 0.8f..1.4f, "screenPadding" to 0f..24f,
        "dockOpacity" to 0.2f..1f, "photoAlpha" to 0.1f..1f, "photoDim" to 0f..0.8f, "photoBlur" to 0f..25f, "photoX" to -1f..1f, "photoY" to -1f..1f)
    private var values by mutableStateOf(defaults)
    val surfaceAlpha get() = values.getValue("surfaceAlpha")
    val gradient get() = values.getValue("gradient")
    val buttonScale get() = values.getValue("buttonScale")
    val screenPadding get() = values.getValue("screenPadding")

    fun value(key: String) = values.getValue(key)

    /** Свои цвета: "text", "icon", "dock". Нет записи — цвет берётся из темы. */
    private val colorKeys = listOf("text", "icon", "dock")
    private var colors by mutableStateOf<Map<String, Int>>(emptyMap())
    fun color(key: String): Color? = colors[key]?.let { Color(it) }
    fun argb(key: String): Int? = colors[key]

    fun updateColor(key: String, argb: Int?) {
        colors = if (argb == null) colors - key else colors + (key to argb)
        prefs?.edit()?.apply { if (argb == null) remove("color_$key") else putInt("color_$key", argb) }?.apply()
    }

    fun init(context: Context) {
        val p = context.getSharedPreferences("theme", Context.MODE_PRIVATE)
        prefs = p
        values = defaults.mapValues { (k, d) -> p.getFloat("style_$k", d).coerceIn(ranges.getValue(k)) }
        colors = colorKeys.filter { p.contains("color_$it") }.associateWith { p.getInt("color_$it", 0) }
    }

    fun update(key: String, v: Float) {
        if (!v.isFinite()) return
        val value = v.coerceIn(ranges.getValue(key))
        values = values + (key to value)
        prefs?.edit()?.putFloat("style_$key", value)?.apply()
    }

    fun export(o: JSONObject) {
        values.forEach { (k, v) -> o.put(k, v.toDouble()) }
        colors.forEach { (k, v) -> o.put("color_$k", v) }
        o.put("dockCorner", UiStyle.dockCorner).put("dockSide", UiStyle.dockSide)
            .put("dockBottom", UiStyle.dockBottom).put("dockAlign", UiStyle.dockAlign)
    }

    /** В старых темах этих полей нет — тогда берём значения по умолчанию. */
    fun import(o: JSONObject) {
        defaults.forEach { (k, d) -> update(k, o.optDouble(k, d.toDouble()).toFloat()) }
        colorKeys.forEach { updateColor(it, if (o.has("color_$it")) o.getInt("color_$it") else null) }
        if (o.has("dockCorner")) UiStyle.updateDockCorner(o.getInt("dockCorner"))
        if (o.has("dockSide")) UiStyle.updateDockSide(o.getInt("dockSide"))
        if (o.has("dockBottom")) UiStyle.updateDockBottom(o.getInt("dockBottom"))
        if (o.has("dockAlign")) UiStyle.updateDockAlign(o.getInt("dockAlign"))
    }
}

@Composable
internal fun themeGradient(): Brush = Brush.linearGradient(
    listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary), Offset.Zero, Offset.Infinite,
)

@Composable
internal fun Modifier.themeButtonSize(): Modifier =
    if (ThemeStyle.buttonScale == 1f) this else heightIn(min = ButtonDefaults.MinHeight * ThemeStyle.buttonScale)

@Composable
internal fun PaddingValues.themed(): PaddingValues {
    val k = ThemeStyle.buttonScale
    val d = LocalLayoutDirection.current
    return PaddingValues(calculateStartPadding(d) * k, calculateTopPadding() * k, calculateEndPadding(d) * k, calculateBottomPadding() * k)
}

/** Фоновое фото: прозрачность, позиция, размытие (Android 12+) и затемнение. */
@Composable
internal fun ThemePhoto(photo: ImageBitmap, modifier: Modifier) {
    Box(modifier.clipToBounds()) {
        androidx.compose.foundation.Image(
            photo, null, Modifier.matchParentSize().blur(ThemeStyle.value("photoBlur").dp),
            contentScale = ContentScale.Crop, alpha = ThemeStyle.value("photoAlpha"),
            alignment = BiasAlignment(ThemeStyle.value("photoX"), ThemeStyle.value("photoY")),
        )
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = ThemeStyle.value("photoDim"))))
    }
}

/** Команды своих кнопок. [id] сохраняется в .extheme. */
internal enum class ThemeCommand(val id: String, val title: String) {
    Settings("open_settings", "Настройки"),
    Home("open_home", "Главная"),
    Search("open_search", "Поиск"),
    Playlists("open_playlists", "Плейлисты"),
    Profile("open_profile", "Профиль"),
    Player("open_player", "Открыть плеер"),
    PlayPause("play_pause", "Пауза / играть"),
    Next("next", "Следующий трек"),
    Previous("previous", "Предыдущий трек"),
}

internal val ThemeIcons = linkedMapOf(
    "star" to R.drawable.ms_favorite, "home" to R.drawable.ms_home, "search" to R.drawable.ms_search,
    "library" to R.drawable.ms_library_music, "person" to R.drawable.ms_person, "settings" to R.drawable.ms_settings,
    "play" to R.drawable.ms_play_arrow, "next" to R.drawable.ms_skip_next, "previous" to R.drawable.ms_skip_previous,
)

internal fun themeIcon(key: String) = ThemeIcons[key] ?: R.drawable.ms_favorite

/** Плавающее меню своих кнопок; без кнопок не показывается. */
@Composable
internal fun ThemeButtonsMenu(modifier: Modifier, onCommand: (ThemeCommand) -> Unit) {
    val buttons = ThemeSettings.customButtons
    if (buttons.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        FloatingActionButton(onClick = { open = true }) { Icon(painterResource(themeIcon(buttons.first().icon)), AppLang.tr("Свои кнопки")) }
        DropdownMenu(open, { open = false }) {
            buttons.forEach { b ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(b.title) },
                    leadingIcon = { Icon(painterResource(themeIcon(b.icon)), null) },
                    onClick = {
                        open = false
                        ThemeCommand.entries.firstOrNull { it.id == b.action }?.let(onCommand)
                            ?: AppToast.error("Неизвестная команда: ${b.action}")
                    },
                )
            }
        }
    }
}
