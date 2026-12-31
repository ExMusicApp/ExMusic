package app.ymusic.m3e.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ymusic.m3e.R

// Glass-плеер, перенесённый из rx-playa: те же размеры, отступы и анимации.

internal val RX_GUTTER = 30.dp

/** Тонкая полоса: 7 → 12 dp пружиной под пальцем. Перемотка относительная к ширине, касание ставит позицию. */
@Composable
private fun RxSlider(
    value: Float, onValueChange: (Float) -> Unit, onFinish: () -> Unit,
    modifier: Modifier = Modifier, idle: Dp = 7.dp, active: Dp = 12.dp,
) {
    var dragging by remember { mutableStateOf(false) }
    val change by rememberUpdatedState(onValueChange)
    val finish by rememberUpdatedState(onFinish)
    val height by animateDpAsState(
        if (dragging) active else idle,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow), label = "rxSlider",
    )
    Canvas(
        modifier.fillMaxWidth().height(active + 22.dp).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                dragging = true
                fun at(x: Float) = change((x / size.width).coerceIn(0f, 1f))
                at(down.position.x)
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    if (c.positionChange() != Offset.Zero) { c.consume(); at(c.position.x) }
                }
                dragging = false
                finish()
            }
        },
    ) {
        val h = height.toPx()
        val top = Offset(0f, (size.height - h) / 2f)
        val r = CornerRadius(h / 2f)
        drawRoundRect(Color.White.copy(alpha = 0.26f), top, Size(size.width, h), r)
        val w = size.width * value.coerceIn(0f, 1f)
        if (w > 0f) drawRoundRect(Color.White.copy(alpha = 0.92f), top, Size(w.coerceAtLeast(h), h), r)
    }
}

@Composable
internal fun RxScrubber(seek: SeekUi, durationMs: Long) {
    Column(Modifier.fillMaxWidth()) {
        RxSlider(seek.shown, seek.onChange, seek.onFinish)
        // Зона касания полосы выше самой полосы, поэтому подписи подтянуты к ней.
        Box(Modifier.fillMaxWidth().offset(y = (-9).dp)) { SeekTimes(seek, durationMs) }
    }
}

@Composable
private fun RxGlyph(icon: Int, label: String, size: Dp, touch: Dp, heightScale: Float = 1f, onClick: () -> Unit) {
    Box(
        Modifier.size(touch).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), label, Modifier.size(size).graphicsLayer { scaleY = heightScale }, tint = Color.White)
    }
}

@Composable
internal fun RxTransport(playing: Boolean, loading: Boolean, onPrevious: () -> Unit, onPlayPause: () -> Unit, onNext: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
        RxGlyph(R.drawable.rx_previous, "Предыдущий трек", 53.dp, 53.dp, 0.85f, onPrevious)
        if (loading) Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(38.dp), color = Color.White, strokeWidth = 3.dp)
        } else RxGlyph(if (playing) R.drawable.rx_pause else R.drawable.rx_play, if (playing) "Пауза" else "Играть", 74.dp, 92.dp, onClick = onPlayPause)
        RxGlyph(R.drawable.rx_next, "Следующий трек", 53.dp, 53.dp, 0.85f, onNext)
    }
}

@Composable
internal fun RxVolume(value: Float, onValueChange: (Float) -> Unit, onFinish: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val tint = Color.White.copy(alpha = 0.5f)
        Icon(painterResource(R.drawable.ms_volume_down), null, Modifier.size(20.dp), tint = tint)
        Spacer(Modifier.width(10.dp))
        RxSlider(value, onValueChange, onFinish, Modifier.weight(1f), idle = 6.dp, active = 10.dp)
        Spacer(Modifier.width(10.dp))
        Icon(painterResource(R.drawable.ms_volume_up), null, Modifier.size(20.dp), tint = tint)
    }
}

/** Название и исполнитель слева, две круглые кнопки справа. */
@Composable
internal fun RxTitle(
    title: String, artists: String, liked: Boolean?, onTitle: () -> Unit, onArtist: () -> Unit, onLike: () -> Unit,
    more: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, modifier = Modifier.basicMarquee().clickable(onClick = onTitle))
            Text(artists, fontSize = 18.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.basicMarquee().clickable(onClick = onArtist))
        }
        val disc = Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))
        if (liked != null) {
            Box(disc.clickable(onClick = onLike), contentAlignment = Alignment.Center) {
                Icon(painterResource(if (liked) R.drawable.ms_ap_star else R.drawable.ms_ap_star_line), AppLang.tr("Нравится"), Modifier.size(20.dp), tint = Color.White)
            }
            Spacer(Modifier.width(10.dp))
        }
        Box(disc, contentAlignment = Alignment.Center) { more() }
    }
}

@Composable
private fun RxAction(icon: Int, label: String, lit: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (lit) Box(Modifier.size(35.dp).clip(RoundedCornerShape(7.dp)).background(Color.White.copy(alpha = 0.62f)))
        Icon(painterResource(icon), label, Modifier.size(26.dp), tint = if (lit) Color.Black.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.75f))
    }
}

/** Текст, капсула, очередь. В очереди капсула «вывод звука» превращается в «перемешать / повтор». */
@Composable
internal fun RxActions(
    lyricsOn: Boolean, queueOn: Boolean, repeatMode: Int,
    onLyrics: () -> Unit, onOutput: () -> Unit, onQueue: () -> Unit, onShuffle: () -> Unit, onRepeat: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        RxAction(R.drawable.ms_lyrics, "Текст песни", lyricsOn, onLyrics)
        AnimatedContent(
            queueOn,
            transitionSpec = {
                (fadeIn(tween(180, delayMillis = 140)) togetherWith fadeOut(tween(140)))
                    .using(SizeTransform(clip = false) { _, _ -> tween(220) })
            },
            label = "rxPill",
        ) { queue ->
            Row(Modifier.height(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)), verticalAlignment = Alignment.CenterVertically) {
                @Composable
                fun Segment(lit: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
                    Box(
                        Modifier.width(64.dp).fillMaxHeight().background(if (lit) Color.White.copy(alpha = 0.28f) else Color.Transparent).clickable(onClick = onClick),
                        contentAlignment = Alignment.Center,
                    ) { content() }
                }
                if (queue) {
                    Segment(false, onShuffle) { Text("⇄", color = Color.White, fontSize = 20.sp) }
                    Segment(repeatMode != 0, onRepeat) {
                        Icon(painterResource(if (repeatMode == 1) R.drawable.ms_repeat_one else R.drawable.ms_repeat), AppLang.tr("Повтор"), Modifier.size(22.dp), tint = Color.White)
                    }
                } else Segment(false, onOutput) {
                    Icon(painterResource(R.drawable.ms_airplay_like), AppLang.tr("Вывод звука"), Modifier.size(23.dp), tint = Color.White)
                }
            }
        }
        RxAction(R.drawable.ms_ap_queue, "Очередь", queueOn, onQueue)
    }
}
