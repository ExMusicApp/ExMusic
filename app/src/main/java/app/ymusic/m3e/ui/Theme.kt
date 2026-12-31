@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.ymusic.m3e.ui

import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.drawWithContent
import android.app.Activity
import android.os.Build
import android.graphics.BitmapFactory
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.layout.ContentScale
import app.ymusic.m3e.R

private val FallbackLight = lightColorScheme(primary = Color(0xFF6B4EFF), secondary = Color(0xFFFF6B6B))
private val FallbackDark = darkColorScheme(primary = Color(0xFFC5BAFF), secondary = Color(0xFFFFB3B3))

// Форма элементов берётся из выбранной «формы значков» (Настройки → Оформление). Для формы «Material 3» —
// выразительные радиусы M3E; остальные формы задаются в IconShapes.kt.
private fun m3eDp(base: Int): Dp = base.dp

/** Форма для «прежнего» радиуса [base] dp: по выбранной форме значков. */
fun rounded(base: Int): Shape = ThemeSettings.iconShape.shape(m3eDp(base))

/**
 * Дополнительный горизонтальный отступ внутри плиток и кнопок-карточек: у «Круга», «Капли», «Шестиугольника» и других форм
 * края срезаются сильнее, и без него значок и текст у края плитки обрезались бы.
 */
fun shapeInset(): Dp = when (ThemeSettings.iconShape) {
    IconShape.Circle, IconShape.Teardrop, IconShape.Pebble -> 14.dp
    IconShape.Hexagon -> 10.dp
    IconShape.Cut -> 6.dp
    IconShape.Squircle -> 4.dp
    else -> 0.dp
}

/** Форма для больших контейнеров с текстом: фиксированный радиус в dp, текст и обложки не срезаются (см. [containerShape]). */
fun containerShape(base: Int): Shape = ThemeSettings.iconShape.containerShape(m3eDp(base))

/**
 * Форма для области нажатия вокруг текста (название и исполнитель трека, подпись, строка текста песни).
 * Не зависит от выбранной формы значков: радиус фиксированный и небольшой, поэтому текст не срезается
 * ни у «Круга», ни у «Шестиугольника», ни у «Капли».
 */
fun textShape(base: Int = 8): Shape = androidx.compose.foundation.shape.RoundedCornerShape(base.dp)

/** Длительность анимации в мс с учётом настройки «Скорость анимации» (Внешний вид → Анимации). */
fun animMs(ms: Int): Int = if (ThemeSettings.optimize) 1 else (ms / ThemeSettings.animSpeed).toInt().coerceAtLeast(1)

/** Длительность «жёстко заданной» анимации в мс: при включённой «Оптимизации» — мгновенно, иначе как есть. */
fun fxMs(ms: Int): Int = if (ThemeSettings.optimize) 1 else ms

/** Пружина, которая при включённой «Оптимизации» превращается в мгновенный переход (snap). */
fun <T> fxSpring(
    dampingRatio: Float = Spring.DampingRatioNoBouncy,
    stiffness: Float = Spring.StiffnessMedium,
): FiniteAnimationSpec<T> = if (ThemeSettings.optimize) snap() else spring(dampingRatio, stiffness)

/** Радиус в dp (используется только формой «Material 3»). */
fun scaledDp(base: Int): Dp = m3eDp(base)

/** Форма с анимируемым радиусом (кнопка play, мини-плеер): у «Material 3» радиус меняется, у остальных форма постоянная. */
fun cornerShape(r: Dp): Shape = ThemeSettings.iconShape.shape(r)

private fun expressiveShapes(sh: IconShape) = Shapes(
    extraSmall = sh.themeShape(8.dp),
    small = sh.themeShape(14.dp),
    medium = sh.themeShape(20.dp),
    large = sh.themeShape(28.dp),
    extraLarge = sh.themeShape(40.dp),
)

// Google Sans — основной шрифт приложения (OFL, латиница + кириллица).
val GoogleSans = FontFamily(
    Font(R.font.google_sans_regular, FontWeight.Normal),
    Font(R.font.google_sans_medium, FontWeight.Medium),
    Font(R.font.google_sans_bold, FontWeight.Bold),
)

// Google Sans Code — моноширинный шрифт (коды, например код входа ya.ru/device).
val GoogleSansCode = FontFamily(
    Font(R.font.google_sans_code_regular, FontWeight.Normal),
    Font(R.font.google_sans_code_medium, FontWeight.Medium),
)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun inter(w: FontWeight) = Font(R.font.inter, w, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
    androidx.compose.ui.text.font.FontVariation.weight(w.weight),
))

val InterFont = FontFamily(inter(FontWeight.Normal), inter(FontWeight.Medium), inter(FontWeight.SemiBold), inter(FontWeight.Bold))

private val BaseTypography = Typography()

/** Набор стилей Material 3 (включая Expressive) с подстановкой нужного семейства шрифтов. */
private fun typographyWith(f: FontFamily): Typography = Typography(
    displayLarge = BaseTypography.displayLarge.copy(fontFamily = f),
    displayMedium = BaseTypography.displayMedium.copy(fontFamily = f),
    displaySmall = BaseTypography.displaySmall.copy(fontFamily = f),
    headlineLarge = BaseTypography.headlineLarge.copy(fontFamily = f),
    headlineMedium = BaseTypography.headlineMedium.copy(fontFamily = f),
    headlineSmall = BaseTypography.headlineSmall.copy(fontFamily = f),
    titleLarge = BaseTypography.titleLarge.copy(fontFamily = f),
    titleMedium = BaseTypography.titleMedium.copy(fontFamily = f),
    titleSmall = BaseTypography.titleSmall.copy(fontFamily = f),
    bodyLarge = BaseTypography.bodyLarge.copy(fontFamily = f),
    bodyMedium = BaseTypography.bodyMedium.copy(fontFamily = f),
    bodySmall = BaseTypography.bodySmall.copy(fontFamily = f),
    labelLarge = BaseTypography.labelLarge.copy(fontFamily = f),
    labelMedium = BaseTypography.labelMedium.copy(fontFamily = f),
    labelSmall = BaseTypography.labelSmall.copy(fontFamily = f),
    // Material 3 Expressive: акцентные (emphasized) стили для заголовков.
    displayLargeEmphasized = BaseTypography.displayLargeEmphasized.copy(fontFamily = f),
    displayMediumEmphasized = BaseTypography.displayMediumEmphasized.copy(fontFamily = f),
    displaySmallEmphasized = BaseTypography.displaySmallEmphasized.copy(fontFamily = f),
    headlineLargeEmphasized = BaseTypography.headlineLargeEmphasized.copy(fontFamily = f),
    headlineMediumEmphasized = BaseTypography.headlineMediumEmphasized.copy(fontFamily = f),
    headlineSmallEmphasized = BaseTypography.headlineSmallEmphasized.copy(fontFamily = f),
    titleLargeEmphasized = BaseTypography.titleLargeEmphasized.copy(fontFamily = f),
    titleMediumEmphasized = BaseTypography.titleMediumEmphasized.copy(fontFamily = f),
    titleSmallEmphasized = BaseTypography.titleSmallEmphasized.copy(fontFamily = f),
    bodyLargeEmphasized = BaseTypography.bodyLargeEmphasized.copy(fontFamily = f),
    bodyMediumEmphasized = BaseTypography.bodyMediumEmphasized.copy(fontFamily = f),
    bodySmallEmphasized = BaseTypography.bodySmallEmphasized.copy(fontFamily = f),
    labelLargeEmphasized = BaseTypography.labelLargeEmphasized.copy(fontFamily = f),
    labelMediumEmphasized = BaseTypography.labelMediumEmphasized.copy(fontFamily = f),
    labelSmallEmphasized = BaseTypography.labelSmallEmphasized.copy(fontFamily = f),
)

/** Заголовки в Glass чуть легче жирного. У Google Sans нет SemiBold (подставился бы Bold), поэтому там Medium. */
internal fun appleHeavy() = if (ThemeSettings.fontMode == FontMode.GoogleSans) FontWeight.Medium else FontWeight.SemiBold

private val SystemTypography = typographyWith(FontFamily.Default)
private val GoogleSansTypography = typographyWith(GoogleSans)
private val InterTypography = typographyWith(InterFont)

@Composable
fun YMusicTheme(content: @Composable () -> Unit) {
    // Плагин темы (Lua), если он включён, задаёт цвет акцента поверх выбранного.
    val accent = if (StyleSettings.liquid) 0xFFFA2D48.toInt() else app.ymusic.m3e.data.PluginSystem.themeAccent ?: ThemeSettings.accent
        // Glass без своего акцента — розово-красный на нейтральном фоне.
        ?: if (StyleSettings.metro && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) 0xFF0078D7.toInt() else null
    val mirage = StyleSettings.mirage
    val dark = mirage || when (ThemeSettings.mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val ctx = LocalContext.current
    val baseScheme = when {
        accent != null -> seedScheme(accent, dark)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> FallbackDark
        else -> FallbackLight
    }
    // Свои цвета частей схемы (дополнительный, контрастный, фон) — поверх основной схемы.
    val slots = if (StyleSettings.liquid) emptyMap() else ThemeSettings.slotColors
    val colored = if (slots.isEmpty()) baseScheme else baseScheme.withSlots(slots, dark)
    // Glass: нейтральные поверхности (белые / почти чёрные), цвет остаётся только у акцентов. Свой «Фон» важнее.
    val tinted = if (StyleSettings.liquid && AccentSlot.Surface !in slots) colored.neutralSurfaces(dark)
        else if (StyleSettings.metro) colored.metro(accent ?: 0xFFFFCC00.toInt(), dark, AccentSlot.Surface !in slots) else colored
    // Apple Music: фирменный красный как есть, без пересчёта в тона Material.
    val appleTinted = if (StyleSettings.liquid) tinted.copy(primary = Color(0xFFFA2D48), onPrimary = Color.White) else tinted
    // AMOLED: только в тёмной теме — фон и поверхности чисто чёрные, акцентные цвета остаются как были.
    // «Мираж» — своя тёплая палитра: выбранные акценты и AMOLED к нему не применяются.
    val black = ThemeSettings.amoled || app.ymusic.m3e.data.PluginSystem.themeAmoled
    val scheme = if (mirage) MirageScheme.let { if (slots.isEmpty()) it else it.withSlots(slots, true) }.let { if (black) it.toAmoled() else it }
        else if (dark && (ThemeSettings.amoled || app.ymusic.m3e.data.PluginSystem.themeAmoled)) appleTinted.toAmoled() else appleTinted
    val alpha = ThemeStyle.surfaceAlpha
    // Прозрачными делаем только карточки и панели: страницы и диалоги остаются сплошными, иначе просвечивают друг сквозь друга.
    val text = ThemeStyle.color("text")
    val panels = if (alpha == 1f) scheme else scheme.copy(
        surfaceContainerLow = scheme.surfaceContainerLow.copy(alpha = alpha),
        surfaceContainer = scheme.surfaceContainer.copy(alpha = alpha),
        surfaceContainerHighest = scheme.surfaceContainerHighest.copy(alpha = alpha),
    )
    val styled = if (text == null) panels else panels.copy(
        onBackground = text, onSurface = text, onSurfaceVariant = text.copy(alpha = 0.75f),
    )
    // Иконки статус-бара и панели навигации должны соответствовать выбранной теме, а не системной.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    // Шрифт: системный / Google Sans / пользовательский файл (при проблемах с файлом — системный).
    val customFont = ThemeSettings.customFont
    val customTypography = remember(customFont) { customFont?.let { typographyWith(it) } }
    val base = when (ThemeSettings.fontMode) {
        FontMode.Inter -> InterTypography
        FontMode.System -> SystemTypography
        FontMode.GoogleSans -> GoogleSansTypography
        FontMode.File -> customTypography ?: SystemTypography
    }
    // Metro: крупные заголовки тонким начертанием, как в Windows.
    val bold = appleHeavy()
    val typography = if (StyleSettings.liquid) base.copy(
        headlineLarge = base.headlineLarge.copy(fontWeight = bold),
        headlineMedium = base.headlineMedium.copy(fontWeight = bold),
        headlineSmall = base.headlineSmall.copy(fontWeight = bold),
        titleLarge = base.titleLarge.copy(fontWeight = bold),
    ) else if (!StyleSettings.metro) base else base.copy(
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    )
    // Material 3 Expressive: выразительная схема движения (пружины) для всех компонентов.
    // Размер интерфейса (Настройки → Внешний вид): масштабируем плотность — вместе с ней растут и dp, и sp.
    val baseDensity = LocalDensity.current
    val uiScale = ThemeSettings.uiScale
    val density = remember(baseDensity, uiScale) { Density(baseDensity.density * uiScale, baseDensity.fontScale) }
    CompositionLocalProvider(LocalDensity provides density) {
        MaterialExpressiveTheme(
            colorScheme = styled,
            motionScheme = if (StyleSettings.flat) MotionScheme.standard() else MotionScheme.expressive(),
            shapes = remember(ThemeSettings.iconShape) { expressiveShapes(ThemeSettings.iconShape) },
            typography = typography,
            content = {
                // Без этого полупрозрачные Surface наследуют чёрный цвет по умолчанию — чёрный текст на тёмной теме.
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides styled.onBackground,
                ) { ThemeSurface(content) }
            },
        )
    }
}

@Composable
private fun ThemeSurface(content: @Composable () -> Unit) {
    val path = ThemeSettings.backgroundPath
    val bitmap = remember(path) { path?.let { runCatching { BitmapFactory.decodeFile(it)?.asImageBitmap() }.getOrNull() } }
    val brush = themeGradient()
    val strength = ThemeStyle.gradient
    Box(
        Modifier.fillMaxSize()
            .drawWithContent { drawContent(); if (strength > 0f) drawRect(brush, alpha = strength) }
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = ThemeStyle.screenPadding.dp),
    ) {
        if (bitmap != null) ThemePhoto(bitmap, Modifier.matchParentSize())
        StyleFeedback(content)
    }
}
/** Metro: чистый акцент на плитках и кнопках, чёрный или белый фон, серые поверхности. */
private fun ColorScheme.metro(accent: Int, dark: Boolean, neutral: Boolean): ColorScheme {
    val a = Color(accent)
    val on = if (android.graphics.Color.luminance(accent) > 0.45f) Color.Black else Color.White
    // Плитки различаются: акцент на кнопках, его тёмный оттенок и соседний тон — на блоках.
    val deep = lerp(a, Color.Black, if (dark) 0.4f else 0.2f)
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(accent, it) }
    val side = Color.hsv((hsv[0] + 45f) % 360f, hsv[1].coerceAtMost(0.7f), if (dark) 0.45f else 0.6f)
    val cs = copy(
        primary = a, onPrimary = on, primaryContainer = deep, onPrimaryContainer = Color.White,
        tertiaryContainer = side, onTertiaryContainer = Color.White,
        secondaryContainer = if (dark) Color(0xFF383838) else Color(0xFFE6E6E6),
        onSecondaryContainer = if (dark) Color.White else Color.Black,
    )
    if (!neutral) return cs
    fun g(d: Long, l: Long) = Color(if (dark) d else l)
    val bg = g(0xFF181818, 0xFFFFFFFF)
    val text = g(0xFFFFFFFF, 0xFF000000)
    return cs.copy(
        background = bg, surface = bg, onBackground = text, onSurface = text,
        onSurfaceVariant = g(0xFF999999, 0xFF666666),
        surfaceContainerLowest = bg, surfaceContainerLow = g(0xFF212121, 0xFFF2F2F2),
        surfaceContainer = g(0xFF222222, 0xFFF2F2F2), surfaceContainerHigh = g(0xFF383838, 0xFFE6E6E6),
        surfaceContainerHighest = g(0xFF424242, 0xFFCCCCCC),
    )
}

private fun ColorScheme.neutralSurfaces(dark: Boolean): ColorScheme {
    fun g(d: Long, l: Long) = Color(if (dark) d else l)
    val bg = g(0xFF000000, 0xFFFFFFFF)
    return copy(
        background = bg, surface = bg, onBackground = g(0xFFF5F5F7, 0xFF000000), onSurface = g(0xFFF5F5F7, 0xFF000000),
        onSurfaceVariant = g(0xFF98989F, 0xFF8A8A8E),
        surfaceContainerLowest = g(0xFF0A0A0B, 0xFFFFFFFF), surfaceContainerLow = g(0xFF121214, 0xFFF7F7F9),
        surfaceContainer = g(0xFF1C1C1E, 0xFFF2F2F5), surfaceContainerHigh = g(0xFF2C2C2E, 0xFFECECF0),
        surfaceContainerHighest = g(0xFF3A3A3C, 0xFFE5E5EA),
    )
}

/**
 * AMOLED-вариант тёмной схемы: фон и основные поверхности — чисто чёрные (пиксели OLED-экрана выключены),
 * поверхности карточек, панелей и окон — тот же оттенок, но темнее, чтобы они отличались от фона.
 */
private fun ColorScheme.toAmoled(): ColorScheme {
    fun darker(c: Color, k: Float) = lerp(Color.Black, c, k)
    return copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = darker(surfaceContainerLow, 0.6f),
        surfaceContainer = darker(surfaceContainer, 0.68f),
        surfaceContainerHigh = darker(surfaceContainerHigh, 0.78f),
        surfaceContainerHighest = darker(surfaceContainerHighest, 0.88f),
    )
}

/** Тона одного цвета: оттенок и насыщенность берутся у выбранного цвета, светлота — по схеме Material 3. */
private fun toneOf(argb: Int, tone: Int, satScale: Float = 1f, minSat: Float = 0.30f): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb, hsv)
    return Color.hsl(hsv[0], (hsv[1] * satScale).coerceIn(minSat * satScale, 0.9f), tone / 100f)
}

/** Накладывает свои цвета: «Дополнительный» красит secondary, «Контрастный» — tertiary, «Фон» — фон и поверхности. */
private fun ColorScheme.withSlots(slots: Map<AccentSlot, Int>, dark: Boolean): ColorScheme {
    var cs = this
    slots[AccentSlot.Secondary]?.let { c ->
        fun t(d: Int, l: Int) = toneOf(c, if (dark) d else l)
        cs = cs.copy(
            secondary = t(80, 40), onSecondary = t(20, 100),
            secondaryContainer = t(30, 90), onSecondaryContainer = t(90, 10),
        )
    }
    slots[AccentSlot.Tertiary]?.let { c ->
        fun t(d: Int, l: Int) = toneOf(c, if (dark) d else l)
        cs = cs.copy(
            tertiary = t(80, 40), onTertiary = t(20, 100),
            tertiaryContainer = t(30, 90), onTertiaryContainer = t(90, 10),
        )
    }
    slots[AccentSlot.Surface]?.let { c ->
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(c, hsv)
        // Фон — приглушённый оттенок выбранного цвета: насыщенность невысокая, чтобы текст оставался читаемым.
        val sN = (hsv[1] * 0.30f).coerceIn(0.05f, 0.28f)
        val sV = (hsv[1] * 0.40f).coerceIn(0.07f, 0.34f)
        fun n(tone: Int) = Color.hsl(hsv[0], sN, tone / 100f)
        fun nv(tone: Int) = Color.hsl(hsv[0], sV, tone / 100f)
        cs = if (dark) cs.copy(
            background = n(6), onBackground = n(90), surface = n(6), onSurface = n(90),
            surfaceVariant = nv(30), onSurfaceVariant = nv(80),
            inverseSurface = n(90), inverseOnSurface = n(20),
            outline = nv(60), outlineVariant = nv(30),
            surfaceBright = n(24), surfaceDim = n(6),
            surfaceContainerLowest = n(4), surfaceContainerLow = n(10), surfaceContainer = n(12),
            surfaceContainerHigh = n(17), surfaceContainerHighest = n(22),
        ) else cs.copy(
            background = n(98), onBackground = n(10), surface = n(98), onSurface = n(10),
            surfaceVariant = nv(90), onSurfaceVariant = nv(30),
            inverseSurface = n(20), inverseOnSurface = n(95),
            outline = nv(50), outlineVariant = nv(80),
            surfaceBright = n(98), surfaceDim = n(87),
            surfaceContainerLowest = n(100), surfaceContainerLow = n(96), surfaceContainer = n(94),
            surfaceContainerHigh = n(92), surfaceContainerHighest = n(90),
        )
    }
    return cs
}

/** Цветовая схема из одного акцентного цвета (оттенок берётся из seed, тона — по схеме Material 3). */
private fun seedScheme(seedArgb: Int, dark: Boolean): ColorScheme {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(seedArgb, hsv)
    val h = hsv[0]
    val s = hsv[1].coerceIn(0.40f, 0.85f)
    fun p(tone: Int) = Color.hsl(h, s, tone / 100f)
    fun sec(tone: Int) = Color.hsl(h, s * 0.35f, tone / 100f)
    fun ter(tone: Int) = Color.hsl((h + 60f) % 360f, s * 0.55f, tone / 100f)
    fun n(tone: Int) = Color.hsl(h, 0.08f, tone / 100f)
    fun nv(tone: Int) = Color.hsl(h, 0.12f, tone / 100f)
    return if (dark) darkColorScheme(
        primary = p(80), onPrimary = p(20), primaryContainer = p(30), onPrimaryContainer = p(90),
        inversePrimary = p(40),
        secondary = sec(80), onSecondary = sec(20), secondaryContainer = sec(30), onSecondaryContainer = sec(90),
        tertiary = ter(80), onTertiary = ter(20), tertiaryContainer = ter(30), onTertiaryContainer = ter(90),
        background = n(6), onBackground = n(90),
        surface = n(6), onSurface = n(90),
        surfaceVariant = nv(30), onSurfaceVariant = nv(80),
        surfaceTint = p(80),
        inverseSurface = n(90), inverseOnSurface = n(20),
        outline = nv(60), outlineVariant = nv(30),
        surfaceBright = n(24), surfaceDim = n(6),
        surfaceContainerLowest = n(4), surfaceContainerLow = n(10), surfaceContainer = n(12),
        surfaceContainerHigh = n(17), surfaceContainerHighest = n(22),
    ) else lightColorScheme(
        primary = p(40), onPrimary = p(100), primaryContainer = p(90), onPrimaryContainer = p(10),
        inversePrimary = p(80),
        secondary = sec(40), onSecondary = sec(100), secondaryContainer = sec(90), onSecondaryContainer = sec(10),
        tertiary = ter(40), onTertiary = ter(100), tertiaryContainer = ter(90), onTertiaryContainer = ter(10),
        background = n(98), onBackground = n(10),
        surface = n(98), onSurface = n(10),
        surfaceVariant = nv(90), onSurfaceVariant = nv(30),
        surfaceTint = p(40),
        inverseSurface = n(20), inverseOnSurface = n(95),
        outline = nv(50), outlineVariant = nv(80),
        surfaceBright = n(98), surfaceDim = n(87),
        surfaceContainerLowest = n(100), surfaceContainerLow = n(96), surfaceContainer = n(94),
        surfaceContainerHigh = n(92), surfaceContainerHighest = n(90),
    )
}
