package app.ymusic.m3e.ui

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Высота нижней панели (мини-плеер + док). Экраны уходят ПОД панель, а чтобы последний элемент списка
 * не прятался за ней, прокручиваемые списки добавляют это значение к нижнему отступу ([dockInset]).
 */
internal val LocalDockInset = compositionLocalOf { 0.dp }

@Composable
internal fun dockInset(): Dp = LocalDockInset.current

/** Что рисуется под док-панелью. */
internal enum class DockBackdropMode {
    /** Ничего (резерв: под панелью виден экран как есть). */
    None,

    /** Сплошная подложка цвета панели (размытие выключено). */
    Solid,

    /** Размытый экран позади панели (Android 12+); на более старых — почти непрозрачная подложка. */
    Blur,
}

/**
 * Общее состояние размытия за доком. Содержимое экрана записывается в слой [content]; под доком этот же слой
 * рисуется ещё раз — через слой [blur] с эффектом размытия, — поэтому за панелью виден тот же экран, но размытый.
 */
@Stable
internal class DockBackdrop(val content: GraphicsLayer, val blur: GraphicsLayer) {
    /** Левый верхний угол экранной области (в координатах окна). */
    var contentOrigin by mutableStateOf(Offset.Zero)

    /** Левый верхний угол нижней панели (в координатах окна). */
    var barOrigin by mutableStateOf(Offset.Zero)

    /** Высота дока (без мини-плеера): именно эта полоса получает подложку. */
    var dockHeightPx by mutableIntStateOf(0)

    internal var appliedRadius = -1f
}

@Composable
internal fun rememberDockBackdrop(): DockBackdrop {
    val content = rememberGraphicsLayer()
    val blur = rememberGraphicsLayer()
    return remember(content, blur) { DockBackdrop(content, blur) }
}

/** Экранная область: запоминает своё положение и (если [record]) записывает рисунок в слой для размытия. */
internal fun Modifier.dockBackdropSource(b: DockBackdrop, record: Boolean): Modifier =
    this.onGloballyPositioned { b.contentOrigin = it.positionInRoot() }
        .then(
            if (!record) Modifier else Modifier.drawWithContent {
                val layer = b.content
                layer.record(
                    density = this,
                    layoutDirection = layoutDirection,
                    size = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                ) { this@drawWithContent.drawContent() }
                drawLayer(layer)
            },
        )

/**
 * Подложка под доком. Рисуется на самой нижней панели ПОЗАДИ мини-плеера и дока, поэтому ничто не обрезает
 * свечение мини-плеера: оно ложится поверх подложки.
 *
 * [softEdge] > 0 — верхняя кромка подложки не резкая, а плавно «растворяется» на этой высоте над доком
 * (прогрессивное размытие: под островком экран размыт всё сильнее к самому низу, без видимой линии).
 */
internal fun Modifier.dockBackdropStrip(
    b: DockBackdrop,
    mode: DockBackdropMode,
    solid: Color,
    tint: Color,
    blurRadius: Dp = 28.dp,
    softEdge: Dp = 0.dp,
): Modifier =
    this.onGloballyPositioned { b.barOrigin = it.positionInRoot() }
        .drawBehind {
            val h = b.dockHeightPx.toFloat()
            if (mode == DockBackdropMode.None || h <= 0f || size.height <= 0f) return@drawBehind
            val fade = softEdge.toPx().coerceAtLeast(0f)
            // С мягкой кромкой подложка начинается выше дока (может выйти за верх панели — рисунок не обрезается).
            val top = if (fade > 0f) size.height - h - fade else (size.height - h).coerceAtLeast(0f)
            val stripSize = Size(size.width, size.height - top)
            if (mode == DockBackdropMode.Solid) {
                drawRect(solid, Offset(0f, top), stripSize)
                return@drawBehind
            }
            if (Build.VERSION.SDK_INT >= 31) {
                val r = blurRadius.toPx()
                // Слой берём с запасом сверху: размытие на верхней кромке подмешивает то, что выше дока, а не «растягивает» край.
                val margin = r * 2f
                val layerTop = top - margin
                val lw = size.width.roundToInt().coerceAtLeast(1)
                val lh = (size.height - layerTop).roundToInt().coerceAtLeast(1)
                if (b.appliedRadius != r) {
                    b.blur.renderEffect = BlurEffect(r, r, TileMode.Clamp)
                    b.appliedRadius = r
                }
                b.blur.record(
                    density = this,
                    layoutDirection = layoutDirection,
                    size = IntSize(lw, lh),
                ) {
                    translate(
                        b.contentOrigin.x - b.barOrigin.x,
                        b.contentOrigin.y - b.barOrigin.y - layerTop,
                    ) { drawLayer(b.content) }
                }
                if (fade > 0f) {
                    // Размытие + оттенок рисуем во временный слой и «стираем» верхнюю кромку градиентом (DstIn).
                    drawIntoCanvas { canvas ->
                        canvas.saveLayer(Rect(0f, top, size.width, size.height), Paint())
                        clipRect(0f, top, size.width, size.height) {
                            translate(0f, layerTop) { drawLayer(b.blur) }
                        }
                        drawRect(tint, Offset(0f, top), stripSize)
                        drawRect(Color.Transparent, Offset(0f, top), stripSize) // матовая вуаль
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent, 1f to Color.Black,
                                startY = top, endY = top + fade,
                            ),
                            topLeft = Offset(0f, top),
                            size = Size(size.width, fade),
                            blendMode = BlendMode.DstIn,
                        )
                        canvas.restore()
                    }
                } else {
                    clipRect(0f, top, size.width, size.height) {
                        translate(0f, layerTop) { drawLayer(b.blur) }
                    }
                    drawRect(tint, Offset(0f, top), stripSize)
                    drawRect(Color.Transparent, Offset(0f, top), stripSize) // матовая вуаль
                }
            } else {
                // Android 8–11: размытия слоя нет, поэтому почти сплошная подложка (с мягкой кромкой, если она нужна).
                val base = solid.copy(alpha = 0.94f)
                if (fade > 0f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            listOf(Color.Transparent, base), startY = top, endY = top + fade,
                        ),
                        topLeft = Offset(0f, top), size = Size(size.width, fade),
                    )
                    drawRect(base, Offset(0f, top + fade), Size(size.width, size.height - top - fade))
                } else {
                    drawRect(base, Offset(0f, top), stripSize)
                }
            }
        }

/**
 * Края экрана в стиле Apple Music (стиль Glass): сверху и снизу экран плавно размывается и затемняется
 * (в тёмной теме) или высветляется (в светлой). Чем ближе к краю, тем сильнее — без видимой границы.
 *
 * Ставится в цепочке ПЕРЕД [dockBackdropSource]: берёт уже записанный им слой экрана.
 * [bottom] — высота нижней панели, [statusBar] — высота строки состояния над экранной областью.
 * [layers] — по два слоя на край: слабое размытие на всю полосу и сильное у самого края.
 */
internal fun Modifier.appleEdges(
    b: DockBackdrop,
    layers: List<GraphicsLayer>,
    dark: Boolean,
    bottom: Dp,
    statusBar: Dp,
): Modifier = this.drawWithContent {
    drawContent()
    val shade = if (dark) Color.Black else Color.White
    val w = size.width
    if (w <= 0f || size.height <= 0f) return@drawWithContent

    fun edge(atTop: Boolean, height: Float, outside: Float, near: GraphicsLayer, far: GraphicsLayer) {
        if (height <= 0f) return
        val y0 = if (atTop) 0f else size.height - height
        val inner = if (atTop) height else y0 // где эффект сходит на нет
        val outer = if (atTop) 0f else size.height // край экрана
        if (Build.VERSION.SDK_INT >= 31) {
            // (слой, радиус, доля полосы от края)
            listOf(Triple(far, 8.dp.toPx(), 1f), Triple(near, 22.dp.toPx(), 0.65f)).forEach { (layer, r, part) ->
                val partH = height * part
                val top = if (atTop) 0f else size.height - partH
                val margin = r * 2f
                val layerTop = if (atTop) 0f else top - margin
                layer.renderEffect = BlurEffect(r, r, TileMode.Clamp)
                layer.record(
                    density = this,
                    layoutDirection = layoutDirection,
                    size = IntSize(w.roundToInt().coerceAtLeast(1), (partH + margin).roundToInt().coerceAtLeast(1)),
                ) { translate(0f, -layerTop) { drawLayer(b.content) } }
                drawIntoCanvas { canvas ->
                    canvas.saveLayer(Rect(0f, top, w, top + partH), Paint())
                    clipRect(0f, top, w, top + partH) {
                        translate(0f, layerTop) { drawLayer(layer) }
                        val from = if (atTop) partH else top
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent, 0.6f to Color.Black, 1f to Color.Black,
                                startY = from, endY = outer,
                            ),
                            topLeft = Offset(0f, top), size = Size(w, partH), blendMode = BlendMode.DstIn,
                        )
                    }
                    canvas.restore()
                }
            }
        }
        // Затемнение / высветление. Без размытия (Android 11 и старше) оно плотнее, чтобы подписи читались.
        val strength = if (Build.VERSION.SDK_INT >= 31) 0.62f else 0.85f
        // Сверху плотность равна той, что под строкой состояния, чтобы не было стыка.
        val peak = if (atTop) strength * 0.8f else strength
        drawRect(
            brush = Brush.verticalGradient(
                0f to shade.copy(alpha = 0f), 0.5f to shade.copy(alpha = peak * 0.55f), 1f to shade.copy(alpha = peak),
                startY = inner, endY = outer,
            ),
            topLeft = Offset(0f, y0), size = Size(w, height),
        )
        if (outside > 0f) drawRect(shade.copy(alpha = peak), Offset(0f, -outside), Size(w, outside))
    }

    edge(true, 28.dp.toPx(), statusBar.toPx(), layers[0], layers[1])
    val bottomPx = bottom.toPx()
    edge(false, if (bottomPx > 0f) bottomPx + 24.dp.toPx() else 0f, 0f, layers[2], layers[3])
}
