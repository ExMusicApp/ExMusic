package app.ymusic.m3e.ui

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Радиус углов формы в пикселях (для линзы); у сложных форм — примерный. */
private fun DrawScope.cornerPx(shape: Shape): Float {
    val max = size.minDimension / 2f
    val r = when (val out = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Rounded -> out.roundRect.topLeftCornerRadius.x
        is Outline.Rectangle -> 0f
        is Outline.Generic -> size.minDimension * 0.3f
    }
    return r.coerceIn(0f, max)
}

/**
 * Жидкое стекло плавающих панелей (мини-плеер, островок): под элементом — экран, размытый и преломлённый у краёв,
 * поверх содержимого — блики. Android 13+: преломление; 12: только размытие; старше — только блики.
 */
@Composable
internal fun Modifier.liquidBehind(
    enabled: Boolean,
    shape: Shape,
    source: DockBackdrop?,
    base: Color,
    origin: () -> Offset,
): Modifier {
    if (!enabled) return this
    if (Build.VERSION.SDK_INT < 31 || source == null) {
        return this.drawWithContent { drawContent(); glassRim(shapePath(shape)) }
    }
    val layer = rememberGraphicsLayer()
    val lens: Any? = remember { null }
    // Эффект пересоздаётся только при изменении размеров.
    val key = remember { floatArrayOf(-1f, -1f, -1f) }
    return this.drawWithContent {
        val w = size.width.roundToInt()
        val h = size.height.roundToInt()
        if (w > 0 && h > 0) {
            val blur = 30.dp.toPx()
            val m = (blur * 3f).roundToInt()
            val radius = cornerPx(shape)
            if (key[0] != size.width || key[1] != size.height || key[2] != radius) {
                if (Build.VERSION.SDK_INT >= 33 && lens != null) {
                    applyLens(layer, lens, blur, m.toFloat(), size.width, size.height, radius, 22.dp.toPx(), 18.dp.toPx())
                } else {
                    layer.renderEffect = androidx.compose.ui.graphics.BlurEffect(blur, blur, androidx.compose.ui.graphics.TileMode.Clamp)
                }
                key[0] = size.width; key[1] = size.height; key[2] = radius
            }
            val o = origin()
            layer.record(density = this, layoutDirection = layoutDirection, size = IntSize(w + 2 * m, h + 2 * m)) {
                if (base != Color.Unspecified) drawRect(base)
                translate(source.contentOrigin.x - o.x + m, source.contentOrigin.y - o.y + m) { drawLayer(source.content) }
            }
            clipPath(shapePath(shape)) {
                translate(-m.toFloat(), -m.toFloat()) { drawLayer(layer) }
            }
        }
        drawContent()
        glassRim(shapePath(shape))
    }
}

@RequiresApi(33)
private fun newLens(): Any = LiquidLens()

@RequiresApi(33)
private fun applyLens(
    layer: androidx.compose.ui.graphics.layer.GraphicsLayer, lens: Any,
    blur: Float, margin: Float, w: Float, h: Float, radius: Float, edge: Float, strength: Float,
) {
    layer.renderEffect = (lens as LiquidLens).effect(blur, margin, margin, w, h, radius, edge, strength)
}
