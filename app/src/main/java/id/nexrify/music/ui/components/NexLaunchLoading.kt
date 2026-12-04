package id.nexrify.music.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.nexrify.music.i18n.S
import id.nexrify.music.ui.theme.FredokaFontFamily
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import kotlinx.coroutines.delay

/**
 * Satu-satunya layar loading saat aplikasi dibuka (tanpa spinner):
 * "Nexrify" diketik huruf demi huruf (N, e, x, r, i, f, y), lalu kata penuhnya memantul muncul;
 * di bawahnya garis progres panjang dengan persen total di sebelah kanannya.
 */
@Composable
fun NexLaunchLoading(progress: Float, modifier: Modifier = Modifier) {
    val colors = NexrifyAppTheme.colors
    val word = "Nexrify"
    var shown by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(160)
        for (i in 1..word.length) {
            shown = i
            delay(120)
        }
        delay(80)
        done = true
    }

    // Setelah selesai diketik: kata penuh memantul (spring) lalu bernapas pelan selama loading.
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
    val percent = (clamped * 100f).toInt()

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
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
        // Garis progres panjang + persen di sebelahnya
        Row(
            modifier = Modifier.width(270.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LinearProgressIndicator(
                progress = { clamped },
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
