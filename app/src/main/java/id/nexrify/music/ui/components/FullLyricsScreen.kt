package id.nexrify.music.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import id.nexrify.music.R
import id.nexrify.music.data.lyrics.LyricsData
import id.nexrify.music.data.model.Track
import id.nexrify.music.i18n.S
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import id.nexrify.music.viewmodel.MusicViewModel

/**
 * Halaman lirik layar penuh ala Spotify: latar sampul yang diburamkan, lirik besar di tengah
 * yang bergulir mengikuti lagu (baris aktif terang, lainnya redup), ketuk baris untuk melompat,
 * dan kontrol putar ringkas di bawah.
 */
@Composable
fun FullLyricsScreen(
    viewModel: MusicViewModel,
    track: Track,
    lyricsData: LyricsData?,
    isLoading: Boolean,
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    val colors = NexrifyAppTheme.colors
    val positionMs by viewModel.playbackPosition.collectAsState()
    var showTranslation by remember { mutableStateOf(true) }
    var viewportHeight by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()

    val synced = lyricsData?.isSynced == true
    val activeIndex by remember(lyricsData) {
        derivedStateOf { lyricsData?.getCurrentLineIndex(positionMs) ?: -1 }
    }
    val hasTranslation = lyricsData?.lines?.any { it.translation != null } == true

    // Baris aktif dijaga di sekitar sepertiga atas layar.
    LaunchedEffect(activeIndex, viewportHeight, lyricsData?.trackId) {
        if (activeIndex >= 0 && viewportHeight > 0 && !listState.isScrollInProgress) {
            try {
                listState.animateScrollToItem(activeIndex, scrollOffset = -(viewportHeight * 0.26f).toInt())
            } catch (_: Exception) {
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        // Latar: sampul diburamkan + peredam gelap agar teks putih selalu terbaca.
        AsyncImage(
            model = track.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(64.dp)
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.50f), Color.Black.copy(alpha = 0.86f))))
        )

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // Bar atas: tutup, judul + artis, terjemahan
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(NexIcons.KeyboardArrowDown, contentDescription = S.cd("Collapse"), tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        track.title,
                        style = Typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        track.artist,
                        style = Typography.bodyMedium.copy(fontSize = 12.sp),
                        color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (hasTranslation) {
                    IconButton(onClick = { showTranslation = !showTranslation }, modifier = Modifier.size(48.dp)) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (showTranslation) Color.White else Color.White.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                NexIcons.Translate, contentDescription = S.cd("Translate"),
                                tint = if (showTranslation) Color.Black else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.width(48.dp))
                }
            }

            // Isi lirik
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { viewportHeight = it.height },
                contentAlignment = Alignment.Center
            ) {
                when {
                    isLoading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(32.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(S.loadingLyrics, style = Typography.bodyMedium, color = Color.White.copy(alpha = 0.7f))
                    }
                    lyricsData == null || lyricsData.lines.isEmpty() -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(S.noLyrics, style = Typography.bodyLarge, color = Color.White.copy(alpha = 0.75f))
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                                .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                                .clickable { viewModel.retryLyrics() }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(NexIcons.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(S.retryLyrics, style = Typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                        }
                    }
                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp)
                    ) {
                        itemsIndexed(
                            items = lyricsData.lines,
                            key = { index, line -> "${line.timeMs}_$index" }
                        ) { index, line ->
                            val isActive = synced && index == activeIndex
                            val lineColor by animateColorAsState(
                                targetValue = when {
                                    !synced -> Color.White.copy(alpha = 0.92f)
                                    isActive -> Color.White
                                    index < activeIndex -> Color.White.copy(alpha = 0.34f)
                                    else -> Color.White.copy(alpha = 0.46f)
                                },
                                animationSpec = tween(260),
                                label = "fullLyricColor"
                            )
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = synced && line.timeMs >= 0) { viewModel.seekTo(line.timeMs) }
                                    .padding(vertical = 2.dp)
                            ) {
                                Text(
                                    text = line.text,
                                    style = Typography.headlineMedium,
                                    fontSize = 27.sp,
                                    lineHeight = 34.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = lineColor
                                )
                                if (showTranslation && line.translation != null) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = line.translation!!,
                                        style = Typography.bodyMedium,
                                        fontSize = 16.sp,
                                        lineHeight = 22.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = lineColor.copy(alpha = lineColor.alpha * 0.8f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Kontrol bawah: seek bar + sebelumnya / putar / berikutnya
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                    .padding(horizontal = 24.dp)
                    .padding(top = 8.dp, bottom = 12.dp)
            ) {
                PlayerScrubber(viewModel = viewModel, track = track)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onPrevious, modifier = Modifier.size(52.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_nexrify_rewind),
                            contentDescription = S.cd("Previous Track"),
                            tint = Color.White, modifier = Modifier.size(30.dp)
                        )
                    }
                    Box(
                        Modifier.size(64.dp).clip(CircleShape).background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(onClick = onPlayPause, modifier = Modifier.size(64.dp)) {
                            Icon(
                                painter = if (isPlaying) painterResource(R.drawable.ic_nexrify_pause) else painterResource(R.drawable.ic_nexrify_play),
                                contentDescription = if (isPlaying) S.cd("Pause") else S.cd("Play"),
                                tint = Color.Black, modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_nexrify_fast_forward),
                            contentDescription = S.cd("Next Track"),
                            tint = Color.White, modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }
        }
    }
}
