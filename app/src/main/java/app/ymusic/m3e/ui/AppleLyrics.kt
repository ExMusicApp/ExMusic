package app.ymusic.m3e.ui

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Column
import app.ymusic.m3e.data.LinePart
import app.ymusic.m3e.data.LyricLine
import app.ymusic.m3e.data.LyricWord
import app.ymusic.m3e.data.LyricsSource
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun lyricKey(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

/**
 * Готовит строки для караоке: у каждой непустой строки есть пословные таймкоды.
 * Настоящие берутся из самой строки или из другого источника с той же строкой (NetEase, Kugou);
 * иначе время строки делится между словами пропорционально их длине.
 */
internal fun karaokeLines(lines: List<LyricLine>, all: List<LyricsSource>): List<LyricLine> {
    val donors = all.flatMap { it.synced }.filter { it.words != null }.groupBy { lyricKey(it.text) }
    val out = lines.mapIndexed { i, l ->
        if (l.text.isBlank() || l.words != null) return@mapIndexed l
        val d = donors[lyricKey(l.text)]?.minByOrNull { kotlin.math.abs(it.timeMs - l.timeMs) }
        if (d != null && kotlin.math.abs(d.timeMs - l.timeMs) < 3000) {
            val shift = l.timeMs - d.timeMs
            return@mapIndexed l.copy(text = d.text, words = d.words!!.map { LyricWord(it.startMs + shift, it.endMs + shift, it.text) })
        }
        val parts = Regex("""\S+\s*""").findAll(l.text).map { it.value }.toList()
        val chars = parts.sumOf { it.length }.coerceAtLeast(1)
        val next = lines.getOrNull(i + 1)?.timeMs ?: (l.timeMs + 5000)
        val dur = minOf((next - l.timeMs) * 92 / 100, chars * 110L + 500).coerceAtLeast(200)
        var at = l.timeMs
        l.copy(text = parts.joinToString(""), words = parts.map { p ->
            val w = LyricWord(at, at + dur * p.length / chars, p)
            at = w.endMs
            w
        })
    }
    // Долгое вступление — три точки, как в Apple Music.
    return if ((out.firstOrNull()?.timeMs ?: 0L) > 5000) listOf(LyricLine(0, "")) + out else out
}

/** Одна строка с заливкой по словам: слово слегка приподнимается, долгие слова светятся. */
internal fun ContentDrawScope.drawKaraoke(r: TextLayoutResult, words: List<LyricWord>, pos: Long, color: Color) {
    var from = 0
    val length = r.layoutInput.text.length
    val feather = 14.dp.toPx()
    for (w in words) {
        val a = from.coerceAtMost(length)
        val b = (from + w.text.length).coerceAtMost(length)
        from = b
        val end = a + w.text.trimEnd().length.coerceAtMost(b - a)
        if (end <= a) continue
        val dur = (w.endMs - w.startMs).coerceAtLeast(1)
        val p = ((pos - w.startMs).toFloat() / dur).coerceIn(0f, 1f)
        val rise = FastOutSlowInEasing.transform(((pos - w.startMs) / 450f).coerceIn(0f, 1f)) * 2.5.dp.toPx()
        val glow = if (dur > 900 && p > 0f && p < 1f) kotlin.math.sin(p * Math.PI.toFloat()) else 0f
        // Слово может переноситься — идём по кускам на каждой визуальной строке.
        val total = (end - a).toFloat()
        var done = 0
        var i = a
        while (i < end) {
            val line = r.getLineForOffset(i)
            val j = minOf(end, r.getLineEnd(line)).coerceAtLeast(i + 1)
            val first = r.getBoundingBox(i)
            val last = r.getBoundingBox(j - 1)
            val left = minOf(first.left, last.left)
            val right = maxOf(first.right, last.right)
            val part = ((p * total - done) / (j - i)).coerceIn(0f, 1f)
            val x = left - feather + (right - left + feather * 2) * part
            translate(top = -rise) {
                clipRect(left, r.getLineTop(line), right, r.getLineBottom(line)) {
                    drawText(r, color = color.copy(alpha = 0.34f))
                    if (part >= 1f) drawText(r, color = color)
                    else if (part > 0f) drawText(
                        r,
                        brush = Brush.horizontalGradient(listOf(color, color.copy(alpha = 0f)), startX = x - feather, endX = x + feather),
                    )
                    if (glow > 0.05f && part > 0f) drawText(
                        r, color = color.copy(alpha = 0.25f * glow),
                        shadow = Shadow(color.copy(alpha = 0.9f * glow), Offset.Zero, 22f * glow),
                    )
                }
            }
            done += j - i
            i = j
        }
    }
}

/** Три «дышащие» точки проигрыша. */
@Composable
private fun InterludeDots(start: Long, end: Long, pos: () -> Long, color: Color) {
    Box(
        Modifier.padding(vertical = 14.dp).size(72.dp, 20.dp).drawWithContent {
            val now = pos()
            val p = ((now - start).toFloat() / (end - start).coerceAtLeast(1)).coerceIn(0f, 1f)
            val breathe = 1f + 0.12f * kotlin.math.sin(now / 480f)
            for (k in 0..2) drawCircle(
                color.copy(alpha = 0.3f + 0.7f * (p * 3 - k).coerceIn(0f, 1f)),
                radius = 5.5.dp.toPx() * breathe,
                center = Offset(10.dp.toPx() + k * 22.dp.toPx(), size.height / 2),
            )
        },
    )
}

/** Синхронный текст в стиле Apple Music: караоке, каскадная прокрутка, размытие дальних строк. */
@Composable
internal fun AppleLyrics(
    lines: List<LyricLine>, playing: Boolean, position: () -> Long, onSeek: (Long) -> Unit,
    color: Color, fontSize: Float, modifier: Modifier = Modifier, blur: Boolean = true,
    parts: List<LinePart?> = emptyList(),
) {
    val pos = remember { mutableLongStateOf(position()) }
    val currentPosition by rememberUpdatedState(position)
    LaunchedEffect(playing, lines) {
        do {
            pos.longValue = currentPosition()
            if (playing) withFrameMillis { } else delay(250)
        } while (true)
    }
    val idx by remember(lines) { derivedStateOf { lines.indexOfLast { it.timeMs <= pos.longValue + 120 } } }
    val list = rememberLazyListState()
    val offsets = remember(lines) { mutableStateMapOf<Int, Float>() }
    var manual by remember(lines) { mutableStateOf(false) }
    val dragged by list.interactionSource.collectIsDraggedAsState()
    // После ручного листания появляется кнопка «Вернуться к такту»; без нажатия текст вернётся сам через 8 секунд.
    LaunchedEffect(dragged, manual) {
        if (dragged) manual = true else if (manual) { delay(8000); manual = false }
    }
    LaunchedEffect(idx, manual, lines) {
        if (manual || idx < 0) return@LaunchedEffect
        val target = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == idx }
        if (target == null) {
            offsets.clear()
            list.scrollToItem(idx)
            return@LaunchedEffect
        }
        val moved = list.scrollBy(target.offset.toFloat())
        for (i in (idx - 4)..(idx + 12)) {
            if (i !in lines.indices) continue
            val begin = (offsets[i] ?: 0f) + moved
            offsets[i] = begin
            launch {
                delay((i - idx + 1).coerceIn(0, 9) * 45L)
                animate(begin, 0f, animationSpec = spring(dampingRatio = 0.82f, stiffness = 110f)) { v, _ -> offsets[i] = v }
            }
        }
    }
    val style = TextStyle(
        fontSize = fontSize.sp, lineHeight = (fontSize * 1.2f).sp, fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
    )
    BoxWithConstraints(modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(0f to Color.Transparent, 0.09f to Color.Black, 0.82f to Color.Black, 1f to Color.Transparent),
                    blendMode = BlendMode.DstIn,
                )
            },
            state = list,
            contentPadding = PaddingValues(top = maxHeight * 0.14f, bottom = maxHeight * 0.8f, start = 24.dp, end = 24.dp),
        ) {
            itemsIndexed(lines) { i, l ->
                val active = i == idx
                val focus by animateFloatAsState(if (active) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 170f), label = "focus")
                val far = if (!blur || manual || idx < 0 || active) 0f else (kotlin.math.abs(i - idx) * 1.4f).coerceAtMost(7f)
                val radius by animateFloatAsState(far, tween(450), label = "blur")
                val press = remember { MutableInteractionSource() }
                val pressed by press.collectIsPressedAsState()
                val pressScale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(stiffness = 500f), label = "press")
                var layout by remember(l.text, fontSize) { mutableStateOf<TextLayoutResult?>(null) }
                // Фит: партии разных артистов — по разным сторонам, как в Apple Music.
                val part = parts.getOrNull(i)
                val right = part?.right == true
                val side = if (parts.isEmpty()) Modifier else Modifier.padding(start = if (right) 40.dp else 0.dp, end = if (right) 0.dp else 40.dp)
                Box(
                    Modifier.fillMaxWidth()
                        .graphicsLayer {
                            translationY = offsets[i] ?: 0f
                            val s = (0.96f + 0.04f * focus) * pressScale
                            scaleX = s; scaleY = s
                            transformOrigin = TransformOrigin(if (right) 1f else 0f, 0.5f)
                            val r = radius * density
                            renderEffect = if (Build.VERSION.SDK_INT >= 31 && r > 0.5f) BlurEffect(r, r, TileMode.Decal) else null
                        }
                        // Мягкая подложка под строкой, пока палец на ней.
                        .drawBehind {
                            val a = ((1f - pressScale) / 0.05f).coerceIn(0f, 1f)
                            if (a > 0f) drawRoundRect(color.copy(alpha = 0.1f * a), cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx()))
                        }
                        .clickable(press, indication = null) { onSeek(l.timeMs); pos.longValue = l.timeMs; manual = false },
                ) {
                    if (l.text.isBlank()) {
                        val next = lines.getOrNull(i + 1)?.timeMs ?: (l.timeMs + 5000)
                        if (active && next - l.timeMs > 3000) InterludeDots(l.timeMs, next, { pos.longValue }, color)
                        else Spacer(Modifier.height(8.dp))
                    } else {
                        Column(Modifier.fillMaxWidth().then(side)) {
                        if (part != null && part.starts) Text(
                            part.singer.orEmpty(), color = color.copy(alpha = 0.55f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            textAlign = if (right) TextAlign.End else TextAlign.Start,
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        )
                        Text(
                            l.text, style = if (right) style.copy(textAlign = TextAlign.End) else style,
                            color = color.copy(alpha = if (active) 0.34f else if (manual) 0.55f else 0.3f),
                            onTextLayout = { layout = it },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).drawWithContent {
                                val r = layout
                                val w = l.words
                                if (active && r != null && w != null) drawKaraoke(r, w, pos.longValue, color) else drawContent()
                            },
                        )
                        }
                    }
                }
            }
        }
        if (manual && idx >= 0) Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).clip(CircleShape)
                // Подложка контрастна цвету текста, поэтому кнопка читается в любой теме.
                .background(color.copy(alpha = 0.92f)).clickable { manual = false }.padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            val onColor = if (color.red + color.green + color.blue > 1.5f) Color.Black else Color.White
            Text("Вернуться к такту", color = onColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Фон как в Apple Music: размытая обложка, цветные пятна которой медленно плывут. */
@Composable
internal fun AppleBackdrop(cover: String?, moving: Boolean) {
    val ctx = LocalContext.current
    // Крошечная картинка сама даёт мягкие пятна и на Android без blur.
    val side = if (Build.VERSION.SDK_INT >= 31) 96 else 12
    val model = remember(cover) { ImageRequest.Builder(ctx).data(cover).size(side, side).build() }
    val turn = remember { Animatable(0f) }
    LaunchedEffect(moving) {
        while (moving) {
            turn.animateTo(turn.value + 360f, tween(60_000, easing = LinearEasing))
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF1C1C1E))) {
        @Composable
        fun Blob(align: Alignment, speed: Float, scale: Float, alpha: Float) = AsyncImage(
            model = model, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.align(align).fillMaxSize().graphicsLayer {
                rotationZ = turn.value * speed; scaleX = scale; scaleY = scale; this.alpha = alpha
            }.blur(70.dp),
        )
        Blob(Alignment.Center, 1f, 2.4f, 1f)
        Blob(Alignment.TopStart, -2f, 1.3f, 0.55f)
        Blob(Alignment.BottomEnd, 2f, 1.3f, 0.45f)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)))
    }
}

/** Кнопка как в iOS: при нажатии значок сжимается и появляется мягкий круг. */
@Composable
internal fun ApplePressButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.82f else 1f, spring(dampingRatio = 0.45f, stiffness = 500f), label = "scale")
    val halo by animateFloatAsState(if (pressed) 0.16f else 0f, tween(if (pressed) 60 else 350), label = "halo")
    Box(
        modifier.clickable(source, indication = null, onClick = onClick)
            .drawWithContent { drawCircle(Color.White.copy(alpha = halo)); drawContent() }
            .graphicsLayer { scaleX = scale; scaleY = scale },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Перетекание «пауза ↔ играть». */
@Composable
internal fun ApplePlayIcon(playing: Boolean, pause: Int, play: Int, size: Int, tint: Color) {
    AnimatedContent(
        playing,
        transitionSpec = { (scaleIn(spring(0.55f, 450f), 0.3f) + fadeIn(tween(120))) togetherWith (scaleOut(tween(150), 0.3f) + fadeOut(tween(100))) },
        label = "playPause",
    ) { on ->
        Icon(androidx.compose.ui.res.painterResource(if (on) pause else play), if (on) AppLang.tr("Пауза") else AppLang.tr("Играть"), Modifier.size(size.dp), tint = tint)
    }
}

/** Тонкая капсула iOS: пока тянут, становится толще. Тянется относительно текущего значения. */
@Composable
internal fun AppleSlider(value: Float, onChange: (Float) -> Unit, onFinish: () -> Unit, modifier: Modifier = Modifier) {
    var dragging by remember { mutableStateOf(false) }
    val thick by animateFloatAsState(if (dragging) 14f else 7f, spring(dampingRatio = 0.6f, stiffness = 400f), label = "thick")
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val finish by rememberUpdatedState(onFinish)
    Box(
        modifier.fillMaxWidth().height(28.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    dragging = true
                    var v = current
                    var moved = false
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) break
                        val dx = c.position.x - c.previousPosition.x
                        if (dx != 0f) {
                            moved = true
                            v = (v + dx / size.width).coerceIn(0f, 1f)
                            change(v)
                        }
                        c.consume()
                    }
                    dragging = false
                    if (moved) finish()
                }
            }
            .drawWithContent {
                val h = thick.dp.toPx()
                val top = (size.height - h) / 2
                val path = Path().apply {
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, top, size.width, top + h, h / 2, h / 2))
                }
                clipPath(path) {
                    drawRect(Color.White.copy(alpha = 0.25f), Offset(0f, top), androidx.compose.ui.geometry.Size(size.width, h))
                    drawRect(
                        Color.White.copy(alpha = if (dragging) 1f else 0.7f), Offset(0f, top),
                        androidx.compose.ui.geometry.Size(size.width * current.coerceIn(0f, 1f), h),
                    )
                }
            },
    )
}
