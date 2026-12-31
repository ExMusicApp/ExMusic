package app.ymusic.m3e.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/**
 * Жидкое стекание таблетки в каплю справа. [head] бежит быстро (высота и форма), [tail] отстаёт (левый край),
 * поэтому посередине появляется тянущаяся «перемычка».
 */
private class LiquidShape(private val head: Float, private val tail: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val side = 16.dp.toPx()
        val pad = 5.dp.toPx()
        val drop = 48.dp.toPx()
        val left = lerp(side, size.width - side - drop, tail.coerceIn(0f, 1f))
        val right = size.width - side
        val h = lerp(size.height - pad * 2, min(drop, size.height), head.coerceIn(0f, 1f))
        val cy = size.height / 2
        val top = cy - h / 2
        val bottom = cy + h / 2
        val w = (right - left).coerceAtLeast(1f)
        // Перемычка тем тоньше, чем сильнее хвост отстал от головы.
        val neck = (abs(head - tail) * h * 0.9f).coerceAtMost(h * 0.32f)
        val r = min(h / 2, w / 2)
        val mid = left + w * 0.45f
        val path = Path().apply {
            moveTo(left + r, top)
            cubicTo(mid - w * 0.12f, top, mid - w * 0.08f, top + neck, mid, top + neck)
            cubicTo(mid + w * 0.08f, top + neck, mid + w * 0.12f, top, right - r, top)
            arcTo(Rect(right - r * 2, top, right, bottom), -90f, 180f, false)
            cubicTo(mid + w * 0.12f, bottom, mid + w * 0.08f, bottom - neck, mid, bottom - neck)
            cubicTo(mid - w * 0.08f, bottom - neck, mid - w * 0.12f, bottom, left + r, bottom)
            arcTo(Rect(left, top, left + r * 2, bottom), 90f, 180f, false)
            close()
        }
        Outline.Generic(path)
    }
}

/**
 * Мини-плеер ⇄ капля. Нажатие открывает плеер, зажатие — пауза / продолжить, двойное нажатие или свайп вниз
 * возвращают мини-плеер в док. Пока музыка играет, обложка в капле крутится.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LiquidMini(
    head: State<Float>,
    tail: State<Float>,
    dotted: Boolean,
    cover: String?,
    playing: Boolean,
    onOpen: () -> Unit,
    onHold: () -> Unit,
    onRestore: () -> Unit,
    pill: @Composable () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val restore by rememberUpdatedState(onRestore)
    // Угол обложки: на паузе замирает и потом крутится дальше с того же места (оборот за 8 секунд).
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, dotted) {
        if (!playing || !dotted) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos { now ->
            angle = (angle + (now - last) / 1_000_000_000f * 45f) % 360f
            last = now
        }
    }
    // derivedStateOf: пересборка только на границах анимации, а не каждый кадр.
    val showPill by remember { derivedStateOf { tail.value < 0.98f } }
    val showDrop by remember { derivedStateOf { tail.value > 0.55f } }
    Box(Modifier.fillMaxWidth().heightIn(min = 60.dp), contentAlignment = Alignment.CenterEnd) {
        if (showPill || !dotted) Box(
            Modifier.graphicsLayer {
                val a = head.value
                val b = tail.value
                // В покое не обрезаем, чтобы не срезать свечение и тень таблетки.
                clip = a > 0.005f || b > 0.005f
                if (clip) shape = LiquidShape(a, b)
                alpha = 1f - ((b - 0.75f) / 0.23f).coerceIn(0f, 1f)
            },
        ) { pill() }
        if (showDrop) {
            val source = remember { MutableInteractionSource() }
            val pressed by source.collectIsPressedAsState()
            val swell by androidx.compose.animation.core.animateFloatAsState(
                if (pressed) 1.25f else 1f,
                androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 300f),
                label = "dropSwell",
            )
            Box(
                Modifier.padding(end = 16.dp).size(48.dp)
                    .graphicsLayer {
                        alpha = ((tail.value - 0.55f) / 0.4f).coerceIn(0f, 1f)
                        scaleX = swell
                        scaleY = swell
                    }
                    .clip(CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)
                    .pointerInput(Unit) {
                        var down = 0f
                        detectVerticalDragGestures(
                            onDragStart = { down = 0f },
                            onDragEnd = {
                                if (down > 20.dp.toPx()) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); restore() }
                            },
                        ) { change, dy -> change.consume(); down += dy }
                    }
                    .combinedClickable(
                        interactionSource = source, indication = null,
                        onDoubleClick = onRestore,
                        onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onHold() },
                        onClick = onOpen,
                    ),
            ) { Cover(cover, Modifier.fillMaxSize().graphicsLayer { rotationZ = angle }) }
        }
    }
}

/**
 * Капля в доке: задержать палец (или повести вбок) и катать по вкладкам. Отпустили — выбирается та, над которой капля.
 * События перехватываются на проходе Initial, поэтому кнопки под пальцем не срабатывают.
 */
internal fun Modifier.liquidDrag(
    count: Int,
    gapPx: Float,
    holdAllowed: (Int) -> Boolean,
    onMove: (Float) -> Unit,
    onEnd: (Int?) -> Unit,
): Modifier = pointerInput(count, gapPx) {
    if (count < 2) return@pointerInput
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val cell = (size.width - gapPx * (count - 1)) / count
        fun at(x: Float) = ((x - cell / 2) / (cell + gapPx)).coerceIn(0f, count - 1f)
        val wait = if (holdAllowed(Math.round(at(down.position.x)))) 220L else 60_000L
        var x = down.position.x
        // true — повели вбок, false — это обычное нажатие или вертикальный жест, null — удержали.
        val moved: Boolean? = withTimeoutOrNull(wait) {
            var result: Boolean? = null
            while (result == null) {
                val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                if (c == null || !c.pressed) {
                    result = false
                } else {
                    x = c.position.x
                    val d = c.position - down.position
                    if (d.getDistance() > viewConfiguration.touchSlop) result = abs(d.x) > abs(d.y)
                }
            }
            result
        }
        if (moved == false) return@awaitEachGesture
        onMove(at(x))
        var target: Int? = null
        try {
            while (true) {
                val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                c.consume()
                if (!c.pressed) {
                    target = Math.round(at(c.position.x))
                    break
                }
                onMove(at(c.position.x))
            }
        } finally {
            onEnd(target)
        }
    }
}
