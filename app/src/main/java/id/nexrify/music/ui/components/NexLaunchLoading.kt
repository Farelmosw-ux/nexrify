package id.nexrify.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.nexrify.music.i18n.S
import id.nexrify.music.ui.theme.FredokaFontFamily
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Lama minimum layar loading (ms) supaya seluruh animasi pembuka selesai sebelum layar hilang. */
const val LAUNCH_MIN_MS = 6800L

/**
 * Logo Nexrify dalam dua tahap: [draw] 0..1 = garis tepi N "dicoret" kontur demi kontur,
 * [fill] 0..1 = bagian dalam terisi penuh (garis tepi memudar). Hasil akhirnya sama dengan logo resmi.
 */
@Composable
private fun NexLogoMark(draw: Float, fill: Float, color: Color, modifier: Modifier = Modifier) {
    val parts = remember { LOGO_PARTS.map { PathParser().parsePathString(it).toPath() } }
    val full = remember { Path().apply { fillType = PathFillType.EvenOdd; parts.forEach { addPath(it) } } }
    val measures = remember { parts.map { p -> PathMeasure().also { it.setPath(p, false) } } }
    val seg = remember { Path() }
    Canvas(modifier) {
        val s = minOf(size.width / LOGO_W, size.height / LOGO_H)
        val ox = (size.width - LOGO_W * s) / 2f
        val oy = (size.height - LOGO_H * s) / 2f
        withTransform({ translate(ox, oy); scale(s, s, Offset.Zero) }) {
            if (fill < 1f) {
                val a = 1f - fill
                for (i in parts.indices) {
                    val p = ((draw - i * 0.07f) / 0.58f).coerceIn(0f, 1f)
                    if (p > 0f) {
                        seg.rewind()
                        val m = measures[i]
                        m.getSegment(0f, m.length * p, seg, true)
                        drawPath(seg, color.copy(alpha = a), style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
            if (fill > 0f) drawPath(full, color.copy(alpha = fill))
        }
    }
}

/**
 * Satu-satunya layar loading saat aplikasi dibuka:
 * 1) logo N dicoret dulu (garis tepi) lalu terisi, 2) "Nexrify" diketik pelan N-e-x-r-i-f-y,
 * 3) jeda, 4) garis progres + persen muncul dan terisi halus.
 */
@Composable
fun NexLaunchLoading(progress: Float, modifier: Modifier = Modifier) {
    val colors = NexrifyAppTheme.colors
    val word = "Nexrify"
    var shown by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf(false) }
    var showBar by remember { mutableStateOf(false) }
    val draw = remember { Animatable(0f) }
    val fill = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        delay(150)
        launch { draw.animateTo(1f, tween(1700, easing = CubicBezierEasing(0.6f, 0f, 0.3f, 1f))) }
        delay(1700)
        fill.animateTo(1f, tween(800))
        delay(150)
        for (i in 1..word.length) {
            shown = i
            delay(280)
        }
        delay(120)
        done = true
        delay(550)
        showBar = true
    }

    val pop by animateFloatAsState(
        targetValue = if (done) 1f else 0.94f,
        animationSpec = spring(dampingRatio = 0.32f, stiffness = Spring.StiffnessLow),
        label = "launchWordPop"
    )
    val breathe by rememberInfiniteTransition(label = "launchBreathe").animateFloat(
        initialValue = 0.80f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Reverse),
        label = "launchBreatheAlpha"
    )
    val subtitleAlpha by animateFloatAsState(if (done) 1f else 0f, tween(420), label = "launchSubtitle")

    val clamped = progress.coerceIn(0f, 1f)
    val shownProgress = remember { Animatable(0f) }
    LaunchedEffect(showBar, clamped) {
        if (showBar) shownProgress.animateTo(clamped, tween(900, easing = FastOutSlowInEasing))
    }
    val barAlpha by animateFloatAsState(if (showBar) 1f else 0f, tween(450), label = "launchBarAlpha")
    val barLift by animateFloatAsState(if (showBar) 0f else 16f, tween(450, easing = FastOutSlowInEasing), label = "launchBarLift")
    val percent = (shownProgress.value.coerceIn(0f, 1f) * 100f).toInt()

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        NexLogoMark(
            draw = draw.value,
            fill = fill.value,
            color = colors.textPrimary,
            modifier = Modifier
                .size(width = 128.dp, height = 125.dp)
                .graphicsLayer { alpha = if (done) breathe else 1f }
        )
        Spacer(Modifier.height(14.dp))
        // Semua huruf dirender sejak awal (yang belum muncul transparan) supaya posisi kata tidak bergeser saat mengetik.
        Row(
            modifier = Modifier.graphicsLayer {
                scaleX = pop
                scaleY = pop
                alpha = if (done) breathe else 1f
            }
        ) {
            word.forEachIndexed { index, ch ->
                val visible = index < shown
                val letterAlpha by animateFloatAsState(if (visible) 1f else 0f, tween(140), label = "letterAlpha$index")
                val letterScale by animateFloatAsState(
                    targetValue = if (visible) 1f else 0.4f,
                    animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
                    label = "letterScale$index"
                )
                val letterLift by animateFloatAsState(
                    targetValue = if (visible) 0f else 14f,
                    animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
                    label = "letterLift$index"
                )
                Text(
                    text = ch.toString(),
                    color = colors.textPrimary,
                    fontFamily = FredokaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 42.sp,
                    modifier = Modifier.graphicsLayer {
                        alpha = letterAlpha
                        scaleX = letterScale
                        scaleY = letterScale
                        translationY = letterLift
                    }
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = S.loadingSub,
            color = colors.textMuted,
            style = Typography.bodyMedium,
            modifier = Modifier.graphicsLayer { alpha = subtitleAlpha }
        )
        Spacer(Modifier.height(34.dp))
        Row(
            modifier = Modifier.width(270.dp).graphicsLayer { alpha = barAlpha; translationY = barLift },
            verticalAlignment = Alignment.CenterVertically
        ) {
            LinearProgressIndicator(
                progress = { shownProgress.value.coerceIn(0f, 1f) },
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = colors.accent,
                trackColor = colors.textPrimary.copy(alpha = 0.10f)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "$percent%",
                color = colors.textPrimary,
                style = Typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.End,
                modifier = Modifier.width(42.dp)
            )
        }
    }
}
