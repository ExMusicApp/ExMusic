@file:OptIn(ExperimentalMaterial3Api::class)

package app.ymusic.m3e.ui

import app.ymusic.m3e.R
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.painterResource
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Кольцо загрузки Windows 10: пять точек, бегущих по кругу. */
@Composable
internal fun MetroRing(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val t by rememberInfiniteTransition(label = "ring").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2000, easing = LinearEasing)), label = "ringPhase",
    )
    Canvas(modifier.size(40.dp)) {
        val dot = size.minDimension * 0.07f
        val r = size.minDimension / 2f - dot
        repeat(5) { i ->
            val p = (t + i * 0.07f) % 1f
            // Точки разгоняются внизу и притормаживают наверху.
            val a = 2 * PI.toFloat() * p - sin(2 * PI.toFloat() * p) * 0.7f - PI.toFloat() / 2f
            drawCircle(color, dot, center + Offset(cos(a) * r, sin(a) * r))
        }
    }
}

/** Квадратный флажок или круглая радиокнопка Windows. */
@Composable
internal fun MetroMark(on: Boolean, round: Boolean, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val shape: Shape = if (round) CircleShape else RectangleShape
    Box(
        modifier.size(20.dp).background(if (on && !round) cs.primary else Color.Transparent, shape)
            .border(2.dp, if (on) cs.primary else cs.onSurface, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (on && round) Box(Modifier.size(10.dp).background(cs.onSurface, CircleShape))
        else if (on) Text("✓", color = cs.onPrimary, style = MaterialTheme.typography.labelMedium)
    }
}

/** Форма сегмента переключателя: в UWP прямоугольная. */
@Composable
internal fun segmentShape(index: Int, count: Int): Shape =
    if (StyleSettings.metro) RectangleShape else SegmentedButtonDefaults.itemShape(index = index, count = count)

/** Заглушка для настроек, недоступных в UWP. */
@Composable
internal fun MetroLocked() {
    Text(
        "В теме UWP этот пункт недоступен. Прежние настройки сохранены и вернутся в другой теме.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(8.dp),
    )
}

/** Значок play / pause в UWP: при смене состояния новый значок «выпрыгивает». */
@Composable
internal fun MetroPlayIcon(playing: Boolean, size: Dp, tint: Color = LocalContentColor.current) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        AnimatedContent(
            playing,
            transitionSpec = {
                (scaleIn(spring(dampingRatio = 0.5f, stiffness = 500f), initialScale = 0.4f) + fadeIn(tween(animMs(150)))) togetherWith
                    (scaleOut(tween(animMs(100)), targetScale = 0.4f) + fadeOut(tween(animMs(100))))
            },
            label = "metroPlay",
        ) { on -> Icon(painterResource(if (on) R.drawable.ms_pause else R.drawable.ms_play_arrow), if (on) AppLang.tr("Пауза") else AppLang.tr("Играть"), Modifier.size(size), tint = tint) }
    }
}
