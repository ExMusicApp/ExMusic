package app.ymusic.m3e.ui

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Обложки карточек волн в стиле Apple Music: мягкий цветной градиент и свой рисунок у каждой волны.
 * Всё рисуется кодом — без картинок в ресурсах, чётко на любом размере.
 * [base] — тон стеклянного блока под названием, [deep]→[main] — фон, [glow] и [accent] — пятна света.
 */
internal enum class WaveArt(val base: Color, val deep: Color, val main: Color, val glow: Color, val accent: Color) {
    Mine(Color(0xFF14546B), Color(0xFF0B2F55), Color(0xFF137C8B), Color(0xFF4BE3B5), Color(0xFF7B6CFF)),
    Energetic(Color(0xFFA83A1F), Color(0xFFB3202A), Color(0xFFF0632F), Color(0xFFFFD04A), Color(0xFFFF3D77)),
    Happy(Color(0xFFA82A62), Color(0xFF8E2387), Color(0xFFEC4C86), Color(0xFFFFB55C), Color(0xFFB36BFF)),
    Calm(Color(0xFF214A80), Color(0xFF172F6B), Color(0xFF3579BD), Color(0xFF9BE4E8), Color(0xFFB7A6FF)),
    Sad(Color(0xFF2E3156), Color(0xFF14152E), Color(0xFF454A80), Color(0xFF8C9BE8), Color(0xFF8A5BA8)),
    Workout(Color(0xFF701F24), Color(0xFF240A14), Color(0xFFA5232F), Color(0xFFFF7A35), Color(0xFFFFC533)),
    Work(Color(0xFF245541), Color(0xFF0F3636), Color(0xFF2F7D5B), Color(0xFFC4E86B), Color(0xFF38B6C9)),
    Track(Color(0xFF4A2D78), Color(0xFF231447), Color(0xFF6B3FA8), Color(0xFFF08AD8), Color(0xFF5A8CFF)),
    Artist(Color(0xFF33474F), Color(0xFF17242C), Color(0xFF486B7A), Color(0xFF9FE0D0), Color(0xFFE8A0B8)),
}

/** Фаза движения (0…2π) для играющей карточки; пока [running] = false, рисунок стоит. */
@Composable
internal fun rememberWavePhase(running: Boolean): State<Float> {
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var last = 0L
        while (true) withInfiniteAnimationFrameMillis { now ->
            if (last != 0L) phase.floatValue = (phase.floatValue + (now - last) / 1400f) % (2f * PI.toFloat())
            last = now
        }
    }
    return phase
}

/** Рисует обложку [art] на всю область. */
internal fun DrawScope.drawWaveArt(art: WaveArt, phase: Float = 0f) {
    val w = size.width
    val h = size.height
    val u = minOf(w, h)
    val line = u * 0.008f
    fun white(a: Float) = Color.White.copy(alpha = a)
    fun spot(color: Color, x: Float, y: Float, r: Float, a: Float = 0.9f) {
        val c = Offset(w * x, h * y)
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = a), color.copy(alpha = 0f)), center = c, radius = u * r), u * r, c)
    }
    fun ring(x: Float, y: Float, r: Float, a: Float, width: Float = line) =
        drawCircle(white(a), u * r, Offset(w * x, h * y), style = Stroke(width))
    fun dot(x: Float, y: Float, r: Float, a: Float) = drawCircle(white(a), u * r, Offset(w * x, h * y))

    /** Синусоида на высоте [y]; при [fill] закрашивается всё под ней. */
    fun wave(y: Float, amp: Float, turns: Float, shift: Float, a: Float, fill: Boolean) {
        val path = Path()
        val steps = 48
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val px = w * t
            val py = h * y + h * amp * sin(t * turns * 2f * PI.toFloat() + shift)
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        if (fill) {
            path.lineTo(w, h)
            path.lineTo(0f, h)
            path.close()
            drawPath(path, Brush.verticalGradient(listOf(white(a), white(a * 0.15f)), startY = h * (y - amp), endY = h))
        } else {
            drawPath(path, white(a), style = Stroke(line, cap = StrokeCap.Round))
        }
    }

    drawRect(Brush.linearGradient(listOf(art.deep, art.main), start = Offset.Zero, end = Offset(w, h)))
    spot(art.glow, 0.88f, 0.12f, 0.85f)
    spot(art.accent, 0.08f, 0.82f, 0.8f, 0.75f)

    when (art) {
        // Ленты из тонких линий — «бесконечная волна».
        WaveArt.Mine -> {
            for (i in 0 until 9) wave(0.30f + i * 0.030f, 0.13f - i * 0.006f, 1.15f, phase + i * 0.28f, 0.50f - i * 0.045f, false)
            wave(0.66f, 0.07f, 1.0f, -phase + 2.2f, 0.16f, true)
        }
        // Лучи из угла и яркое ядро.
        WaveArt.Energetic -> {
            val c = Offset(w * 0.82f, h * 0.18f)
            val far = w + h
            for (i in 0 until 18) {
                val a = i * (2f * PI.toFloat() / 18f) + phase / 6f
                val ray = Path().apply {
                    moveTo(c.x, c.y)
                    lineTo(c.x + cos(a) * far, c.y + sin(a) * far)
                    lineTo(c.x + cos(a + 0.13f) * far, c.y + sin(a + 0.13f) * far)
                    close()
                }
                drawPath(ray, white(0.09f))
            }
            spot(Color(0xFFFFF3B0), 0.82f, 0.18f, 0.34f, 1f)
            ring(0.82f, 0.18f, 0.27f, 0.35f)
            ring(0.82f, 0.18f, 0.40f, 0.18f)
        }
        // Стеклянные пузыри.
        WaveArt.Happy -> {
            listOf(
                Triple(0.78f, 0.24f, 0.22f), Triple(0.18f, 0.20f, 0.11f), Triple(0.56f, 0.10f, 0.06f),
                Triple(0.90f, 0.62f, 0.10f), Triple(0.12f, 0.66f, 0.18f), Triple(0.40f, 0.34f, 0.035f),
            ).forEachIndexed { i, (x, y, r) ->
                val yy = y + 0.02f * sin(phase + i)
                val c = Offset(w * x, h * yy)
                val lit = Offset(c.x - u * r * 0.35f, c.y - u * r * 0.35f)
                drawCircle(Brush.radialGradient(listOf(white(0.55f), white(0.08f)), center = lit, radius = u * r * 1.5f), u * r, c)
                ring(x, yy, r, 0.45f)
            }
        }
        // Луна над слоями тихой воды.
        WaveArt.Calm -> {
            spot(Color.White, 0.82f, 0.17f, 0.25f, 0.45f)
            dot(0.82f, 0.17f, 0.095f, 0.90f)
            wave(0.54f, 0.035f, 1.2f, phase + 0.4f, 0.20f, true)
            wave(0.64f, 0.045f, 0.9f, -phase + 2.6f, 0.22f, true)
            wave(0.76f, 0.035f, 1.4f, phase + 4.1f, 0.24f, true)
        }
        // Полумесяц и косой дождь.
        WaveArt.Sad -> {
            val c = Offset(w * 0.82f, h * 0.17f)
            fun disc(center: Offset, r: Float) = Path().apply { addOval(Rect(center, r)) }
            val moon = Path.combine(PathOperation.Difference, disc(c, u * 0.11f), disc(Offset(c.x + u * 0.06f, c.y - u * 0.035f), u * 0.10f))
            drawPath(moon, white(0.90f))
            for (i in 0 until 26) {
                val x = (i * 0.383f) % 1.1f
                val y = (i * 0.617f + phase / (2f * PI.toFloat())) % 1f
                val len = u * (0.06f + (i % 4) * 0.025f)
                drawLine(
                    white(0.14f + (i % 3) * 0.08f), Offset(w * x, h * y), Offset(w * x - len * 0.35f, h * y + len),
                    strokeWidth = line, cap = StrokeCap.Round,
                )
            }
        }
        // Скоростные полосы.
        WaveArt.Workout -> {
            for (i in 0 until 7) {
                val y = 0.10f + i * 0.115f
                val x = 0.30f + ((i * 0.37f) % 0.5f) + 0.04f * sin(phase * 2f + i)
                val from = Offset(w * x, h * y)
                val to = Offset(w * 1.15f, h * y - (w * 1.15f - w * x) * 0.45f)
                drawLine(
                    Brush.linearGradient(listOf(white(0f), white(0.55f - (i % 3) * 0.12f)), start = from, end = to),
                    from, to, strokeWidth = u * (0.022f + (i % 3) * 0.018f), cap = StrokeCap.Round,
                )
            }
        }
        // Спокойный ритм точек и концентрические круги.
        WaveArt.Work -> {
            for (row in 0 until 9) for (col in 0 until 11) {
                val pulse = 0.5f + 0.5f * sin(phase + (row + col) * 0.55f)
                dot(0.06f + col * 0.088f, 0.07f + row * 0.11f, 0.006f + 0.008f * pulse, 0.10f + 0.28f * pulse)
            }
            for (i in 1..4) ring(0.80f, 0.22f, i * 0.11f, 0.40f - i * 0.07f)
        }
        // Виниловая пластинка.
        WaveArt.Track -> {
            val cx = 0.80f
            val cy = 0.24f
            drawCircle(Color.Black.copy(alpha = 0.30f), u * 0.46f, Offset(w * cx, h * cy))
            for (i in 0 until 8) ring(cx, cy, 0.19f + i * 0.036f, if (i % 2 == 0) 0.22f else 0.10f, line * 0.6f)
            drawCircle(art.glow, u * 0.14f, Offset(w * cx, h * cy))
            dot(cx, cy, 0.025f, 0.95f)
            // блик, по нему видно вращение
            val a = phase - 2.2f
            val r = u * 0.34f
            drawArc(
                white(0.45f), startAngle = a * 180f / PI.toFloat(), sweepAngle = 50f, useCenter = false,
                topLeft = Offset(w * cx - r, h * cy - r), size = Size(r * 2f, r * 2f), style = Stroke(line * 2f, cap = StrokeCap.Round),
            )
        }
        // Орбиты.
        WaveArt.Artist -> {
            val cx = 0.72f
            val cy = 0.28f
            spot(Color.White, cx, cy, 0.24f, 0.55f)
            dot(cx, cy, 0.09f, 0.90f)
            listOf(0.22f, 0.36f, 0.52f, 0.70f).forEachIndexed { i, r ->
                ring(cx, cy, r, 0.34f - i * 0.06f)
                val a = i * 1.9f + 0.6f + phase * (if (i % 2 == 0) 1f else -1f)
                drawCircle(white(0.85f), u * (0.030f - i * 0.004f), Offset(w * cx + u * r * cos(a), h * cy + u * r * sin(a)))
            }
        }
    }
}
