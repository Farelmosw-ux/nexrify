package id.nexrify.music.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import id.nexrify.music.i18n.S
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import id.nexrify.music.viewmodel.MusicViewModel

private val WarnAmber = Color(0xFFF5B945)
private val ErrorRed = Color(0xFFEF4444)

private enum class ImportStage { Idle, Running, Done }

/**
 * Dialog import playlist Spotify. Gaya mengikuti NexAlertDialog (kaca tebal, monokrom, aksen tema),
 * tanpa warna hijau Spotify supaya menyatu dengan tema Normal maupun Liquid Glass.
 */
@Composable
fun SpotifyImportDialog(
    viewModel: MusicViewModel,
    onDismiss: () -> Unit,
    onOpenPlaylist: (String) -> Unit
) {
    val state by viewModel.spotifyImport.collectAsState()
    var link by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current

    val close = {
        if (state.running) viewModel.cancelSpotifyImport()
        viewModel.resetSpotifyImport()
        onDismiss()
    }
    val stage = when {
        state.playlistId != null -> ImportStage.Done
        state.running -> ImportStage.Running
        else -> ImportStage.Idle
    }
    val locked = stage == ImportStage.Running

    Dialog(
        onDismissRequest = { if (!locked) close() },
        properties = DialogProperties(dismissOnBackPress = !locked, dismissOnClickOutside = !locked)
    ) {
        GlassWindowBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .nexGlass(
                    RoundedCornerShape(30.dp), GlassLevel.Thick,
                    floating = true, material = true, windowBlur = true, fixedDarkContent = false
                )
                .padding(horizontal = 22.dp, vertical = 22.dp)
        ) {
            // Fade saja + ukuran dianimasikan satu kali oleh SizeTransform: tidak ada animasi ukuran ganda yang bikin patah.
            AnimatedContent(
                targetState = stage,
                transitionSpec = {
                    fadeIn(tween(200)) togetherWith fadeOut(tween(120)) using SizeTransform(clip = false) { _, _ -> tween(260) }
                },
                label = "import-stage"
            ) { st ->
                when (st) {
                    ImportStage.Idle -> IdleContent(
                        link = link,
                        onLink = { link = it },
                        error = state.error,
                        onPaste = { clipboard.getText()?.text?.let { link = it.trim() } },
                        onStart = { viewModel.importSpotifyPlaylist(link) },
                        onCancel = close
                    )
                    ImportStage.Running -> RunningContent(state = state, onCancel = close)
                    ImportStage.Done -> DoneContent(
                        state = state,
                        onClose = close,
                        onOpen = { val id = state.playlistId!!; close(); onOpenPlaylist(id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun IconBadge(size: Int = 48) {
    val colors = NexrifyAppTheme.colors
    Box(
        modifier = Modifier.size(size.dp).clip(CircleShape).background(colors.accent),
        contentAlignment = Alignment.Center
    ) {
        Icon(NexIcons.Download, null, tint = colors.background, modifier = Modifier.size((size * 0.46f).dp))
    }
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(26.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.accent,
            contentColor = colors.background,
            disabledContainerColor = colors.card,
            disabledContentColor = colors.textMuted
        )
    ) { Text(text, fontWeight = FontWeight.Bold) }
}

@Composable
private fun SecondaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, colors.border)
    ) { Text(text, color = colors.textSecondary, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun IdleContent(
    link: String,
    onLink: (String) -> Unit,
    error: String?,
    onPaste: () -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = NexrifyAppTheme.colors
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge()
            Spacer(Modifier.width(14.dp))
            Column {
                Text(S.importSpotify, style = Typography.titleLarge, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                Text(S.importSub, style = Typography.bodySmall, color = colors.textMuted)
            }
        }
        Spacer(Modifier.height(18.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.card)
                .border(1.dp, colors.border, RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StepRow(1, S.importStep1)
            StepRow(2, S.importStep2)
            StepRow(3, S.importStep3)
        }
        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(colors.card)
                .border(1.dp, if (error != null) ErrorRed.copy(alpha = 0.7f) else colors.border, RoundedCornerShape(28.dp))
                .padding(start = 18.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) {
                if (link.isEmpty()) {
                    Text(S.importSpotifyPlaceholder, style = Typography.bodyMedium, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BasicTextField(
                    value = link,
                    onValueChange = onLink,
                    singleLine = true,
                    textStyle = Typography.bodyMedium.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.textPrimary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(
                modifier = Modifier
                    .height(42.dp)
                    .clip(RoundedCornerShape(21.dp))
                    .background(colors.border.copy(alpha = 0.8f))
                    .clickable { onPaste() }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(NexIcons.Copy, null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                Text(S.importPaste, style = Typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            }
        }

        if (error != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ErrorRed.copy(alpha = 0.12f))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(NexIcons.Info, null, tint = ErrorRed, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(error, style = Typography.bodySmall, color = ErrorRed)
            }
        } else {
            Spacer(Modifier.height(8.dp))
            Text(S.importPublicOnly, style = Typography.bodySmall, color = colors.textMuted, modifier = Modifier.padding(start = 6.dp))
        }

        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryButton(S.cancel, Modifier.weight(1f), onCancel)
            PrimaryButton(S.importStart, enabled = link.isNotBlank(), modifier = Modifier.weight(1.3f), onClick = onStart)
        }
    }
}

@Composable
private fun StepRow(n: Int, text: String) {
    val colors = NexrifyAppTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(24.dp).clip(CircleShape).background(colors.border),
            contentAlignment = Alignment.Center
        ) { Text("$n", color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold) }
        Spacer(Modifier.width(12.dp))
        Text(text, style = Typography.bodySmall, color = colors.textSecondary)
    }
}

/** Sampul persegi dengan sudut bulat; kosong -> kotak berikon musik. */
@Composable
private fun CoverBox(url: String, size: Int, radius: Int = 24) {
    val colors = NexrifyAppTheme.colors
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(radius.dp))
            .background(colors.card)
            .border(1.dp, colors.border, RoundedCornerShape(radius.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (url.isNotBlank()) {
            AsyncImage(model = url, contentDescription = null, modifier = Modifier.size(size.dp), contentScale = ContentScale.Crop)
        } else {
            Icon(NexIcons.QueueMusic, null, tint = colors.textMuted, modifier = Modifier.size((size * 0.42f).dp))
        }
    }
}

@Composable
private fun RunningContent(state: MusicViewModel.SpotifyImportState, onCancel: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    // Linear dan pendek: bar terus bergerak halus di antara pembaruan, tidak menunggu animasi sebelumnya selesai.
    val progress = animateFloatAsState(state.progress.coerceIn(0f, 1f), tween(300, easing = LinearEasing), label = "import-progress")
    val label = when {
        state.saving -> S.importSaving
        state.retrying -> S.importRetrying + if (state.retryTotal > 0) "  ${state.retryDone}/${state.retryTotal}" else ""
        state.total > 0 -> S.importProgress(state.done, state.total)
        else -> S.importPreparing
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        CoverBox(url = state.coverUrl, size = 128)
        Spacer(Modifier.height(16.dp))
        Text(
            state.sourceName.ifBlank { S.importPreparing },
            style = Typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.textPrimary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
        Text(label, style = Typography.bodySmall, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(18.dp))

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            val track = colors.card
            val fill = colors.accent
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(track)
                    // Lebar isi digambar di fase draw, jadi bar bergerak tanpa recompose/layout ulang.
                    .drawBehind {
                        val w = size.width * progress.value.coerceAtLeast(0.02f)
                        drawRoundRect(fill, size = Size(w, size.height), cornerRadius = CornerRadius(size.height / 2))
                    }
            )
            Spacer(Modifier.width(12.dp))
            Text(
                "${(progress.value * 100).toInt()}%",
                style = Typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = colors.textPrimary,
                modifier = Modifier.width(40.dp), textAlign = TextAlign.End
            )
        }
        Spacer(Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.card)
                .border(1.dp, colors.border, RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Text(
                S.importMatched + ": ${state.matchedSoFar}",
                style = Typography.labelMedium, color = colors.textPrimary, fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                state.current.ifBlank { "…" },
                style = Typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(18.dp))
        SecondaryButton(S.cancel, Modifier.fillMaxWidth(), onCancel)
    }
}

@Composable
private fun StatTile(value: Int, label: String, tint: Color, modifier: Modifier = Modifier) {
    val colors = NexrifyAppTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(colors.card)
            .border(1.dp, colors.border, RoundedCornerShape(20.dp))
            .padding(vertical = 12.dp, horizontal = 16.dp)
    ) {
        Text("$value", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = tint)
        Text(label, style = Typography.labelMedium, color = colors.textSecondary)
    }
}

@Composable
private fun DoneContent(state: MusicViewModel.SpotifyImportState, onClose: () -> Unit, onOpen: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(contentAlignment = Alignment.BottomEnd) {
            CoverBox(url = state.coverUrl, size = 116)
            Box(
                modifier = Modifier.padding(6.dp).size(30.dp).clip(CircleShape).background(colors.accent),
                contentAlignment = Alignment.Center
            ) { Icon(NexIcons.Check, null, tint = colors.background, modifier = Modifier.size(17.dp)) }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            state.playlistName ?: state.sourceName,
            style = Typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.textPrimary,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            StatTile(state.matchedCount, S.importMatched, colors.textPrimary, Modifier.weight(1f))
            StatTile(state.notFound.size, S.importMissing, if (state.notFound.isEmpty()) colors.textMuted else WarnAmber, Modifier.weight(1f))
        }
        if (state.notFound.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text(S.importMissingHint, style = Typography.bodySmall, color = colors.textMuted, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp))
            Spacer(Modifier.height(8.dp))
            // LazyColumn: hanya baris yang terlihat yang digambar, jadi daftar panjang muncul tanpa tersendat.
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 190.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.card)
                    .border(1.dp, colors.border, RoundedCornerShape(18.dp)),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 6.dp)
            ) {
                itemsIndexed(state.notFound, key = { i, s -> "$i-$s" }) { _, name ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(WarnAmber))
                        Spacer(Modifier.width(10.dp))
                        Text(name, style = Typography.bodySmall, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryButton(S.close, Modifier.weight(1f), onClose)
            PrimaryButton(S.importOpen, modifier = Modifier.weight(1.4f), onClick = onOpen)
        }
    }
}
