package id.nexrify.music.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import id.nexrify.music.data.download.DownloadState
import id.nexrify.music.data.model.Track
import id.nexrify.music.i18n.S
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import id.nexrify.music.viewmodel.MusicViewModel
import kotlin.math.roundToInt

/**
 * Menu titik tiga di pemutar penuh, gaya popover iPhone:
 * membuka dengan spring dari posisi tombol (anchor), latar meredup, menutup cepat.
 * Hanya memakai aksi yang sudah ada di Nexrify; semua dijalankan lewat callback.
 */
@Composable
fun PlayerMoreMenu(
    visible: Boolean,
    /** Titik tengah tombol titik tiga di koordinat root, asal animasi buka/tutup. */
    anchor: Offset,
    track: Track,
    viewModel: MusicViewModel,
    onDismiss: () -> Unit,
    onFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onQuick: (PlayerQuickRequest) -> Unit,
    onPoster: () -> Unit,
    onTogether: () -> Unit,
    onCopyLink: () -> Unit,
    onComments: () -> Unit,
    onQueue: () -> Unit
) {
    val progress = remember { Animatable(0f) }
    var present by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(visible) {
        if (visible) {
            present = true
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            progress.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 460f))
        } else if (present) {
            progress.animateTo(0f, tween(170, easing = FastOutLinearInEasing))
            present = false
        }
    }
    if (!present) return

    BackHandler(enabled = visible) { onDismiss() }

    val colors = NexrifyAppTheme.colors
    val isGlass = NexrifyAppTheme.isGlass
    val shape = RoundedCornerShape(28.dp)
    var menuLeft by remember { mutableFloatStateOf(0f) }
    var menuTop by remember { mutableFloatStateOf(0f) }

    val speed by viewModel.playbackSpeed.collectAsState()
    val offlineTracks by viewModel.offlineTracks.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val audioDevice by viewModel.audioDeviceState.collectAsState()
    val isDownloaded = offlineTracks.any { it.track.id == track.id }
    val dlState = downloads[track.id]?.state
    val dlBusy = dlState is DownloadState.Downloading || dlState == DownloadState.Queued

    // Tutup menu dulu, lalu jalankan aksinya.
    fun act(block: () -> Unit): () -> Unit = { onDismiss(); block() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxMenuHeight = maxHeight * 0.78f
        val menuWidth = if (maxWidth - 32.dp < 316.dp) maxWidth - 32.dp else 316.dp

        // Latar meredup; ketuk di luar menu untuk menutup.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = 0.40f))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } }
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 16.dp)
                .width(menuWidth)
                .heightIn(max = maxMenuHeight)
                .onGloballyPositioned {
                    val p = it.positionInRoot()
                    menuLeft = p.x
                    menuTop = p.y
                }
                .graphicsLayer {
                    val p = progress.value
                    val s = 0.35f + 0.65f * p
                    scaleX = s
                    scaleY = s
                    alpha = (p * 1.5f).coerceIn(0f, 1f)
                    // Skala tumbuh dari tombol titik tiga.
                    val ox = if (size.width > 0f) ((anchor.x - menuLeft) / size.width).coerceIn(0f, 1f) else 1f
                    val oy = if (size.height > 0f) ((anchor.y - menuTop) / size.height).coerceIn(0f, 1f) else 0f
                    transformOrigin = TransformOrigin(ox, oy)
                }
                .shadow(28.dp, shape, clip = false)
                .clip(shape)
                .then(
                    if (isGlass) Modifier.nexGlass(shape, GlassLevel.Thick, floating = true, material = true, fixedDarkContent = false)
                    else Modifier
                        .background(colors.card.copy(alpha = 0.97f))
                        .border(1.dp, colors.textPrimary.copy(alpha = 0.10f), shape)
                )
                .pointerInput(Unit) { detectTapGestures { } }
                .verticalScroll(rememberScrollState())
        ) {
            // Kepala: sampul, judul, favorit
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = track.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(colors.background)
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        track.title,
                        style = Typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        track.artist,
                        style = Typography.bodyMedium.copy(fontSize = 13.sp),
                        color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onFavorite),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (track.isFavorite) NexIcons.Favorite else NexIcons.FavoriteBorder,
                        contentDescription = S.cd("Favorite"),
                        tint = if (track.isFavorite) Color(0xFFFF3B30) else colors.textPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            MenuDivider(thick = true)

            // Aksi cepat berbentuk bulat
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                MenuCircleAction(NexIcons.Add, S.actionPlaylist, false, act(onAddToPlaylist))
                MenuCircleAction(NexIcons.Share, S.actionShare, false, act { onQuick(PlayerQuickRequest.SHARE) })
                MenuCircleAction(NexIcons.Timer, S.actionSleep, false, act { onQuick(PlayerQuickRequest.SLEEP) })
                MenuCircleAction(
                    icon = if (isDownloaded) NexIcons.Check else NexIcons.Download,
                    label = if (isDownloaded) S.actionDownloaded else S.actionDownload,
                    active = isDownloaded || dlBusy,
                    onClick = act { onQuick(PlayerQuickRequest.DOWNLOAD) }
                )
            }

            MenuDivider(thick = true)
            MenuSection(S.menuSectionSong)
            MenuRow(NexIcons.Link, S.menuCopyLink, onClick = act(onCopyLink))
            MenuDivider()
            MenuRow(NexIcons.ImageFrame, S.menuMakePoster, onClick = act(onPoster))
            MenuDivider()
            MenuRow(NexIcons.Group, S.menuListenTogether, onClick = act(onTogether))
            MenuDivider()
            MenuRow(NexIcons.ChatBubbleOutline, S.songComments, onClick = act(onComments))
            MenuDivider()
            MenuRow(NexIcons.QueueMusic, S.menuQueue, onClick = act(onQueue))

            MenuDivider(thick = true)
            MenuSection(S.menuSectionSound)
            MenuRow(
                NexIcons.Speed, S.menuSpeedVoice,
                value = if (speed == 1f) "1x" else "${(speed * 100f).roundToInt() / 100f}x",
                onClick = act { onQuick(PlayerQuickRequest.SPEED) }
            )
            MenuDivider()
            MenuRow(
                NexIcons.VolumeUp, S.menuAudioOutput,
                value = S.deviceLabel(audioDevice.title),
                onClick = act { viewModel.openAudioOutputSettings() }
            )
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun MenuDivider(thick: Boolean = false) {
    val colors = NexrifyAppTheme.colors
    Box(
        Modifier
            .fillMaxWidth()
            .height(if (thick) 6.dp else 0.5.dp)
            .background(colors.textPrimary.copy(alpha = if (thick) 0.06f else 0.08f))
    )
}

@Composable
private fun MenuSection(text: String) {
    Text(
        text = text,
        style = Typography.labelMedium.copy(fontSize = 13.sp),
        color = NexrifyAppTheme.colors.textMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp)
    )
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, value: String? = null, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = Typography.bodyLarge.copy(fontSize = 16.sp),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (value != null) {
            Text(
                value,
                style = Typography.bodyMedium.copy(fontSize = 13.sp),
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 110.dp)
            )
            Spacer(Modifier.width(10.dp))
        }
        Icon(icon, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun MenuCircleAction(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(66.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
    ) {
        Box(
            Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(if (active) colors.textPrimary else colors.textPrimary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = if (active) colors.background else colors.textPrimary, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = Typography.labelSmall.copy(fontSize = 11.sp),
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
