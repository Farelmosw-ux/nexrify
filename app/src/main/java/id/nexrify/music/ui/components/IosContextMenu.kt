package id.nexrify.music.ui.components

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Satu baris aksi di kartu menu. */
class IosMenuAction(val icon: ImageVector, val label: String, val danger: Boolean = false, val onClick: () -> Unit)

private val IosRed = Color(0xFFFF453A)

/**
 * Menu konteks bergaya iOS untuk pesan / komentar (dipakai di komentar lagu, Global Chat, grup, dan DM):
 *  - latar layar memburam + meredup, menu membuka dengan spring dari sisi pesan, getaran halus;
 *  - bar reaksi berbentuk kapsul, emoji muncul berurutan (pop), tombol "lainnya" membuka semua emoji;
 *  - cuplikan pesan terangkat di tengah;
 *  - kartu aksi bersudut bulat: teks di kiri, ikon di kanan, pemisah tipis, grup dipisah garis tebal, aksi bahaya merah.
 *
 * [groups] = kelompok aksi (antar kelompok dipisah garis tebal). Kosongkan untuk hanya menampilkan reaksi.
 */
@Composable
fun IosContextMenu(
    onDismiss: () -> Unit,
    alignEnd: Boolean,
    reactions: List<String>,
    selected: Set<String>,
    onReact: (String) -> Unit,
    groups: List<List<IosMenuAction>>,
    allReactions: List<String> = emptyList(),
    preview: @Composable () -> Unit
) {
    val colors = NexrifyAppTheme.colors
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val progress = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }

    // Blur seluruh layar di belakang dialog (jika perangkat mendukung); kalau tidak, cukup diredupkan.
    SideEffect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val w = (view.parent as? DialogWindowProvider)?.window ?: return@runCatching
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                val a = w.attributes
                a.blurBehindRadius = 28
                w.attributes = a
            }
        }
    }

    LaunchedEffect(Unit) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        progress.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = 520f))
    }

    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            progress.animateTo(0f, tween(130))
            onDismiss()
        }
    }

    val menuBg = colors.surface.copy(alpha = 0.97f)
    val menuShape = RoundedCornerShape(16.dp)

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { /* dasar transparan agar dim dianimasikan di bawah */ }
                .background(Color.Black.copy(alpha = 0.46f * progress.value.coerceIn(0f, 1f)))
                .pointerInput(Unit) { detectTapGestures { close() } }
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .pointerInput(Unit) { detectTapGestures { } },
                horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // ---- bar reaksi ----
                if (reactions.isNotEmpty()) {
                    if (!expanded) {
                        Row(
                            modifier = Modifier
                                .graphicsLayer {
                                    val p = progress.value
                                    scaleX = 0.6f + 0.4f * p
                                    scaleY = 0.6f + 0.4f * p
                                    alpha = (p * 1.6f).coerceIn(0f, 1f)
                                    transformOrigin = TransformOrigin(if (alignEnd) 1f else 0f, 1f)
                                }
                                .shadow(18.dp, RoundedCornerShape(32.dp), clip = false)
                                .clip(RoundedCornerShape(32.dp))
                                .background(menuBg)
                                .border(0.5.dp, colors.border, RoundedCornerShape(32.dp))
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(1.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            reactions.forEachIndexed { i, e ->
                                IosEmojiButton(e, e in selected, i) { onReact(e); close() }
                            }
                            if (allReactions.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .padding(start = 2.dp)
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(colors.textPrimary.copy(alpha = 0.10f))
                                        .clickable { expanded = true },
                                    contentAlignment = Alignment.Center
                                ) { Icon(NexIcons.Add, null, tint = colors.textPrimary, modifier = Modifier.size(18.dp)) }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .shadow(18.dp, RoundedCornerShape(24.dp), clip = false)
                                .clip(RoundedCornerShape(24.dp))
                                .background(menuBg)
                                .border(0.5.dp, colors.border, RoundedCornerShape(24.dp))
                                .padding(10.dp)
                                .heightIn(max = 300.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            allReactions.chunked(7).forEach { row ->
                                Row(Modifier.fillMaxWidth()) {
                                    row.forEach { e ->
                                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                            IosEmojiButton(e, e in selected, 0, size = 44) { onReact(e); close() }
                                        }
                                    }
                                    repeat(7 - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }

                if (!expanded) {
                    // ---- cuplikan pesan: terangkat ----
                    Box(
                        Modifier.graphicsLayer {
                            val p = progress.value
                            scaleX = 0.94f + 0.06f * p
                            scaleY = 0.94f + 0.06f * p
                            alpha = (p * 1.6f).coerceIn(0f, 1f)
                        }
                    ) { preview() }

                    // ---- kartu aksi ----
                    if (groups.any { it.isNotEmpty() }) {
                        Column(
                            modifier = Modifier
                                .graphicsLayer {
                                    val p = progress.value
                                    scaleX = 0.82f + 0.18f * p
                                    scaleY = 0.82f + 0.18f * p
                                    alpha = (p * 1.6f).coerceIn(0f, 1f)
                                    transformOrigin = TransformOrigin(if (alignEnd) 1f else 0f, 0f)
                                }
                                .widthIn(min = 230.dp, max = 270.dp)
                                .shadow(22.dp, menuShape, clip = false)
                                .clip(menuShape)
                                .background(menuBg)
                                .border(0.5.dp, colors.border, menuShape)
                        ) {
                            val shown = groups.filter { it.isNotEmpty() }
                            shown.forEachIndexed { gi, group ->
                                if (gi > 0) Box(Modifier.fillMaxWidth().height(6.dp).background(colors.textPrimary.copy(alpha = 0.07f)))
                                group.forEachIndexed { ai, action ->
                                    if (ai > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(colors.border))
                                    IosMenuRow(action) { action.onClick(); close() }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IosEmojiButton(emoji: String, selected: Boolean, index: Int, size: Int = 40, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(70L + index * 30L)
        pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 420f))
    }
    Box(
        modifier = Modifier
            .size(size.dp)
            .graphicsLayer {
                val s = pop.value * (if (selected) 1.12f else 1f)
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(if (selected) colors.textPrimary.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(emoji, fontSize = (size * 0.58f).sp) }
}

@Composable
private fun IosMenuRow(action: IosMenuAction, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val tint = if (action.danger) IosRed else colors.textPrimary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(action.label, color = tint, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1)
        Icon(action.icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}
