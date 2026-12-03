package id.nexrify.music.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.LocalThemeStyle
import id.nexrify.music.data.settings.ThemeStyle

/**
 * Nexrify Liquid Glass.
 *
 * Material kaca dibuat dari lapisan gradien, bukan dari blur per komponen, supaya ringan di HP kelas menengah
 * dan bawah (tanpa RenderEffect, tanpa offscreen buffer). Tiap panel punya:
 *  1. dasar translusen yang sedikit lebih gelap di bawah (kesan tebal),
 *  2. wash warna aksen dari sudut kiri atas (pantulan lingkungan),
 *  3. kilau spekular tipis di bagian atas,
 *  4. garis tepi tipis dengan gradasi terang ke redup,
 *  5. bayangan lembut untuk komponen yang melayang.
 * Latar yang "dibiaskan" kaca datang dari [NexAmbientBackdrop].
 */
enum class GlassLevel(val dark: Float, val light: Float) {
    /** Kartu info ringan di atas konten. */
    Thin(0.40f, 0.58f),
    /** Kartu dan kontrol biasa. */
    Regular(0.58f, 0.74f),
    /** Navigasi, mini player, dialog, sheet: harus terbaca di atas apa pun. */
    Thick(0.82f, 0.90f)
}

fun Modifier.nexGlass(
    shape: Shape = RoundedCornerShape(24.dp),
    level: GlassLevel = GlassLevel.Regular,
    tint: Color = Color.Unspecified,
    floating: Boolean = false,
    backdropBlur: Boolean = false
): Modifier = composed {
    val colors = NexrifyAppTheme.colors
    val dark = colors.isDark
    val hazeState = LocalHazeState.current
    val blurOn = backdropBlur && hazeState != null && glassBlurSupported

    // Gaya NORMAL (tampilan asli ori): permukaan datar tanpa kilau, tepi 1dp polos.
    if (LocalThemeStyle.current == ThemeStyle.NORMAL) {
        val flat = if (level == GlassLevel.Thick) colors.surface else colors.card
        return@composed this
            .then(
                if (floating) Modifier.shadow(
                    elevation = 12.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = if (dark) 0.5f else 0.10f),
                    spotColor = Color.Black.copy(alpha = if (dark) 0.6f else 0.14f)
                ) else Modifier
            )
            .clip(shape)
            .background(flat)
            .border(1.dp, colors.border, shape)
    }

    val base = if (dark) Color(0xFF131827) else Color(0xFFFFFFFF)
    // Dengan blur nyata, dasar boleh jauh lebih transparan: yang terlihat adalah latar yang diburamkan.
    val a = (if (dark) level.dark else level.light) * (if (blurOn) 0.5f else 1f)
    val wash = if (tint == Color.Unspecified) colors.accent else tint

    val borderBrush = if (dark) {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.06f), wash.copy(alpha = 0.20f)))
    } else {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.95f), Color.Black.copy(alpha = 0.06f), wash.copy(alpha = 0.22f)))
    }

    this
        .then(
            if (floating) Modifier.shadow(
                elevation = 20.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = if (dark) 0.55f else 0.16f),
                spotColor = Color.Black.copy(alpha = if (dark) 0.65f else 0.22f)
            ) else Modifier
        )
        .clip(shape)
        .then(
            if (blurOn && hazeState != null) Modifier.glassBlurBehind(hazeState, shape, base.copy(alpha = if (dark) 0.28f else 0.34f))
            else Modifier
        )
        .background(
            Brush.verticalGradient(
                listOf(
                    base.copy(alpha = (a + 0.06f).coerceAtMost(0.97f)),
                    base.copy(alpha = (a - 0.08f).coerceAtLeast(0.2f))
                )
            )
        )
        .drawWithContent {
            // Wash warna dari sudut kiri atas.
            drawRect(
                Brush.radialGradient(
                    colors = listOf(wash.copy(alpha = if (dark) 0.16f else 0.12f), Color.Transparent),
                    center = Offset(size.width * 0.12f, 0f),
                    radius = size.maxDimension * 0.85f
                )
            )
            // Kilau spekular tipis di bagian atas.
            drawRect(
                Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = if (dark) 0.10f else 0.55f), Color.Transparent),
                    startY = 0f,
                    endY = size.height * 0.46f
                )
            )
            drawContent()
        }
        .border(0.75.dp, borderBrush, shape)
}

/**
 * Cahaya dinamis: kilau lembut yang mengikuti jari saat kaca disentuh. Hanya mengamati sentuhan,
 * tidak menyerap event, jadi tidak mengganggu klik dan scroll.
 */
fun Modifier.glassTouchLight(): Modifier = composed {
    if (LocalThemeStyle.current == ThemeStyle.NORMAL) return@composed this
    var pressed by remember { mutableStateOf(false) }
    var point by remember { mutableStateOf(Offset.Zero) }
    val strength by animateFloatAsState(if (pressed) 1f else 0f, tween(240), label = "glassTouch")
    val accent = NexrifyAppTheme.colors.accent
    this
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val down = event.changes.firstOrNull { it.pressed }
                    if (down != null) {
                        point = down.position
                        pressed = true
                    } else {
                        pressed = false
                    }
                }
            }
        }
        .drawWithContent {
            drawContent()
            if (strength > 0.01f) {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.18f * strength),
                            accent.copy(alpha = 0.07f * strength),
                            Color.Transparent
                        ),
                        center = point,
                        radius = size.minDimension.coerceAtLeast(120f) * 0.9f
                    )
                )
            }
        }
}

/** Latar ambient di bawah semua layar: gradien radial lembut yang jadi "apa yang dibiaskan" oleh kaca. Tanpa animasi dan tanpa blur. */
@Composable
fun NexAmbientBackdrop(modifier: Modifier = Modifier) {
    val colors = NexrifyAppTheme.colors
    val dark = colors.isDark
    val isNormal = LocalThemeStyle.current == ThemeStyle.NORMAL
    Canvas(modifier.fillMaxSize()) {
        drawAmbient(colors.background, dark, isNormal)
    }
}

/** Versi modifier dari [NexAmbientBackdrop], supaya latar ikut terekam sebagai sumber blur. */
fun Modifier.nexAmbientBackdrop(): Modifier = composed {
    val colors = NexrifyAppTheme.colors
    val dark = colors.isDark
    val isNormal = LocalThemeStyle.current == ThemeStyle.NORMAL
    this.drawBehind { drawAmbient(colors.background, dark, isNormal) }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAmbient(background: Color, dark: Boolean, isNormal: Boolean) {
    run {
        drawRect(background)
        if (isNormal) return
        val w = size.width
        val h = size.height
        val r = size.maxDimension
        fun blob(color: Color, x: Float, y: Float, radius: Float, alpha: Float) {
            drawRect(
                Brush.radialGradient(
                    colors = listOf(color.copy(alpha = alpha), Color.Transparent),
                    center = Offset(x, y),
                    radius = radius
                )
            )
        }
        if (dark) {
            blob(Color(0xFF5B6CFF), w * 0.95f, h * 0.02f, r * 0.62f, 0.26f)
            blob(Color(0xFF22D3EE), w * 0.02f, h * 0.38f, r * 0.50f, 0.12f)
            blob(Color(0xFFB46BFF), w * 0.85f, h * 0.88f, r * 0.55f, 0.13f)
        } else {
            blob(Color(0xFF7C8CFF), w * 0.95f, h * 0.02f, r * 0.62f, 0.20f)
            blob(Color(0xFF38BDF8), w * 0.02f, h * 0.38f, r * 0.50f, 0.14f)
            blob(Color(0xFFC084FC), w * 0.85f, h * 0.88f, r * 0.55f, 0.12f)
        }
    }
}

/** Panel kaca umum. Pengganti lama dari GlassSurface; nama dipertahankan supaya semua pemakai tetap jalan. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    radius: Dp = 22.dp,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier.nexGlass(RoundedCornerShape(radius), GlassLevel.Regular), content = content)
}

@Composable
fun GlassDropdownContainer(
    modifier: Modifier = Modifier,
    radius: Dp = 22.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.nexGlass(RoundedCornerShape(radius), GlassLevel.Thick, floating = true),
        content = content
    )
}

/** Kartu kaca untuk modifier chain. [isActive] memberi wash aksen yang lebih kuat. */
fun Modifier.nexGlassCard(
    cornerRadius: Dp = 22.dp,
    isActive: Boolean = false,
    alpha: Float = 0.78f
): Modifier = composed {
    val level = when {
        alpha >= 0.85f -> GlassLevel.Thick
        alpha >= 0.6f -> GlassLevel.Regular
        else -> GlassLevel.Thin
    }
    this.nexGlass(
        shape = RoundedCornerShape(cornerRadius),
        level = level,
        tint = if (isActive) NexrifyAppTheme.colors.accent else Color.Unspecified
    )
}

/** Tombol ikon bulat dari kaca (kontrol pemutar, aksi melayang). */
@Composable
fun NexGlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    active: Boolean = false
) {
    val colors = NexrifyAppTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .nexGlass(CircleShape, GlassLevel.Regular, tint = if (active) colors.accent else Color.Unspecified)
            .glassTouchLight()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, tint = if (active) colors.accent else colors.textPrimary, modifier = Modifier.size(iconSize))
    }
}

/** Tombol utama berisi teks: kaca berwarna aksen, teks tetap kontras. */
@Composable
fun NexGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    height: Dp = 50.dp
) {
    val colors = NexrifyAppTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .then(
                if (primary) Modifier.background(Brush.linearGradient(listOf(colors.accent, colors.accentAlt)))
                else Modifier.nexGlass(shape, GlassLevel.Regular)
            )
            .glassTouchLight()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = if (primary) colors.background else colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * Menu titik tiga tanpa Surface bawaan Material (yang bikin kotak abu dan bayangan di belakang kartu kaca).
 * Dipasang di dalam Box anchor, muncul di bawah ikon, rata kanan.
 */
@Composable
fun NexTransparentDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    if (!expanded) return
    val density = LocalDensity.current
    val offset = with(density) { IntOffset(0, 44.dp.roundToPx()) }
    Popup(
        alignment = Alignment.TopEnd,
        offset = offset,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true)
    ) {
        Column(content = content)
    }
}
