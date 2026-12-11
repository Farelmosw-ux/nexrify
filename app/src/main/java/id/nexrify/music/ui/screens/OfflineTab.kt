package id.nexrify.music.ui.screens

import id.nexrify.music.ui.components.GlassLevel
import id.nexrify.music.ui.components.nexGlass

import id.nexrify.music.ui.components.NexConfirmDialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import id.nexrify.music.data.auth.AuthManager
import id.nexrify.music.data.download.DownloadItem
import id.nexrify.music.data.download.DownloadState
import id.nexrify.music.data.download.OfflineTrack
import id.nexrify.music.i18n.S
import id.nexrify.music.ui.components.SearchNoResult
import id.nexrify.music.ui.components.matchesQuery
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import id.nexrify.music.viewmodel.MusicViewModel
import java.util.Locale

/** Tab Offline di Koleksi: unduhan berjalan, lalu daftar lagu offline dengan putar, acak, dan hapus. */
@Composable
fun OfflineTab(viewModel: MusicViewModel, query: String = "") {
    val colors = NexrifyAppTheme.colors
    val offlineTracks by viewModel.offlineTracks.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val currentTrack by viewModel.currentTrack.collectAsState()
    val isLoadingTrack by viewModel.isLoadingTrack.collectAsState()
    val account by id.nexrify.music.data.account.AccountManager.getInstance().user.collectAsState()
    var confirmDeleteAll by remember { mutableStateOf(false) }
    val downloadsPaused by viewModel.downloadsPaused.collectAsState()

    val tracks = offlineTracks.sortedByDescending { it.downloadedAt }
    val searching = query.isNotBlank()
    // Daftar yang tampil mengikuti pencarian. Antrian putar ikut hasil pencarian.
    val shownTracks = if (searching) tracks.filter { it.track.matchesQuery(query) } else tracks
    val queueTracks = shownTracks.map { it.track }
    val totalBytes = offlineTracks.sumOf { it.sizeBytes }

    if (tracks.isEmpty() && downloads.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(NexIcons.Download, null, tint = colors.textSecondary, modifier = Modifier.size(52.dp))
                Spacer(Modifier.height(16.dp))
                Text(S.offlineEmpty, style = Typography.titleMedium, color = colors.textPrimary)
                Spacer(Modifier.height(6.dp))
                Text(S.offlineEmptyHint, style = Typography.bodyMedium, color = colors.textMuted, textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                Text(
                    text = if (account == null) S.offlineGuestNote else S.offlineAccountNote,
                    style = Typography.bodySmall,
                    color = colors.textMuted,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    // Pemakaian dan sisa ruang HP, dihitung ulang tiap daftar unduhan berubah.
    val storage = remember(offlineTracks, downloads.size) { viewModel.storageInfo() }
    val anyFailed = downloads.values.any { it.state is DownloadState.Failed }
    val anyActive = downloads.values.any { it.state !is DownloadState.Failed }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text(
                    text = S.offlineStorageLine(formatSize(storage.offlineBytes), formatSize(storage.freeBytes)),
                    style = Typography.bodySmall,
                    color = colors.textMuted
                )
                if (anyActive || anyFailed) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (anyActive) PillButton(
                            text = if (downloadsPaused) S.offlineResumeAll else S.offlinePauseAll,
                            filled = false
                        ) { if (downloadsPaused) viewModel.resumeDownloads() else viewModel.pauseDownloads() }
                        if (anyFailed) PillButton(text = S.offlineRetryAll, filled = false) { viewModel.retryAllDownloads() }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        if (tracks.isNotEmpty() && queueTracks.isNotEmpty()) {
            item {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(
                        text = if (searching) S.matchCount(shownTracks.size) else S.offlineSummary(tracks.size, formatSize(totalBytes)),
                        style = Typography.bodyMedium,
                        color = colors.textMuted
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        PillButton(text = S.offlinePlayAll, filled = true) {
                            viewModel.playTrack(queueTracks.first(), queueTracks)
                        }
                        PillButton(text = S.offlineShuffle, filled = false) {
                            val shuffled = queueTracks.shuffled()
                            viewModel.playTrack(shuffled.first(), shuffled)
                        }
                        Spacer(Modifier.weight(1f))
                        if (!searching) {
                            TextButton(onClick = { confirmDeleteAll = true }) {
                                Icon(NexIcons.DeleteOutline, null, tint = colors.textMuted, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(S.offlineDeleteAll, color = colors.textMuted, fontSize = 13.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        // Unduhan yang sedang berjalan, antre, atau gagal
        val active = downloads.values.toList()
        if (active.isNotEmpty()) {
            items(active, key = { "dl_" + it.track.id }) { item ->
                DownloadRow(
                    item = item,
                    onCancel = { viewModel.cancelDownload(item.track.id) },
                    onRetry = { viewModel.retryDownload(item.track.id) }
                )
            }
            item { Spacer(Modifier.height(8.dp)) }
        }

        if (searching && shownTracks.isEmpty()) {
            item { SearchNoResult(query = query) }
        }

        items(shownTracks, key = { it.track.id }, contentType = { "offline" }) { entry ->
            OfflineRow(
                entry = entry,
                thumb = viewModel.offlineThumb(entry.track.id),
                isCurrent = currentTrack?.id == entry.track.id,
                isLoading = isLoadingTrack && currentTrack?.id == entry.track.id,
                onPlay = { viewModel.playTrack(entry.track, queueTracks) },
                onDelete = { viewModel.deleteOffline(entry.track.id) }
            )
        }

        item {
            Text(
                text = if (account == null) S.offlineGuestNote else S.offlineAccountNote,
                style = Typography.bodySmall,
                color = colors.textMuted,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(90.dp))
        }
    }

    if (confirmDeleteAll) {
        NexConfirmDialog(
            title = S.offlineDeleteAllTitle,
            text = S.offlineDeleteAllBody,
            confirmText = S.delete,
            icon = NexIcons.DeleteOutline,
            danger = true,
            onDismiss = { confirmDeleteAll = false },
            onConfirm = {
                viewModel.deleteAllOffline()
                confirmDeleteAll = false
            }
        )
    }
}

@Composable
private fun PillButton(text: String, filled: Boolean, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (filled) colors.accent else colors.card)
            .border(1.dp, if (filled) colors.accent else colors.border, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = Typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (filled) colors.background else colors.textPrimary
        )
    }
}

@Composable
private fun OfflineRow(
    entry: OfflineTrack,
    thumb: java.io.File?,
    isCurrent: Boolean,
    isLoading: Boolean,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = NexrifyAppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(if (isCurrent) Modifier.background(colors.card) else Modifier)
            .clickable(onClick = onPlay)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = thumb ?: entry.track.highResThumbnailUrl,
            contentDescription = null,
            modifier = Modifier.size(50.dp).clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.track.title,
                style = Typography.titleMedium,
                fontSize = 14.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entry.track.artist + "  " + formatSize(entry.sizeBytes),
                style = Typography.bodySmall,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isLoading) {
            LinearProgressIndicator(
                modifier = Modifier.width(28.dp).height(3.dp),
                color = colors.textPrimary,
                trackColor = colors.border
            )
            Spacer(Modifier.width(6.dp))
        } else if (isCurrent) {
            Icon(NexIcons.GraphicEq, S.cd("Playing"), tint = colors.textPrimary, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(38.dp)) {
            Icon(NexIcons.DeleteOutline, S.offlineDeleteSong, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun DownloadRow(item: DownloadItem, onCancel: () -> Unit, onRetry: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val state = item.state
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .nexGlass(RoundedCornerShape(12.dp), GlassLevel.Thin)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.track.title,
                    style = Typography.titleMedium,
                    fontSize = 14.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when (state) {
                        DownloadState.Queued -> S.offlineQueued
                        is DownloadState.Downloading -> S.downloadingTile((state.progress * 100f).toInt())
                        is DownloadState.Waiting -> if (state.retryIn > 0) S.offlineRetryingIn(state.retryIn) else S.offlineWaiting
                        DownloadState.Paused -> S.offlinePaused
                        is DownloadState.Failed -> if (state.storageFull) S.offlineStorageFull else S.offlineFailed
                    },
                    style = Typography.bodySmall,
                    color = colors.textMuted
                )
            }
            if (state is DownloadState.Failed) {
                IconButton(onClick = onRetry, modifier = Modifier.size(36.dp)) {
                    Icon(NexIcons.Refresh, S.offlineRetry, tint = colors.textPrimary, modifier = Modifier.size(20.dp))
                }
            }
            IconButton(onClick = onCancel, modifier = Modifier.size(36.dp)) {
                Icon(NexIcons.Close, S.offlineCancel, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            }
        }
        if (state is DownloadState.Downloading) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { state.progress },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = colors.textPrimary,
                trackColor = colors.border
            )
        }
    }
}

private fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) String.format(Locale.US, "%.2f GB", mb / 1024.0) else String.format(Locale.US, "%.1f MB", mb)
}
