package id.nexrify.music.ui.components

import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild
import id.nexrify.music.data.settings.ThemeStyle
import id.nexrify.music.ui.theme.GlassTokens
import id.nexrify.music.ui.theme.LocalThemeStyle

/**
 * Blur latar nyata untuk gaya Liquid Glass. Semua pemakaian library Haze dikumpulkan di file ini
 * supaya gampang diganti. Blur hanya aktif di Android 12+ (API 31); di bawahnya panel jatuh balik ke kaca translusen.
 */
val LocalHazeState = compositionLocalOf<HazeState?> { null }

val glassBlurSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Tandai area yang jadi bahan blur (konten layar + latar ambient). Hanya dipasang di gaya Glass. */
fun Modifier.glassBlurSource(state: HazeState, enabled: Boolean): Modifier =
    if (enabled && glassBlurSupported) this.haze(state = state) else this

/** Buramkan apa yang ada di belakang panel ini. Panel harus digambar di atas (bukan di dalam) area sumber. */
fun Modifier.glassBlurBehind(state: HazeState, shape: Shape, tint: Color, radius: Dp = GlassTokens.BlurRadiusDp.dp): Modifier =
    this.hazeChild(
        state = state,
        shape = shape,
        style = HazeStyle(tint = tint, blurRadius = radius, noiseFactor = GlassTokens.NoiseFactor)
    )

/**
 * Buramkan jendela di belakang dialog atau bottom sheet (blur-behind milik sistem, Android 12+). Panggil di dalam
 * isi Dialog/ModalBottomSheet. Hanya aktif di gaya Glass. Aman dipanggil di jendela mana pun: bila jendela tidak
 * bisa ditemukan atau perangkat tidak mendukung, tidak terjadi apa-apa (permukaan kaca tetap translusen).
 */
@Composable
fun GlassWindowBlur(radius: Dp = GlassTokens.BlurRadiusDp.dp) {
    if (LocalThemeStyle.current != ThemeStyle.LIQUID_GLASS || !glassBlurSupported) return
    val view = LocalView.current
    val px = with(LocalDensity.current) { radius.roundToPx() }
    SideEffect {
        try {
            val dialogWindow = (view.parent as? DialogWindowProvider)?.window
            if (dialogWindow != null) {
                dialogWindow.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                val lp = dialogWindow.attributes
                lp.blurBehindRadius = px
                dialogWindow.attributes = lp
            } else {
                // ModalBottomSheet versi baru memakai jendela sendiri (bukan DialogWindowProvider).
                val rootView = view.rootView
                val lp = rootView.layoutParams as? WindowManager.LayoutParams
                if (lp != null) {
                    lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                    lp.blurBehindRadius = px
                    val wm = view.context.getSystemService(android.content.Context.WINDOW_SERVICE) as? WindowManager
                    wm?.updateViewLayout(rootView, lp)
                }
            }
        } catch (_: Exception) {
            // Tanpa blur jendela: fallback translusen tetap dipakai.
        }
    }
}

/**
 * Tinggi area bawah yang ditutupi navbar kaca. Di gaya Glass konten layar digambar sampai ke dasar layar
 * (supaya terlihat diburamkan di bawah navbar dan mini player), jadi daftar perlu ruang kosong sebesar ini di ujungnya.
 */
val LocalContentBottomInset = compositionLocalOf { 0.dp }
