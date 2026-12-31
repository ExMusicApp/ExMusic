@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)

package app.ymusic.m3e.ui

import androidx.compose.ui.graphics.Brush
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ymusic.m3e.App
import app.ymusic.m3e.R
import app.ymusic.m3e.AppViewModel
import app.ymusic.m3e.data.UnboxAction
import app.ymusic.m3e.data.UnboxActionKind
import app.ymusic.m3e.data.UnboxAlign
import app.ymusic.m3e.data.UnboxBlock
import app.ymusic.m3e.data.UnboxContent
import app.ymusic.m3e.data.UnboxEntry
import app.ymusic.m3e.data.UnboxSlide
import app.ymusic.m3e.data.UnboxStory
import app.ymusic.m3e.data.UnboxingRepo
import app.ymusic.m3e.data.unboxImageUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.Text as M3Text

/** Состояние «Распаковки»: открыта ли она (отдельным полноэкранным окном поверх всего приложения). */
internal object UnboxingNav {
    var open by mutableStateOf(false)
}

// ---------- Плитка на главной ----------

/** Кнопка «Распаковка 2026» для главного экрана (только аккаунт Яндекса). */
@Composable
internal fun UnboxingTile(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "unboxTile",
    )
    val spin by unboxSpin(24000)
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        interactionSource = source,
        modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale },
        shape = rounded(28),
        color = c.tertiaryContainer,
        contentColor = c.onTertiaryContainer,
    ) {
        Row(
            Modifier.heightIn(min = 88.dp).padding(start = 20.dp + shapeInset(), end = 16.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Распаковка 2026", style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1)
                Text("Итоги вашего года в Яндекс Музыке", style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            }
            Spacer(Modifier.width(12.dp))
            Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.fillMaxSize().graphicsLayer { rotationZ = spin }
                        .clip(MaterialShapes.Cookie12Sided.adaptiveShape()).background(c.tertiary),
                )
                Icon(painterResource(R.drawable.ms_leaderboard), null, Modifier.size(28.dp), tint = c.onTertiary)
            }
        }
    }
}

// ---------- Страница ----------

/**
 * «Распаковка» отдельным окном на весь экран: оно перекрывает док, мини-плеер и свайпы между вкладками главного экрана,
 * поэтому, пока итоги открыты, остального интерфейса не видно и до него не дотянуться. Назад/крестик закрывают окно.
 */
@Composable
internal fun UnboxingDialog(vm: AppViewModel, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
                UnboxingPage(vm, onClose)
            }
        }
    }
}

/** Итоги на весь экран: слайды листаются свайпом или нажатием по краям карточки. */
@Composable
internal fun UnboxingPage(vm: AppViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val token = state.activeToken
    var reload by remember { mutableIntStateOf(0) }
    var story by remember { mutableStateOf<UnboxStory?>(null) }
    var failed by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(token, reload) {
        failed = false
        if (reload > 0) UnboxingRepo.forget()
        val r = withContext(Dispatchers.IO) { runCatching { UnboxingRepo.load(App.instance.http, token) } }
        story = r.getOrNull()
        failed = r.isFailure
        reason = r.exceptionOrNull()?.message
    }
    val s = story
    Column(Modifier.fillMaxSize()) {
        if (s != null) {
            UnboxStoryScreen(vm, s, onBack)
        } else {
            SubPageBar("Распаковка 2026", onBack, subtitle = "Итоги года")
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (failed) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Text("Невозможно получить итоги", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        reason?.let {
                            Spacer(Modifier.height(4.dp))
                            M3Text(it.take(500), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { failed = false; reload++ }) { Text("Повторить") }
                    }
                } else {
                    LoadingIndicator(Modifier.size(64.dp))
                }
            }
        }
    }
}

@Composable
private fun UnboxStoryScreen(vm: AppViewModel, story: UnboxStory, onBack: () -> Unit) {
    val count = story.slides.size
    val pager = rememberPagerState(pageCount = { count })
    val scope = rememberCoroutineScope()
    // Если слайд предлагает послушать (трейлер-треки или волна Люмена), музыка включается сразу, как слайд остановился на экране.
    // Задержка не даёт запускать треки на каждом слайде, пока их быстро пролистывают.
    LaunchedEffect(pager.settledPage) {
        val slide = story.slides[pager.settledPage]
        delay(350)
        if (unboxIsWave(slide)) vm.startWave()
        else if (slide.tracks.isNotEmpty() && !slide.id.contains("intro")) vm.play(slide.tracks, 0)
    }
    // Первый слайд белый, остальные — сине-фиолетовые, как в Apple Music Replay.
    // В стиле UWP — плоская чёрная распаковка с акцентным цветом, без стекла.
    val metro = StyleSettings.metro
    val accent = MaterialTheme.colorScheme.primary
    val light = !metro && pager.currentPage == 0
    val bg by androidx.compose.animation.animateColorAsState(if (metro) Color.Black else if (light) Color.White else ReplayBlue, tween(animMs(400)), label = "replayBg")
    val fg = if (light) Color.Black else Color.White
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(
            primary = if (metro) accent else if (light) ReplayBlue else Color.White,
            onPrimary = if (metro) Color.Black else if (light) Color.White else ReplayBlue,
            surface = bg, onSurface = fg, onSurfaceVariant = fg.copy(alpha = 0.7f),
            secondaryContainer = fg.copy(alpha = 0.16f), onSecondaryContainer = fg,
        ),
    ) {
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides fg) {
    Column(Modifier.fillMaxSize().background(bg)) {
        Box(Modifier.fillMaxWidth().padding(end = 14.dp, top = 8.dp), contentAlignment = Alignment.CenterEnd) {
            if (metro) {
                // UWP: плоская квадратная кнопка без бликов и стеклянной каймы.
                Box(
                    Modifier.size(40.dp).background(fg.copy(alpha = 0.12f)).clickable(onClick = withHaptic(HapticKind.Tick, onBack)),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.ms_close), contentDescription = AppLang.tr("Закрыть")) }
            } else {
                // Стеклянная круглая кнопка.
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(fg.copy(alpha = 0.12f))
                        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0.08f))), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ms_close), contentDescription = AppLang.tr("Закрыть")) } }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).height(3.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(count) { i ->
                Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape).background(fg.copy(alpha = if (i <= pager.currentPage) 1f else 0.3f)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            M3Text(if (metro) AppLang.tr("распаковка 2026") else "Replay", Modifier.weight(1f), fontSize = 24.sp, fontWeight = if (metro) FontWeight.Light else FontWeight.Black)
            M3Text(AppLang.tr("Яндекс Музыка"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth(), pageSpacing = 12.dp) { page ->
            val slide = story.slides[page]
            Column(Modifier.fillMaxSize()) {
                UnboxSlideView(
                    slide = slide, index = page, active = pager.currentPage == page,
                    onPrev = { scope.launch { pager.animateScrollToPage((page - 1).coerceAtLeast(0)) } },
                    onNext = { scope.launch { pager.animateScrollToPage((page + 1).coerceAtMost(count - 1)) } },
                    modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp),
                )
                UnboxActions(vm, slide, first = page == 0)
            }
        }
    }
    }
    }
}

private val ReplayBlue = Color(0xFF5265E8)

// ---------- Слайд ----------

private class UnboxPal(val container: Color, val content: Color, val accent: Color, val onAccent: Color)

@Composable
private fun unboxPal(i: Int): UnboxPal {
    val c = MaterialTheme.colorScheme
    return UnboxPal(Color.Transparent, c.onSurface, c.primary, c.onPrimary)
}

@Composable
private fun unboxShape(i: Int): Shape = when (((i % 5) + 5) % 5) {
    0 -> MaterialShapes.Cookie9Sided.adaptiveShape()
    1 -> MaterialShapes.Cookie12Sided.adaptiveShape()
    2 -> MaterialShapes.Clover4Leaf.adaptiveShape()
    3 -> MaterialShapes.Sunny.adaptiveShape()
    else -> MaterialShapes.Flower.adaptiveShape()
}

/** Угол медленного вращения декоративных фигур; при включённой «Оптимизации» фигуры стоят. */
@Composable
internal fun unboxSpin(durationMs: Int): State<Float> {
    if (ThemeSettings.optimize) return remember { mutableFloatStateOf(0f) }
    val t = rememberInfiniteTransition(label = "unboxSpin")
    return t.animateFloat(0f, 360f, infiniteRepeatable(tween(durationMs, easing = LinearEasing)), label = "unboxDeg")
}

private fun unboxHeroIcon(id: String): Int = when {
    "genre" in id -> R.drawable.ms_library_music
    "era" in id -> R.drawable.ms_schedule
    "podcast" in id -> R.drawable.ms_podcasts
    "heart" in id -> R.drawable.ms_favorite
    "repeat" in id -> R.drawable.ms_repeat
    "pay" in id -> R.drawable.ms_payments
    "lumen" in id -> R.drawable.ms_graphic_eq
    else -> R.drawable.ms_music_note
}

@Composable
private fun UnboxSlideView(slide: UnboxSlide, index: Int, active: Boolean, onPrev: () -> Unit, onNext: () -> Unit, modifier: Modifier) {
    val pal = unboxPal(index)
    val enter by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(animMs(500), easing = FastOutSlowInEasing),
        label = "unboxEnter",
    )
    val c = slide.content
    Surface(
        modifier = modifier.fillMaxSize().pointerInput(index) {
            detectTapGestures(onTap = { off -> if (off.x < size.width * 0.3f) onPrev() else onNext() })
        },
        shape = containerShape(40), color = pal.container, contentColor = pal.content,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val h = maxHeight
            val textOnly = c is UnboxContent.Blocks && c.blocks.all { it is UnboxBlock.Text }
            val top = c is UnboxContent.Blocks && c.align == UnboxAlign.Top
            val arrangement = when {
                textOnly && top -> Arrangement.SpaceBetween
                textOnly -> Arrangement.spacedBy(28.dp, Alignment.CenterVertically)
                else -> Arrangement.spacedBy(18.dp, Alignment.CenterVertically)
            }
            Column(
                Modifier.graphicsLayer { alpha = enter; translationY = (1f - enter) * 48f }
                    .clipToBounds().verticalScroll(rememberScrollState()).fillMaxWidth().heightIn(min = h).padding(24.dp),
                verticalArrangement = arrangement,
                horizontalAlignment = Alignment.Start,
            ) {
                val heroSize = (h * 0.38f).coerceIn(140.dp, 300.dp)
                when (c) {
                    is UnboxContent.Blocks -> c.blocks.forEachIndexed { bi, b ->
                        when (b) {
                            is UnboxBlock.Text -> UnboxText(b, pal.content)
                            is UnboxBlock.Counter -> UnboxCounter(b.value, active, pal.content)
                            is UnboxBlock.Photo -> Cover(
                                model = unboxImageUrl(b.image, 600),
                                modifier = Modifier.size(if (b.wide) 240.dp else 220.dp)
                                    .clip(if (b.wide) RoundedCornerShape(28.dp) else unboxShape(index + bi)),
                            )
                            is UnboxBlock.Photos -> UnboxPhotos(b.images, pal.container, index)
                        }
                    }
                    is UnboxContent.Ranking -> UnboxRanking(c, pal, active, index)
                    is UnboxContent.Flags -> UnboxFlags(c, pal, index)
                    is UnboxContent.Entity -> UnboxEntity(c, pal, index)
                    is UnboxContent.Collage -> UnboxCollage(c, pal, index)
                }
                slide.disclaimer?.let {
                    M3Text(
                        unboxHtml(it, pal.content), style = MaterialTheme.typography.labelSmall,
                        color = pal.content.copy(alpha = 0.7f), textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun UnboxHero(id: String, pal: UnboxPal, size: Dp, seed: Int) {
    val spin by unboxSpin(30000)
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = spin }.clip(unboxShape(seed)).background(pal.accent))
        Icon(painterResource(unboxHeroIcon(id)), null, Modifier.fillMaxSize(0.4f), tint = pal.onAccent)
    }
}

@Composable
private fun UnboxText(b: UnboxBlock.Text, color: Color) {
    val t = MaterialTheme.typography
    val style = when {
        b.size >= 64f -> t.displayLargeEmphasized
        b.size >= 40f -> t.displayMediumEmphasized
        b.size >= 30f -> t.displaySmallEmphasized
        b.size >= 24f -> t.headlineMediumEmphasized
        b.headline -> t.headlineSmallEmphasized
        else -> t.bodyLarge
    }
    FitText(
        text = b.text, modifier = Modifier.fillMaxWidth(), style = if (b.headline) style.copy(fontWeight = if (StyleSettings.metro) FontWeight.Light else FontWeight.Black) else style,
        maxLines = if (b.headline) 4 else 6, color = color, textAlign = TextAlign.Start,
    )
}

private fun unboxGroup(n: Long): String {
    val s = n.toString()
    val sb = StringBuilder()
    s.forEachIndexed { i, ch ->
        if (i > 0 && (s.length - i) % 3 == 0) sb.append('\u00A0')
        sb.append(ch)
    }
    return sb.toString()
}

/** Число «набегает» от нуля, когда слайд становится текущим. */
@Composable
private fun UnboxCounter(value: Long, active: Boolean, color: Color) {
    val v by animateFloatAsState(
        targetValue = if (active) value.toFloat() else 0f,
        animationSpec = tween(if (ThemeSettings.optimize) 1 else 1600, easing = FastOutSlowInEasing),
        label = "unboxCount",
    )
    val len = unboxGroup(value).length
    val sp = when { len <= 5 -> 88.sp; len <= 7 -> 72.sp; else -> 56.sp }
    M3Text(
        unboxGroup(v.toLong()), color = color, maxLines = 1, softWrap = false, textAlign = TextAlign.Start,
        style = MaterialTheme.typography.displayLargeEmphasized.copy(fontSize = sp, lineHeight = sp * 1.1f),
    )
}

@Composable
private fun UnboxPhotos(images: List<String>, ring: Color, seed: Int) {
    val n = images.size.coerceAtMost(5)
    val size = if (n <= 3) 112.dp else 88.dp
    Row(horizontalArrangement = Arrangement.spacedBy(-(size / 4)), verticalAlignment = Alignment.CenterVertically) {
        images.take(n).forEachIndexed { i, url ->
            val shape = unboxShape(seed + i)
            Cover(model = unboxImageUrl(url, 400), modifier = Modifier.size(size).clip(shape).border(3.dp, ring, shape))
        }
    }
}

@Composable
private fun UnboxRanking(c: UnboxContent.Ranking, pal: UnboxPal, active: Boolean, seed: Int) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (c.header.isNotBlank()) {
            FitText(c.header, Modifier.fillMaxWidth(), MaterialTheme.typography.headlineSmallEmphasized, maxLines = 3, color = pal.content)
        }
        c.items.forEachIndexed { i, e -> UnboxRankRow(i, e, c.numbered, pal, active, seed) }
    }
}

@Composable
private fun UnboxRankRow(i: Int, e: UnboxEntry, numbered: Boolean, pal: UnboxPal, active: Boolean, seed: Int) {
    val a by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(animMs(450), delayMillis = if (ThemeSettings.optimize) 0 else 70 * i, easing = FastOutSlowInEasing),
        label = "unboxRow",
    )
    Row(
        Modifier.fillMaxWidth().graphicsLayer { alpha = a * (1f - 0.1f * i).coerceAtLeast(0.55f); translationX = (1f - a) * 60f },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        e.image?.let { Cover(model = unboxImageUrl(it, 200), modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))) }
        Column(Modifier.weight(1f)) {
            M3Text(if (numbered) "${i + 1}. ${e.title}" else e.title, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Black, maxLines = 2, color = pal.content)
            e.subtitle?.let { M3Text(it, fontSize = 15.sp, maxLines = 1, color = pal.content.copy(alpha = 0.75f)) }
        }
    }
}

@Composable
private fun UnboxFlags(c: UnboxContent.Flags, pal: UnboxPal, seed: Int) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (c.header.isNotBlank()) {
            FitText(c.header, Modifier.fillMaxWidth(), MaterialTheme.typography.headlineSmallEmphasized, maxLines = 3, color = pal.content)
        }
        c.items.forEachIndexed { i, e ->
            val good = i == 0
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(32.dp), color = cs.surface, contentColor = cs.onSurface) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    e.image?.let { Cover(model = unboxImageUrl(it, 400), modifier = Modifier.size(96.dp).clip(unboxShape(seed + i))) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(shape = CircleShape, color = if (good) cs.tertiaryContainer else cs.errorContainer) {
                            M3Text(
                                e.title, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge,
                                color = if (good) cs.onTertiaryContainer else cs.onErrorContainer,
                            )
                        }
                        e.subtitle?.let { M3Text(it, style = MaterialTheme.typography.titleLargeEmphasized) }
                    }
                }
            }
        }
    }
}

@Composable
private fun UnboxEntity(c: UnboxContent.Entity, pal: UnboxPal, seed: Int) {
    FitText(c.title, Modifier.fillMaxWidth(), MaterialTheme.typography.headlineSmallEmphasized, maxLines = 5, color = pal.content, textAlign = TextAlign.Center)
    c.image?.let { Cover(model = unboxImageUrl(it, 800), modifier = Modifier.size(280.dp).clip(MaterialShapes.Cookie12Sided.adaptiveShape())) }
    c.name?.let {
        Surface(shape = CircleShape, color = pal.accent, contentColor = pal.onAccent) {
            M3Text(it, Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.headlineMediumEmphasized, maxLines = 2, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun UnboxCollage(c: UnboxContent.Collage, pal: UnboxPal, seed: Int) {
    if (c.images.isNotEmpty()) UnboxPhotos(c.images, pal.container, seed)
    c.lines.forEach { l ->
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = pal.content.copy(alpha = 0.08f)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                M3Text(l.title, style = MaterialTheme.typography.labelLarge, color = pal.content.copy(alpha = 0.75f))
                if (l.subtitle.isNotBlank()) M3Text(l.subtitle, style = MaterialTheme.typography.headlineSmallEmphasized, color = pal.content)
            }
        }
    }
}

// ---------- Текст с гиперссылками ----------

/**
 * Юридический текст слайдов приходит с HTML-разметкой (`<a href="…">правилами</a>`, `<br>`, `&nbsp;`): раньше он показывался
 * как есть, вместе с тегами. Здесь ссылки становятся настоящими нажимаемыми ссылками, остальные теги убираются.
 */
private fun unboxHtml(raw: String, linkColor: Color): AnnotatedString {
    val link = Regex("<a\\s[^>]*?href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</a>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    val tag = Regex("<[^>]+>")
    fun plain(s: String): String = s.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n").replace(tag, "")
        .replace("&nbsp;", "\u00A0").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    return buildAnnotatedString {
        var last = 0
        for (m in link.findAll(raw)) {
            append(plain(raw.substring(last, m.range.first)))
            withLink(LinkAnnotation.Url(m.groupValues[1], TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)))) {
                append(plain(m.groupValues[2]))
            }
            last = m.range.last + 1
        }
        append(plain(raw.substring(last)))
    }
}

// ---------- Кнопки под слайдом ----------

/** Слайд Люмена: Яндекс предлагает открыть поиск по ссылке, а у нас на нём включается «Моя волна». */
private fun unboxIsWave(slide: UnboxSlide): Boolean = slide.id.contains("lumen")

private fun unboxUrl(a: UnboxAction): String? {
    val u = a.url ?: return null
    return if (u.startsWith("http")) u else if (u.startsWith("/")) "https://music.yandex.ru$u" else null
}

@Composable
private fun UnboxActions(vm: AppViewModel, slide: UnboxSlide, first: Boolean) {
    val ctx = LocalContext.current
    val wave = unboxIsWave(slide)
    val canPlay = !wave && slide.tracks.isNotEmpty() && !slide.id.contains("intro")
    // На слайде Люмена у Яндекса кнопка ведёт по ссылке в поиск, у нас — запускает «Мою волну» (кнопка «Слушать» из итогов не нужна).
    val act = if (wave) null else slide.action
    if (!canPlay && !wave && act == null) {
        if (first) {
            Text(
                "Листайте или нажимайте по краям карточки", Modifier.fillMaxWidth().padding(vertical = 14.dp),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
        return
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (wave) {
            Button(onClick = { vm.startWave() }, modifier = Modifier.weight(1f).height(56.dp)) {
                Icon(painterResource(R.drawable.ms_graphic_eq), null); Spacer(Modifier.width(6.dp)); FitText("Включить волну")
            }
        }
        if (canPlay) {
            Button(onClick = { vm.play(slide.tracks, 0) }, modifier = Modifier.weight(1f).height(56.dp)) {
                Icon(painterResource(R.drawable.ms_play_arrow), null); Spacer(Modifier.width(6.dp)); FitText("Слушать")
            }
        }
        if (act != null) {
            val onClick: () -> Unit = {
                runCatching {
                    if (act.kind == UnboxActionKind.Share) {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, act.message ?: act.title)
                        ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } else {
                        unboxUrl(act)?.let { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                }
            }
            val icon = if (act.kind == UnboxActionKind.Share) R.drawable.ms_share else R.drawable.ms_open_in_new
            val content: @Composable () -> Unit = {
                Icon(painterResource(icon), null); Spacer(Modifier.width(6.dp)); FitText(act.title)
            }
            if (canPlay) {
                FilledTonalButton(onClick = onClick, modifier = Modifier.weight(1f).height(56.dp)) { content() }
            } else {
                Button(onClick = onClick, modifier = Modifier.weight(1f).height(56.dp)) { content() }
            }
        }
    }
}
