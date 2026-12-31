package app.ymusic.m3e.ui

import android.content.Context
import android.content.SharedPreferences
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp

/** Стиль дизайна всего приложения. */
internal enum class AppStyle(val title: String, val hint: String) {
    Material("Material", "Material 3 Expressive — привычный вид"),
    LiquidGlass("Glass", "Liquid Glass: прозрачные панели с преломлением и бликами. Преломление — на Android 13 и новее"),
    Mirage("Мираж", "Тёплый дизайн от подписчика. Всегда тёмный, поэтому светлая тема к нему не применяется"),
    UWP("UWP", "Metro, как в UWP-версии: прямоугольные плитки, акцент Windows, плоские панели"),
}

/** Выбранный стиль (SharedPreferences «app_style»). */
internal object StyleSettings {
    private var prefs: SharedPreferences? = null
    private var appContext: Context? = null

    var style by mutableStateOf(AppStyle.Material)
        private set

    val liquid: Boolean get() = style == AppStyle.LiquidGlass
    val mirage: Boolean get() = style == AppStyle.Mirage

    val metro: Boolean get() = style == AppStyle.UWP
    /** Стили без элементов Material You. */
    val flat: Boolean get() = liquid || metro

    /** В новых стилях док всегда «островок», в Material — по настройке. */
    val island: Boolean get() = !metro && (style != AppStyle.Material || ThemeSettings.dockIsland)

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("app_style", Context.MODE_PRIVATE)
        prefs = p
        appContext = context.applicationContext
        style = AppStyle.entries.firstOrNull { it.name == p.getString("style", null) } ?: AppStyle.Material
    }

    /** Акцент из системной палитры (Android 12+); на старых версиях её нет. */
    fun systemAccent(): Int? =
        if (android.os.Build.VERSION.SDK_INT >= 31) appContext?.getColor(android.R.color.system_accent1_500) else null

    fun update(s: AppStyle) {
        style = s
        prefs?.edit()?.putString("style", s.name)?.apply()
        appContext?.let { app.ymusic.m3e.widget.PlayerWidget.update(it) }
    }
}

// ---------- Мираж: цвета ----------

/** «Мираж» перекрашивается в выбранный цвет: оттенок от акцента, яркость — из макета. Без своего цвета — золотой. */
internal fun mirageTint(c: Color): Color {
    val accent = app.ymusic.m3e.data.PluginSystem.themeAccent ?: ThemeSettings.accent ?: StyleSettings.systemAccent() ?: return c
    val a = FloatArray(3).also { android.graphics.Color.colorToHSV(accent, it) }
    val v = FloatArray(3).also { android.graphics.Color.colorToHSV(c.toArgb(), it) }
    return Color.hsv(a[0], (v[1] * (a[1] / 0.6f).coerceAtMost(1f)).coerceIn(0f, 1f), v[2], c.alpha)
}

internal val MirageGold: Color get() = mirageTint(Color(0xFFFFCB73))
internal val MirageCream: Color get() = mirageTint(Color(0xFFFFD2A6))
internal val MirageInk: Color get() = mirageTint(Color(0xFF17100A))

internal val MirageScheme get() = darkColorScheme(
    primary = MirageGold, onPrimary = mirageTint(Color(0xFF3A2600)), primaryContainer = mirageTint(Color(0xFF6B4C1C)), onPrimaryContainer = mirageTint(Color(0xFFFFE2B5)),
    secondary = MirageCream, onSecondary = mirageTint(Color(0xFF3B2712)), secondaryContainer = mirageTint(Color(0xFF5A4026)), onSecondaryContainer = mirageTint(Color(0xFFFFE0C2)),
    tertiary = mirageTint(Color(0xFFE8B27A)), onTertiary = mirageTint(Color(0xFF402400)), tertiaryContainer = mirageTint(Color(0xFF6E4A24)), onTertiaryContainer = mirageTint(Color(0xFFFFDDBA)),
    background = mirageTint(Color(0xFF1E140A)), onBackground = mirageTint(Color(0xFFFFE9D2)),
    surface = mirageTint(Color(0xFF1E140A)), onSurface = mirageTint(Color(0xFFFFE9D2)),
    surfaceVariant = mirageTint(Color(0xFF4D3C28)), onSurfaceVariant = mirageTint(Color(0xFFEBD3B4)),
    surfaceTint = MirageGold,
    outline = mirageTint(Color(0xFFA8906F)), outlineVariant = mirageTint(Color(0xFF574530)),
    surfaceBright = mirageTint(Color(0xFF45362A)), surfaceDim = mirageTint(Color(0xFF1E140A)),
    surfaceContainerLowest = mirageTint(Color(0xFF171007)), surfaceContainerLow = mirageTint(Color(0xFF281C10)), surfaceContainer = mirageTint(Color(0xFF2E2114)),
    surfaceContainerHigh = mirageTint(Color(0xFF3A2B1B)), surfaceContainerHighest = mirageTint(Color(0xFF463523)),
)

// ---------- Фон ----------

/**
 * Фон новых стилей. Рисуется в координатах всего окна ([origin] — положение элемента в окне), поэтому фон экрана
 * и фон под панелями совпадают без шва. [dim] — приглушить (все экраны «Миража», кроме главной).
 */
@Composable
internal fun Modifier.styleBackground(dim: Boolean = false, origin: () -> Offset = { Offset.Zero }): Modifier {
    val style = StyleSettings.style
    if (style == AppStyle.Material || style == AppStyle.UWP) return this
    // Своё фото важнее фона стиля: иначе градиенты Glass и «Миража» рисуются поверх него.
    if (ThemeSettings.backgroundPath != null) return this
    val cs = MaterialTheme.colorScheme
    // AMOLED: вместо тёплого градиента — чистый чёрный, пиксели выключены.
    val black = ThemeSettings.amoled || app.ymusic.m3e.data.PluginSystem.themeAmoled
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    return this.drawBehind {
        val w = if (window.width > 0) window.width.toFloat() else size.width
        val h = if (window.height > 0) window.height.toFloat() else size.height
        val o = origin()
        val top = Offset(-o.x, -o.y)
        val full = Size(w, h)
        fun spot(color: Color, x: Float, y: Float, r: Float) {
            val c = Offset(w * x - o.x, h * y - o.y)
            drawRect(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center = c, radius = w * r), top, full)
        }
        if (style == AppStyle.Mirage && black) {
            drawRect(Color.Black, top, full)
        } else if (style == AppStyle.Mirage && dim) {
            drawRect(cs.background, top, full)
        } else if (style == AppStyle.Mirage) {
            drawRect(
                Brush.verticalGradient(
                    0f to mirageTint(Color(0xFFB08550)), 0.32f to mirageTint(Color(0xFF7A5A36)), 0.50f to mirageTint(Color(0xFF382817)),
                    0.64f to mirageTint(Color(0xFF4C361F)), 0.86f to mirageTint(Color(0xFFAD7A38)), 1f to mirageTint(Color(0xFFAD7A38)),
                    startY = -o.y, endY = h - o.y,
                ),
                top, full,
            )
            spot(mirageTint(Color(0xFF050301)), 0f, 0.36f, 1.05f)
            spot(MirageGold, 0f, 0.92f, 0.75f)
        } else {
            drawRect(cs.background, top, full)
        }
    }
}

// ---------- Liquid Glass ----------

internal fun DrawScope.shapePath(shape: Shape): Path = when (val out = shape.createOutline(size, layoutDirection, this)) {
    is Outline.Generic -> out.path
    is Outline.Rounded -> Path().apply { addRoundRect(out.roundRect) }
    is Outline.Rectangle -> Path().apply { addRect(out.rect) }
}

/** Блики по кромке стекла: яркие сверху слева и снизу справа, мягкое внутреннее свечение. */
internal fun DrawScope.glassRim(path: Path) {
    // Без бликов и свечения: только тонкая кромка.
    drawPath(path, Color.White.copy(alpha = 0.12f), style = Stroke(width = 1.dp.toPx()))
}

/**
 * Стеклянная кромка для элементов, лежащих внутри самого экрана (карточки, плитки, блок текста): размывать под ними
 * нечего, кроме мягкого фона, поэтому достаточно прозрачной заливки ([glassTint]) и бликов.
 */
internal fun Modifier.liquidPane(shape: Shape): Modifier {
    if (!StyleSettings.liquid) return this
    return this.drawWithContent {
        drawContent()
        glassRim(shapePath(shape))
    }
}

/** Цвет подложки: в Liquid Glass — прозрачный, в остальных стилях без изменений. */
internal fun glassTint(base: Color, alpha: Float = 0.45f): Color =
    if (StyleSettings.liquid) base.copy(alpha = alpha) else base

/**
 * Линза: у краёв панели точки экрана берутся со смещением внутрь (преломление), каналы R/G/B — с чуть разной
 * силой (цветная кайма). Форма — прямоугольник со скруглёнными углами.
 */
private const val LENS_SHADER = """
uniform shader content;
uniform float2 origin;
uniform float2 size;
uniform float radius;
uniform float edge;
uniform float strength;

half4 main(float2 coord) {
    float2 h = size * 0.5;
    float2 p = coord - origin - h;
    float2 q = abs(p) - h + float2(radius, radius);
    float d = length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - radius;
    float t = clamp(1.0 + d / edge, 0.0, 1.0);
    float2 n = float2(0.0, sign(p.y));
    if (q.x > 0.0 && q.y > 0.0) {
        n = normalize(q) * sign(p);
    } else if (q.x > q.y) {
        n = float2(sign(p.x), 0.0);
    }
    float2 off = -n * (t * t * strength);
    half4 cr = content.eval(coord + off * 1.12);
    half4 cg = content.eval(coord + off);
    half4 cb = content.eval(coord + off * 0.88);
    return half4(cr.r, cg.g, cb.b, cg.a);
}
"""

/** Размытие + преломление одним эффектом слоя (Android 13+). */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class LiquidLens {
    private val shader = RuntimeShader(LENS_SHADER)

    fun effect(
        blur: Float, left: Float, top: Float, width: Float, height: Float,
        radius: Float, edge: Float, strength: Float,
    ): androidx.compose.ui.graphics.RenderEffect {
        shader.setFloatUniform("origin", left, top)
        shader.setFloatUniform("size", width, height)
        shader.setFloatUniform("radius", radius)
        shader.setFloatUniform("edge", edge.coerceAtLeast(1f))
        shader.setFloatUniform("strength", strength)
        val lens = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content")
        val soft = android.graphics.RenderEffect.createBlurEffect(blur, blur, android.graphics.Shader.TileMode.CLAMP)
        return android.graphics.RenderEffect.createChainEffect(lens, soft).asComposeRenderEffect()
    }
}
