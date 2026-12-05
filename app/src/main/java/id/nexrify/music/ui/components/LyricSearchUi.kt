package id.nexrify.music.ui.components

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import id.nexrify.music.data.model.Track
import id.nexrify.music.data.search.LyricHit
import id.nexrify.music.data.search.LyricSearchState
import id.nexrify.music.data.search.LyricsMatcher
import id.nexrify.music.i18n.S
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography

/** Berapa hasil lirik yang ditampilkan di tab Semua sebelum sisanya hanya ada di tab Lirik. */
private const val ALL_TAB_LYRIC_LIMIT = 4

/** Label jenis kecocokan, jujur sesuai asal kecocokannya. */
@Composable
private fun matchLabel(hit: LyricHit): String = when (hit.match.kind) {
    LyricsMatcher.Kind.EXACT_LYRIC -> S.lyricMatchExact
    LyricsMatcher.Kind.PARTIAL_LYRIC -> S.lyricMatchPartial
    LyricsMatcher.Kind.COMBINED -> S.lyricMatchCombined
    LyricsMatcher.Kind.TITLE -> S.lyricMatchTitle
    LyricsMatcher.Kind.ARTIST -> S.lyricMatchArtist
    LyricsMatcher.Kind.NONE -> ""
}

/**
 * Satu hasil lagu pada pencarian lirik: artwork, judul, artis, potongan lirik yang cocok (kata cocok disorot),
 * indikator kecocokan, serta tombol Putar dan Tambah ke Antrean. Mengetuk baris = memutar lagu itu.
 */
@Composable
fun LyricResultItem(
    hit: LyricHit,
    query: String,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlay: () -> Unit,
    onQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NexrifyAppTheme.colors
    val track = hit.track
    val thumbShape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isPlaying) colors.card else Color.Transparent)
            .clickable(onClick = onPlay)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(modifier = Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            AsyncImage(
                model = track.highResThumbnailUrl,
                contentDescription = track.title,
                modifier = Modifier.size(56.dp).clip(thumbShape),
                contentScale = ContentScale.Crop
            )
            if (isLoading) {
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.6f), thumbShape), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                }
            } else if (isPlaying) {
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.5f), thumbShape), contentAlignment = Alignment.Center) {
                    EqualizerAnimation()
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(track.title, style = Typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(track.artist, style = Typography.bodyMedium, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (hit.match.snippet.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                val snippet = hit.match.snippet.joinToString("\n")
                val accent = colors.accent
                val text = remember(snippet, query, accent) {
                    buildAnnotatedString {
                        append(snippet)
                        LyricsMatcher.highlightRanges(snippet, query).forEach { r ->
                            addStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold), r.first, r.last + 1)
                        }
                    }
                }
                Text(text, style = Typography.bodySmall, color = colors.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp)
            }
            Spacer(Modifier.height(8.dp))
            RelevanceIndicator(hit)
        }
        Spacer(Modifier.width(6.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            RoundAction(NexIcons.PlayArrow, S.lyricPlay, filled = true, onClick = onPlay)
            RoundAction(NexIcons.QueueMusic, S.addToQueueAction, filled = false, onClick = onQueue)
        }
    }
}

/** Indikator kecocokan: bilah tipis berisi persentase, label jenis kecocokan, dan penanda koleksi sendiri. */
@Composable
private fun RelevanceIndicator(hit: LyricHit) {
    val colors = NexrifyAppTheme.colors
    val strong = hit.match.score >= 0.9
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(44.dp).height(4.dp).clip(CircleShape).background(colors.border)) {
            Box(Modifier.fillMaxWidth(hit.match.score.toFloat().coerceIn(0.05f, 1f)).height(4.dp).background(if (strong) colors.accent else colors.textSecondary))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = if (strong) colors.accent else colors.textPrimary)) { append("${hit.percent}%") }
                append("  ")
                append(matchLabel(hit))
                if (hit.fromLibrary) append("  ·  ${S.lyricFromLibrary}")
            },
            style = Typography.labelSmall, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RoundAction(icon: ImageVector, description: String, filled: Boolean, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .then(if (filled) Modifier.background(colors.accent) else Modifier.border(1.dp, colors.border, CircleShape))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = if (filled) colors.card else colors.textPrimary, modifier = Modifier.size(20.dp))
    }
}

/** Panel keadaan kosong / galat: ikon bulat, judul, penjelasan, dan tombol aksi opsional. */
@Composable
fun LyricStatePanel(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = NexrifyAppTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(64.dp).clip(CircleShape).background(colors.card).border(1.dp, colors.border, CircleShape),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = colors.textMuted, modifier = Modifier.size(28.dp)) }
        Spacer(Modifier.height(16.dp))
        Text(title, style = Typography.titleMedium, color = colors.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, style = Typography.bodySmall, color = colors.textMuted, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = onAction) { Text(actionLabel, color = colors.accent, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun LyricNote(text: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    val colors = NexrifyAppTheme.colors
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(NexIcons.Info, null, tint = colors.textMuted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = Typography.bodySmall, color = colors.textMuted, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) TextButton(onClick = onAction) { Text(actionLabel, color = colors.accent, fontSize = 13.sp) }
    }
}

@Composable
private fun LyricLoadingRow(label: String) {
    val colors = NexrifyAppTheme.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = Typography.bodySmall, color = colors.textMuted)
    }
}

/**
 * Isi daftar untuk pencarian lirik. [tab] = "Lyrics" (halaman penuh dengan semua keadaan) atau "All" (bagian ringkas di atas hasil lagu).
 * Semua keadaan berasal dari [LyricSearchState]; tidak ada hasil yang dibuat dari data contoh.
 */
fun LazyListScope.lyricSearchItems(
    tab: String,
    state: LyricSearchState,
    query: String,
    currentTrackId: String?,
    isLoadingTrack: Boolean,
    onPlay: (Track) -> Unit,
    onQueue: (Track) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit
) {
    val full = tab == "Lyrics"
    when (state) {
        is LyricSearchState.Idle -> if (full) item(key = "ly_idle") {
            LyricStatePanel(NexIcons.Search, S.filterLyrics, S.lyricSearchHint)
        }

        is LyricSearchState.Loading -> item(key = "ly_loading") {
            if (full) Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) { NexLoadingFill(active = true) }
            else LyricLoadingRow(S.lyricSearching)
        }

        is LyricSearchState.Offline -> item(key = "ly_offline") {
            if (full) LyricStatePanel(NexIcons.Info, S.lyricOfflineTitle, S.lyricOfflineBody(state.query))
            else LyricNote(S.lyricOfflineTitle)
        }

        is LyricSearchState.Error -> item(key = "ly_error") {
            if (full) LyricStatePanel(NexIcons.Info, S.lyricErrorTitle, S.lyricErrorBody, actionLabel = S.retry, onAction = onRetry)
            else LyricNote(S.lyricErrorTitle, actionLabel = S.retry, onAction = onRetry)
        }

        is LyricSearchState.Success -> {
            val out = state.outcome
            val hits = out.lyricHits
            if (hits.isNotEmpty()) {
                val shown = if (full) hits else hits.take(ALL_TAB_LYRIC_LIMIT)
                if (!full) item(key = "ly_header") {
                    Text(
                        S.lyricSectionTitle, style = Typography.titleMedium, fontWeight = FontWeight.Bold, color = NexrifyAppTheme.colors.textPrimary,
                        modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)
                    )
                }
                if (state.offline) item(key = "ly_offline_note") { LyricNote(S.lyricOfflineLocal) }
                items(shown.size, key = { "ly_" + shown[it].track.id }, contentType = { "lyric" }) { i ->
                    val hit = shown[i]
                    LyricResultItem(
                        hit = hit, query = query,
                        isPlaying = currentTrackId == hit.track.id,
                        isLoading = isLoadingTrack && currentTrackId == hit.track.id,
                        onPlay = { onPlay(hit.track) },
                        onQueue = { onQueue(hit.track) }
                    )
                }
                if (!full && hits.size > ALL_TAB_LYRIC_LIMIT) item(key = "ly_more_hint") { LyricNote(S.lyricMoreSongs + ": ${S.filterLyrics} (${hits.size})") }
                if (!full) item(key = "ly_divider") { Spacer(Modifier.height(8.dp)) }
            } else if (full) {
                item(key = "ly_empty") {
                    when {
                        out.candidateCount == 0 -> LyricStatePanel(NexIcons.Search, S.lyricNoSongsTitle(), S.lyricNoSongsBody(out.query))
                        out.sourceUnavailable -> LyricStatePanel(NexIcons.Info, S.lyricSourceDownTitle, S.lyricSourceDownBody, actionLabel = S.retry, onAction = onRetry)
                        // Tidak ada satu pun lirik yang sempat dibaca (dibatasi laju / gagal sebagian): jangan mengaku "lirik tidak cocok".
                        out.verified + out.noLyrics == 0 ->
                            LyricStatePanel(NexIcons.Info, S.lyricSourceDownTitle, if (out.throttled) S.lyricThrottled else S.lyricSourceDownBody, actionLabel = S.retry, onAction = onRetry)
                        else -> LyricStatePanel(NexIcons.Search, S.lyricNoMatchTitle, S.lyricNoMatchBody(out.query, out.verified + out.noLyrics))
                    }
                }
            } else if (out.sourceUnavailable) {
                item(key = "ly_down_note") { LyricNote(S.lyricSourceDownTitle, actionLabel = S.retry, onAction = onRetry) }
            }
            if (full) {
                if (out.throttled) item(key = "ly_throttled") { LyricNote(S.lyricThrottled) }
                if (out.pending.isNotEmpty() && !state.offline) item(key = "ly_load_more") {
                    if (state.loadingMore) LyricLoadingRow(S.lyricCheckingMore)
                    else LyricNote(S.lyricUncheckedCount(out.pending.size), actionLabel = S.lyricLoadMore, onAction = onLoadMore)
                }
            }
        }
    }
}

/** Satu artis dari hasil pencarian: avatar dari lagu teratasnya, nama, dan jumlah lagu di hasil. Mengetuk = cari lagu artis itu. */
@Composable
fun ArtistResultRow(name: String, thumbnailUrl: String, songCount: Int, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(colors.card).border(1.dp, colors.border, CircleShape), contentAlignment = Alignment.Center) {
            if (thumbnailUrl.isNotBlank()) AsyncImage(model = thumbnailUrl, contentDescription = name, modifier = Modifier.size(52.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            else Icon(NexIcons.Person, null, tint = colors.textMuted, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = Typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(S.artistSongCount(songCount), style = Typography.bodySmall, color = colors.textMuted)
        }
    }
}
