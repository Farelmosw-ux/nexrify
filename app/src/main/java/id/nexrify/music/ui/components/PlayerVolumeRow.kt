package id.nexrify.music.ui.components

import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Pengatur volume musik sistem (STREAM_MUSIC) di pemutar penuh.
 * Tipis saat diam; saat disentuh trek menebal dan bulatan muncul di bawah jari.
 * Ikut berubah bila volume diubah lewat tombol fisik HP.
 */
@Composable
fun PlayerVolumeRow(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val colors = NexrifyAppTheme.colors
    val haptic = LocalHapticFeedback.current
    val am = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVol = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var fraction by remember { mutableFloatStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol) }
    var pressing by remember { mutableStateOf(false) }

    // Sinkron dengan tombol volume fisik saat jari tidak menyentuh slider.
    LaunchedEffect(am) {
        while (true) {
            if (!pressing) fraction = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol
            delay(300)
        }
    }

    val thickness by animateDpAsState(
        targetValue = if (pressing) 12.dp else 6.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "volThickness"
    )
    val thumbAlpha by animateFloatAsState(if (pressing) 1f else 0f, tween(120), label = "volThumbAlpha")
    val thumbScale by animateFloatAsState(
        targetValue = if (pressing) 1f else 0.4f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "volThumbScale"
    )

    val active = colors.textPrimary
    val inactive = colors.textPrimary.copy(alpha = 0.22f)
    val thumb = colors.textPrimary

    Row(
        modifier = modifier.fillMaxWidth().height(36.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(NexIcons.VolumeDown, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .semantics {
                    contentDescription = "Volume"
                    stateDescription = "${(fraction * 100f).roundToInt()}%"
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var lastStep = -1
                        fun setFromX(x: Float) {
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val f = (x / w).coerceIn(0f, 1f)
                            fraction = f
                            val step = (f * maxVol).roundToInt().coerceIn(0, maxVol)
                            if (step != lastStep) {
                                lastStep = step
                                am.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                        pressing = true
                        setFromX(down.position.x)
                        var tracking = true
                        while (tracking) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id }
                            if (ch == null || !ch.pressed) {
                                tracking = false
                            } else {
                                setFromX(ch.position.x)
                                ch.consume()
                            }
                        }
                        pressing = false
                    }
                }
                .drawBehind {
                    val h = thickness.toPx()
                    val r = h / 2f
                    val cy = size.height / 2f
                    drawRoundRect(inactive, Offset(0f, cy - r), Size(size.width, h), CornerRadius(r, r))
                    val fw = (size.width * fraction).coerceAtLeast(h)
                    drawRoundRect(active, Offset(0f, cy - r), Size(fw.coerceAtMost(size.width), h), CornerRadius(r, r))
                    if (thumbAlpha > 0.01f) {
                        val tr = 9.dp.toPx() * thumbScale
                        drawCircle(
                            color = thumb.copy(alpha = thumbAlpha * 0.92f),
                            radius = tr,
                            center = Offset((size.width * fraction).coerceIn(r, size.width - r), cy)
                        )
                    }
                }
        )
        Spacer(Modifier.width(10.dp))
        Icon(NexIcons.VolumeUp, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
    }
}
