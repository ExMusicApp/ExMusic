@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.ymusic.m3e.ui

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.ymusic.m3e.R
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import androidx.compose.material3.Text as M3Text

private const val NEWS_PREFS = "news"
/** Ключ сменён (_v2): новость покажется ещё один раз даже тем, кто уже её видел. Для следующего повтора достаточно поднять версию. */
private const val NEWS_UNBOXING_KEY = "unboxing2026_seen_v2"

/** Длительность вступительной анимации; крестик появляется через секунду после её конца. */
private const val NEWS_ANIM_MS = 900
private const val NEWS_CLOSE_DELAY_MS = 1000L

/** «Перелёт» с лёгким отскоком в конце (easeOutBack): элементы выпрыгивают, а не просто появляются. */
private val NewsBack = Easing { x ->
    val s = 1.70158f
    val t = x - 1f
    t * t * ((s + 1f) * t + s) + 1f
}

private fun newsSeg(p: Float, from: Float, to: Float): Float = ((p - from) / (to - from)).coerceIn(0f, 1f)

/** Появление элемента на отрезке [from, to] общей анимации: прозрачность, отскок масштаба и подъём снизу на [rise] px. */
private fun Modifier.newsPop(p: Animatable<Float, AnimationVector1D>, from: Float, to: Float, rise: Float = 0f, scale0: Float = 0.6f): Modifier =
    graphicsLayer {
        val t = newsSeg(p.value, from, to)
        val e = NewsBack.transform(t)
        alpha = (t * 1.8f).coerceIn(0f, 1f)
        scaleX = scale0 + (1f - scale0) * e
        scaleY = scale0 + (1f - scale0) * e
        translationY = rise * (1f - e)
    }

private class NewsFlake(val x: Float, val y: Float, val r: Float, val speed: Int, val phase: Float, val alpha: Float)

/** Падающий снег. Скорости целые, поэтому цикл анимации бесшовный. При включённой «Оптимизации» снег не движется. */
@Composable
private fun NewsSnow(color: Color, modifier: Modifier = Modifier) {
    val flakes = remember {
        List(34) {
            NewsFlake(
                x = Random.nextFloat(), y = Random.nextFloat(), r = 1.5f + Random.nextFloat() * 3.5f,
                speed = 1 + Random.nextInt(3), phase = Random.nextFloat() * 6.28f, alpha = 0.35f + Random.nextFloat() * 0.5f,
            )
        }
    }
    val p: Float = if (ThemeSettings.optimize) 0f else {
        val t = rememberInfiniteTransition(label = "snow")
        val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(22000, easing = LinearEasing)), label = "snowP")
        v
    }
    Canvas(modifier) {
        flakes.forEach { f ->
            val y = ((f.y + p * f.speed) % 1f) * size.height
            val x = (f.x + sin(p * f.speed * 2f * PI.toFloat() + f.phase) * 0.02f) * size.width
            drawCircle(color.copy(alpha = f.alpha), f.r.dp.toPx(), Offset(x, y))
        }
    }
}

/**
 * Новость о выходе «Распаковки 2026» на весь экран, в новогоднем настроении. Показывается один раз на устройство:
 * при первом входе в аккаунт Яндекса или после обновления у уже вошедших. Крестик появляется через секунду после анимации.
 * [onOpen] вызывается по кнопке: нужно перейти на главную и открыть «Распаковку».
 */
@Composable
internal fun UnboxingNews(onOpen: () -> Unit, force: Boolean = false, onClose: () -> Unit = {}) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences(NEWS_PREFS, Context.MODE_PRIVATE) }
    // rememberSaveable: поворот экрана или перезапуск процесса не должны ни прятать новость, ни показывать её второй раз.
    var show by rememberSaveable { mutableStateOf(force || !prefs.getBoolean(NEWS_UNBOXING_KEY, false)) }
    if (!show) return
    // Отмечаем показ сразу: даже если приложение закроют, не дойдя до кнопки, новость больше не появится.
    LaunchedEffect(Unit) { if (!force) prefs.edit().putBoolean(NEWS_UNBOXING_KEY, true).apply() }
    val close = { show = false; onClose() }

    val p = remember { Animatable(0f) }
    var closeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (ThemeSettings.optimize) p.snapTo(1f) else p.animateTo(1f, tween(NEWS_ANIM_MS, easing = LinearEasing))
        delay(NEWS_CLOSE_DELAY_MS)
        closeVisible = true
    }
    // Вибрация под анимацию: щелчки совпадают с появлением ёлки, плашки, заголовка, текста и кнопки (доли общей анимации
    // 0, .25, .3, .45, .6, 1). Haptics сам молчит, если вибрация выключена в настройках; при «Оптимизации» анимации нет — нет и вибро.
    LaunchedEffect(Unit) {
        if (ThemeSettings.optimize) return@LaunchedEffect
        Haptics.heavy()
        delay((NEWS_ANIM_MS * 0.25f).toLong()); Haptics.tick()
        delay((NEWS_ANIM_MS * 0.05f).toLong()); Haptics.tick()
        delay((NEWS_ANIM_MS * 0.15f).toLong()); Haptics.tick()
        delay((NEWS_ANIM_MS * 0.15f).toLong()); Haptics.click()
        delay((NEWS_ANIM_MS * 0.40f).toLong()); Haptics.heavy()
    }
    val closeAlpha by animateFloatAsState(if (closeVisible) 1f else 0f, tween(300), label = "newsClose")

    Dialog(
        onDismissRequest = { if (closeVisible) close() },
        properties = DialogProperties(
            dismissOnBackPress = closeVisible, dismissOnClickOutside = false,
            usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
        ),
    ) {
        val c = MaterialTheme.colorScheme
        val spin by unboxSpin(26000)
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.primaryContainer, c.secondaryContainer, c.tertiaryContainer))),
        ) {
            NewsSnow(c.onPrimaryContainer, Modifier.fillMaxSize())
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
                val h = maxHeight
                val hero: Dp = (h * 0.3f).coerceIn(120.dp, 240.dp)
                Column(
                    Modifier.verticalScroll(rememberScrollState()).fillMaxWidth().heightIn(min = h).padding(horizontal = 28.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Ёлка на вращающейся «звезде»; вокруг — снежинка, подарок и звёздочка.
                    Box(Modifier.size(hero + 48.dp).newsPop(p, 0f, 0.55f, rise = 80f, scale0 = 0.3f), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.size(hero).graphicsLayer { rotationZ = spin }
                                .clip(MaterialShapes.SoftBurst.toShape()).background(c.primary),
                        )
                        Icon(painterResource(R.drawable.ms_park), null, Modifier.size(hero * 0.62f), tint = c.onPrimary)
                        M3Text("❄\uFE0F", Modifier.align(Alignment.TopStart).newsPop(p, 0.15f, 0.55f), fontSize = 30.sp)
                        M3Text("\uD83C\uDF81", Modifier.align(Alignment.BottomEnd).newsPop(p, 0.25f, 0.65f), fontSize = 34.sp)
                        M3Text("⭐", Modifier.align(Alignment.TopEnd).offset(y = 6.dp).newsPop(p, 0.35f, 0.75f), fontSize = 28.sp)
                    }
                    Spacer(Modifier.height(20.dp))
                    Surface(Modifier.newsPop(p, 0.25f, 0.6f, rise = 30f), shape = CircleShape, color = c.primary, contentColor = c.onPrimary) {
                        M3Text("НОВОЕ В ПРИЛОЖЕНИИ", Modifier.padding(horizontal = 14.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.height(14.dp))
                    M3Text(
                        "Распаковка 2026", Modifier.fillMaxWidth().newsPop(p, 0.3f, 0.7f, rise = 60f, scale0 = 0.85f),
                        style = MaterialTheme.typography.displayMediumEmphasized, color = c.onPrimaryContainer, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(12.dp))
                    M3Text(
                        "Итоги вашего музыкального года уже здесь: любимые артисты, треки и сколько минут вы провели с музыкой. " +
                            "Загляните и встречайте Новый год под свой саундтрек! ✨",
                        Modifier.fillMaxWidth().newsPop(p, 0.45f, 0.85f, rise = 40f, scale0 = 0.95f),
                        style = MaterialTheme.typography.bodyLarge, color = c.onPrimaryContainer.copy(alpha = 0.9f), textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(28.dp))
                    Button(
                        onClick = { close(); onOpen() },
                        modifier = Modifier.fillMaxWidth().height(64.dp).newsPop(p, 0.6f, 1f, rise = 50f, scale0 = 0.7f),
                    ) {
                        Icon(painterResource(R.drawable.ms_leaderboard), null)
                        Spacer(Modifier.width(10.dp))
                        FitText("Открыть распаковку", style = MaterialTheme.typography.titleMedium)
                    }
                }
                IconButton(
                    onClick = { close() },
                    enabled = closeVisible,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).graphicsLayer { alpha = closeAlpha },
                ) {
                    Icon(painterResource(R.drawable.ms_close), contentDescription = "Закрыть", tint = c.onPrimaryContainer)
                }
            }
        }
    }
}
