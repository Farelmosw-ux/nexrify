package id.nexrify.music.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.nexrify.music.ui.theme.GlassTokens
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

data class NavTabItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val badge: Boolean = false
)

/** Zoom item yang sedang disentuh/ditahan jari. */
private const val LENS_ITEM_ZOOM = 1.18f
private const val PRESS_ITEM_SCALE = 0.94f
private const val LONG_PRESS_MS = 160L

/**
 * Floating bottom navigation berbahan Liquid Glass.
 *
 * Gesture (semua berbasis POSISI X JARI di dalam bar, jadi arah tidak mungkin terbalik):
 *  - Tap: pilih item yang disentuh.
 *  - Tahan / geser: lensa kaca membesar dan mengikuti jari; item di bawah jari ikut zoom.
 *    Saat jari dilepas, item yang berada tepat di bawah jari menjadi pilihan.
 *  - Flick pendek di dalam satu item: swipe KIRI = item sebelumnya (kiri), swipe KANAN = item berikutnya (kanan).
 */
@Composable
fun NexFloatingNavBar(
    items: List<NavTabItem>,
    currentRoute: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSwipe: ((Int) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val itemsState = rememberUpdatedState(items)
    val onNavigateState = rememberUpdatedState(onNavigate)
    val onSwipeState = rememberUpdatedState(onSwipe)

    // Posisi item (x di root layar, lebar) dan posisi bar di root layar -> koordinat relatif bar.
    val itemRoot = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    var barRootX by remember { mutableFloatStateOf(0f) }
    var lensActive by remember { mutableStateOf(false) }
    var pressedIdx by remember { mutableIntStateOf(-1) }
    var fingerX by remember { mutableFloatStateOf(0f) }
    var barWidthPx by remember { mutableFloatStateOf(0f) }

    fun leftOf(i: Int): Float? = itemRoot[i]?.let { it.first - barRootX }
    fun centerOf(i: Int): Float? = itemRoot[i]?.let { it.first - barRootX + it.second / 2f }
    /** Item yang pusatnya paling dekat dengan x jari (x relatif ke bar, kiri = 0). */
    fun indexAt(x: Float): Int {
        var best = -1
        var bestDist = Float.MAX_VALUE
        for (i in itemsState.value.indices) {
            val c = centerOf(i) ?: continue
            val d = abs(c - x)
            if (d < bestDist) { bestDist = d; best = i }
        }
        return best
    }

    val selectedIdx = items.indexOfFirst { it.route == currentRoute }.let { if (it < 0) 0 else it }
    val hoverIdx = if (lensActive) indexAt(fingerX) else -1

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .nexGlass(CircleShape, GlassLevel.Thick, floating = true, backdropBlur = true, material = true)
                .glassTouchLight()
                .onGloballyPositioned { barRootX = it.positionInRoot().x; barWidthPx = it.size.width.toFloat() }
                .pointerInput(Unit) {
                    val slop = viewConfiguration.touchSlop
                    val flickPx = 56.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startX = down.position.x
                        val startIdx = indexAt(startX)
                        var lastX = startX
                        fingerX = startX
                        pressedIdx = startIdx

                        // Fase 1: ketuk cepat (0), geser (1), batal (2), atau tahan lama (null = timeout).
                        val phase: Int? = withTimeoutOrNull(LONG_PRESS_MS) {
                            var r = -1
                            while (r < 0) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id }
                                if (ch == null) { r = 2 } else {
                                    lastX = ch.position.x
                                    if (!ch.pressed) r = 0
                                    else if (abs(lastX - startX) > slop) r = 1
                                }
                            }
                            r
                        }

                        if (phase == 2) { pressedIdx = -1; return@awaitEachGesture }
                        if (phase == 0) {
                            // Ketukan biasa: pilih item yang disentuh.
                            pressedIdx = -1
                            val target = indexAt(lastX)
                            if (target >= 0) onNavigateState.value(itemsState.value[target].route)
                            return@awaitEachGesture
                        }

                        // Fase 2: lensa aktif, mengikuti jari sampai dilepas.
                        lensActive = true
                        fingerX = lastX
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        var lastHover = indexAt(lastX)
                        var cancelled = false
                        var ended = false
                        while (!ended) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id }
                            if (ch == null) { cancelled = true; break }
                            lastX = ch.position.x
                            fingerX = lastX
                            ch.consume()
                            val h = indexAt(lastX)
                            if (h != lastHover) {
                                lastHover = h
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            if (!ch.pressed) ended = true
                        }
                        lensActive = false
                        pressedIdx = -1
                        if (cancelled) return@awaitEachGesture

                        // Jari dilepas: item TEPAT di bawah jari yang terpilih.
                        val target = indexAt(lastX)
                        val moved = lastX - startX
                        val swipe = onSwipeState.value
                        if (target == startIdx && abs(moved) > flickPx && swipe != null) {
                            // Flick pendek dalam satu item: kiri (negatif) = -1 (ke kiri), kanan = +1 (ke kanan).
                            swipe(if (moved < 0f) -1 else 1)
                        } else if (target >= 0) {
                            onNavigateState.value(itemsState.value[target].route)
                        }
                    }
                }
        ) {
            val selLeft = leftOf(selectedIdx)
            val selWidth = itemRoot[selectedIdx]?.second
            if (selLeft != null && selWidth != null) {
                GlassLens(
                    active = lensActive,
                    fingerX = fingerX,
                    restCenter = selLeft + selWidth / 2f,
                    restWidth = selWidth,
                    barWidth = barWidthPx
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(66.dp)
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, item ->
                    val isSelected = currentRoute == item.route
                    val isHover = hoverIdx == index
                    val isPressedItem = pressedIdx == index && !lensActive

                    val scale by animateFloatAsState(
                        targetValue = when {
                            isHover -> LENS_ITEM_ZOOM
                            isPressedItem -> PRESS_ITEM_SCALE
                            else -> 1f
                        },
                        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
                        label = "navItemScale"
                    )
                    val pillWidth by animateDpAsState(
                        targetValue = if (isSelected) 104.dp else 50.dp,
                        animationSpec = spring(dampingRatio = 0.8f, stiffness = 520f),
                        label = "navPillWidth"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected || isHover) GlassTokens.Primary else GlassTokens.Secondary,
                        label = "navContentColor"
                    )

                    Box(
                        modifier = Modifier
                            .onGloballyPositioned { c ->
                                itemRoot[index] = c.positionInRoot().x to c.size.width.toFloat()
                            }
                            .graphicsLayer { scaleX = scale; scaleY = scale }
                            .height(50.dp)
                            .width(pillWidth)
                            .clip(CircleShape)
                            .semantics {
                                role = Role.Tab
                                this.selected = isSelected
                                onClick(label = item.label) { onNavigate(item.route); true }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (item.badge && !isSelected) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 9.dp, end = 12.dp)
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(GlassTokens.Primary)
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = item.label,
                                tint = contentColor,
                                modifier = Modifier.size(21.dp)
                            )
                            if (isSelected) {
                                Spacer(modifier = Modifier.width(7.dp))
                                Text(
                                    text = item.label,
                                    color = contentColor,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Indikator aktif sekaligus Glass Lens. Satu elemen saja:
 *  - diam: duduk di item terpilih (pill kaca) dan berpindah dengan spring saat item berganti;
 *  - ditahan: membesar (zoom) dan pusatnya mengikuti x jari dengan spring cepat;
 *  - dilepas: spring kembali/menetap di item yang terpilih.
 * Kilau (refraksi) di dalam lensa bergeser tipis mengikuti jari.
 */
@Composable
private fun BoxScope.GlassLens(
    active: Boolean,
    fingerX: Float,
    restCenter: Float,
    restWidth: Float,
    barWidth: Float
) {
    val density = LocalDensity.current
    val lensWidthPx = with(density) { 88.dp.toPx() }

    // Lensa (setelah zoom) tidak boleh keluar dari tepi bar.
    val half = lensWidthPx * 1.12f / 2f + with(density) { 3.dp.toPx() }
    val followX = if (barWidth > half * 2f) fingerX.coerceIn(half, barWidth - half) else fingerX
    val center by animateFloatAsState(
        targetValue = if (active) followX else restCenter,
        animationSpec = if (active) spring(dampingRatio = 0.9f, stiffness = 900f)
        else spring(dampingRatio = 0.74f, stiffness = 420f),
        label = "lensCenter"
    )
    val width by animateFloatAsState(
        targetValue = if (active) lensWidthPx else restWidth,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "lensWidth"
    )
    val amount by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "lensAmount"
    )

    Box(
        modifier = Modifier
            .graphicsLayer {
                translationX = center - width / 2f
                val s = 1f + 0.12f * amount
                scaleX = s
                scaleY = s
            }
            .align(Alignment.CenterStart)
            .width(with(density) { width.toDp() })
            .height(50.dp)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.20f + 0.10f * amount),
                        Color.White.copy(alpha = 0.10f + 0.06f * amount)
                    )
                )
            )
            .border(
                0.75.dp,
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.34f + 0.26f * amount),
                        Color.White.copy(alpha = 0.10f + 0.06f * amount)
                    )
                ),
                CircleShape
            )
            .drawWithContent {
                drawContent()
                // Refraksi halus: kilau bergeser sedikit berlawanan dengan arah geser lensa.
                val shift = ((followX - center) * 0.35f).coerceIn(-size.width * 0.3f, size.width * 0.3f)
                val a = 0.16f * amount
                if (a > 0.005f) {
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = a), Color.Transparent),
                            center = Offset(size.width / 2f + shift, size.height * 0.28f),
                            radius = size.width * 0.62f
                        )
                    )
                }
            }
    )
}
