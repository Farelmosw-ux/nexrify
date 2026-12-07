package id.nexrify.music.ui.components

import android.content.Context
import android.os.Build
import android.view.WindowManager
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import id.nexrify.music.ui.theme.GlassTokens
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.LocalThemeStyle
import id.nexrify.music.data.settings.ThemeStyle

/**
 * Nexrify Liquid Glass.
 *
 * Kaca HANYA untuk komponen yang memang membutuhkan material kaca (Mini Player, Floating Bottom Nav,
 * indikator nav aktif, bottom sheet, floating capsule, kontrol musik melayang, dialog tertentu). Komponen
 * ini memanggil [nexGlass] dengan `material = true`. Pemanggil lain (kartu, kolom input, chip, dsb.) tetap
 * memakai tampilan asli Nexrify (permukaan datar dari warna tema asli) di gaya apa pun.
 *
 * Material kaca (token di [GlassTokens]): blur latar nyata 28dp lewat Haze, permukaan smoky translusen,
 * border putih tipis, pantulan putih sangat halus, bayangan hitam lembut, noise minimal. Tanpa warna aksen:
 * warna kaca datang dari konten di belakangnya. Bila blur tidak tersedia (Android < 12 atau tidak ada sumber
 * blur), permukaan jatuh balik ke translusen yang sedikit lebih pekat supaya kontras tetap nyaman.
 */
enum class GlassLevel(val dark: Float, val light: Float) {
    /** Kartu info ringan di atas konten. */
    Thin(0.40f, 0.58f),
    /** Kartu dan kontrol biasa. */
    Regular(0.58f, 0.74f),
    /** Navigasi, mini player, dialog, sheet: harus terbaca di atas apa pun. */
    Thick(0.82f, 0.90f)
}

/** True bila komponen kaca boleh memakai material kaca (gaya Liquid Glass aktif). */
@Composable
fun isLiquidGlassActive(): Boolean = LocalThemeStyle.current == ThemeStyle.LIQUID_GLASS

fun Modifier.nexGlass(
    shape: Shape = RoundedCornerShape(24.dp),
    level: GlassLevel = GlassLevel.Regular,
    @Suppress("UNUSED_PARAMETER") tint: Color = Color.Unspecified,
    floating: Boolean = false,
    backdropBlur: Boolean = false,
    material: Boolean = false,
    /** Kontainer ini hidup di jendela sendiri (sheet/dialog) yang dikaburkan oleh [GlassWindowBlur]. */
    windowBlur: Boolean = false,
    /** Isi kontainer berwarna tetap putih (mini player, nav bar). False untuk isi bebas yang memakai warna tema asli. */
    fixedDarkContent: Boolean = true
): Modifier = composed {
    val colors = NexrifyAppTheme.colors
    val dark = colors.isDark
    val glassOn = material && LocalThemeStyle.current == ThemeStyle.LIQUID_GLASS

    // Tampilan ASLI Nexrify: permukaan datar dari warna tema, tepi 1dp polos. Dipakai oleh semua komponen
    // non-kaca di gaya mana pun, dan oleh komponen kaca saat gaya Normal aktif.
    if (!glassOn) {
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

    // ---- Material kaca ----
    val smoky = fixedDarkContent || dark
    val hazeState = LocalHazeState.current
    val blurOn = backdropBlur && hazeState != null && glassBlurSupported
    val context = LocalContext.current
    val crossWindowBlur = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).isCrossWindowBlurEnabled
            } catch (_: Exception) {
                false
            }
        } else false
    }

    val surface = when {
        !smoky -> if (blurOn || (windowBlur && crossWindowBlur)) GlassTokens.LightSurface else GlassTokens.LightSurfaceFallback
        blurOn -> GlassTokens.Surface
        windowBlur && crossWindowBlur -> GlassTokens.SurfaceOverWindowBlur
        else -> GlassTokens.SurfaceFallback
    }
    val border = if (smoky) GlassTokens.Border else GlassTokens.LightBorder
    val reflection = if (smoky) GlassTokens.Reflection else GlassTokens.LightReflection
    val borderBrush = Brush.linearGradient(
        listOf(border, border.copy(alpha = border.alpha * 0.45f), border.copy(alpha = border.alpha * 0.7f))
    )

    this
        .then(
            if (floating) Modifier.shadow(
                elevation = 18.dp,
                shape = shape,
                ambientColor = GlassTokens.Shadow.copy(alpha = 0.35f),
                spotColor = GlassTokens.Shadow.copy(alpha = 0.45f)
            ) else Modifier
        )
        .clip(shape)
        .then(
            if (blurOn && hazeState != null) Modifier.glassBlurBehind(hazeState, shape, surface)
            else Modifier.background(surface)
        )
        .drawWithContent {
            // Pantulan putih sangat tipis di bagian atas (bukan wash warna).
            drawRect(
                Brush.verticalGradient(
                    colors = listOf(reflection, Color.Transparent),
                    startY = 0f,
                    endY = size.height * 0.5f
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
                            Color.White.copy(alpha = 0.14f * strength),
                            Color.Transparent
                        ),
                        center = point,
                        radius = size.minDimension.coerceAtLeast(120f) * 0.9f
                    )
                )
            }
        }
}

/** Latar di bawah semua layar: background asli Nexrify (tanpa wash warna di gaya apa pun). */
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

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAmbient(background: Color, @Suppress("UNUSED_PARAMETER") dark: Boolean, @Suppress("UNUSED_PARAMETER") isNormal: Boolean) {
    // Background asli Nexrify, tanpa blob warna. Kaca mengambil warna dari konten nyata di belakangnya.
    drawRect(background)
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
 * Menu titik tiga bergaya kaca. Animasi buka: mengembang dari pojok kanan atas (tempat tombol) dengan sedikit memantul.
 * Animasi tutup: mengecil kembali ke pojok yang sama sambil memudar, lalu baru dilepas.
 */
@Composable
fun NexTransparentDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val progress = remember { androidx.compose.animation.core.Animatable(0f) }
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded) {
            show = true
            progress.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.62f, stiffness = 520f))
        } else if (show) {
            progress.animateTo(0f, androidx.compose.animation.core.tween(150, easing = androidx.compose.animation.core.FastOutLinearInEasing))
            show = false
        }
    }
    if (!show) return
    val density = LocalDensity.current
    val offset = with(density) { IntOffset(0, 44.dp.roundToPx()) }
    Popup(
        alignment = Alignment.TopEnd,
        offset = offset,
        onDismissRequest = { if (expanded) onDismissRequest() },
        properties = PopupProperties(focusable = true)
    ) {
        Column(
            modifier = Modifier.graphicsLayer {
                val p = progress.value
                val sc = 0.55f + 0.45f * p
                scaleX = sc
                scaleY = sc
                alpha = (p * 1.6f).coerceIn(0f, 1f)
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0f)
            },
            content = content
        )
    }
}
