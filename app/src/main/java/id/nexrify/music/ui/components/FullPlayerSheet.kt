package id.nexrify.music.ui.components

import id.nexrify.music.i18n.S
import id.nexrify.music.ui.icons.NexIcons
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.Player
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import id.nexrify.music.R
import id.nexrify.music.data.model.Track
import id.nexrify.music.data.poster.*
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import id.nexrify.music.viewmodel.MusicViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun FullPlayerSheet(
    track: Track,
    viewModel: MusicViewModel,
    isPlaying: Boolean,
    isLoading: Boolean = false,
    isShuffle: Boolean = false,
    repeatMode: Int = Player.REPEAT_MODE_OFF,
    onPlayPauseClick: () -> Unit,
    onSkipNextClick: () -> Unit,
    onSkipPreviousClick: () -> Unit,
    onShuffleClick: () -> Unit,
    onRepeatClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onDismiss: () -> Unit,
    /** Buka pencarian untuk nama artis (pemanggil menutup pemutar lalu membuka halaman cari). */
    onOpenArtist: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val currentLyrics by viewModel.currentLyrics.collectAsState()
    val isLoadingLyrics by viewModel.isLoadingLyrics.collectAsState()
    val audioDeviceState by viewModel.audioDeviceState.collectAsState()
    val playbackPositionMs by viewModel.playbackPosition.collectAsState()
    val durationMs by viewModel.duration.collectAsState()

    var showAddToPlaylist by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var isLyricsExpanded by remember { mutableStateOf(false) }
    var showSongComments by remember { mutableStateOf(false) }
    // Menu titik tiga (popover ala iPhone) + permintaan aksi cepat ke PlayerQuickActions
    var showMoreMenu by remember { mutableStateOf(false) }
    var showFullLyrics by remember { mutableStateOf(false) }
    var showEqualizer by remember { mutableStateOf(false) }
    var moreAnchor by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var quickRequest by remember { mutableStateOf<PlayerQuickRequest?>(null) }

    // Mode Pemutar: NORMAL (seperti foto ke-2) vs POSTER_LIVE (TikTok/Auralys Live Poster)
    var visualMode by remember { mutableStateOf(PlayerVisualMode.NORMAL) }
    var livePosterState by remember { mutableStateOf(PosterState(layout = PosterLayout.ORBIT)) }
    var customPhoto by remember { mutableStateOf<Bitmap?>(null) }
    var customCutout by remember { mutableStateOf<Bitmap?>(null) }
    var isCuttingBg by remember { mutableStateOf(false) }

    val colors = NexrifyAppTheme.colors
    val isGlass = NexrifyAppTheme.isGlass
    val isEn = S.english

    // Load cover bitmap untuk poster live
    val coverBitmap by produceState<Bitmap?>(null, track.id, track.highResThumbnailUrl) {
        value = runCatching {
            val req = ImageRequest.Builder(context)
                .data(track.highResThumbnailUrl)
                .size(1024)
                .allowHardware(false)
                .build()
            (context.imageLoader.execute(req) as? SuccessResult)?.drawable?.toBitmap()
        }.getOrNull()
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = runCatching {
                    val req = ImageRequest.Builder(context).data(uri).size(2048).allowHardware(false).build()
                    (context.imageLoader.execute(req) as? SuccessResult)?.drawable?.toBitmap()
                }.getOrNull() ?: return@launch
                customPhoto = bmp
                customCutout = null
                isCuttingBg = true
                try {
                    customCutout = BackgroundRemover.cut(bmp)
                } finally {
                    isCuttingBg = false
                }
            }
        }
    }

    val cdCollapse = S.cd("Collapse Player")
    val cdQueue = S.cd("Queue")

    // Bar atas: tutup, pilih gaya (Normal / Poster), antrian. Dipakai di dua mode supaya tidak ada tombol ganda.
    val topBar: @Composable (Modifier) -> Unit = { mod ->
        Row(
            modifier = mod
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerRoundButton(NexIcons.KeyboardArrowDown, cdCollapse, 28.dp, onDismiss)

            Row(
                modifier = Modifier
                    .then(
                        if (isGlass) Modifier.nexGlass(RoundedCornerShape(50), GlassLevel.Thick, material = true)
                        else Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.52f))
                            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                    )
                    .padding(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ModeTabPill(text = "Normal", selected = visualMode == PlayerVisualMode.NORMAL) {
                    visualMode = PlayerVisualMode.NORMAL
                }
                ModeTabPill(text = "Poster", selected = visualMode == PlayerVisualMode.POSTER_LIVE) {
                    visualMode = PlayerVisualMode.POSTER_LIVE
                }
            }

            PlayerRoundButton(NexIcons.QueueMusic, cdQueue, 20.dp) { showQueue = true }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(colors.background)) {
    NexAmbientBackdrop()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
    ) {
        // -------------------------------------------------------------
        // BAGIAN ATAS: sampul persegi rapi (Normal) atau poster live (Poster)
        // -------------------------------------------------------------
        if (visualMode == PlayerVisualMode.NORMAL) {
            val artShape = RoundedCornerShape(28.dp)
            Box(modifier = Modifier.fillMaxWidth()) {
                // Latar blur dari sampul yang sama, memudar ke warna latar
                AsyncImage(
                    model = track.highResThumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .matchParentSize()
                        .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(48.dp) else Modifier)
                        .alpha(0.4f),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    colors.background.copy(alpha = 0.55f),
                                    colors.background
                                )
                            )
                        )
                )
                Column(modifier = Modifier.fillMaxWidth()) {
                    topBar(Modifier)
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 36.dp)
                            .aspectRatio(1f)
                            .shadow(24.dp, artShape, clip = false)
                            .clip(artShape)
                            .background(colors.card)
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(track.highResThumbnailUrl)
                                .crossfade(true)
                                .build(),
                            contentDescription = track.title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(470.dp)
            ) {
                // GAYA POSTER LIVE (TIKTOK / AURALYS STYLE)
                val effectiveDur = if (durationMs > 0) durationMs else (track.durationSeconds * 1000L).coerceAtLeast(1L)
                val progress = (playbackPositionMs.toFloat() / effectiveDur.toFloat()).coerceIn(0f, 1f)
                val activeIdx = currentLyrics?.getCurrentLineIndex(playbackPositionMs) ?: -1
                val activeLine = if (activeIdx >= 0) currentLyrics?.lines?.getOrNull(activeIdx) else null

                // Volume sistem (STREAM_MUSIC) untuk slider volume di kartu poster; ikut berubah saat tombol volume HP ditekan.
                val audioManager = remember { context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager }
                fun readPosterVolume(): Float {
                    val mx = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    return audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / mx
                }
                var posterVolume by remember { mutableStateOf(readPosterVolume()) }
                var volumeDragging by remember { mutableStateOf(false) }
                // Ikut tombol volume HP lewat event perubahan volume, bukan polling tiap 400 ms.
                ObserveMusicVolume {
                    if (!volumeDragging) posterVolume = readPosterVolume()
                }
                // Nilai terbaru untuk penangan sentuh (blok pointerInput tidak dibuat ulang tiap recompose).
                val curDur by rememberUpdatedState(effectiveDur)
                val curPlay by rememberUpdatedState(onPlayPauseClick)
                val curNext by rememberUpdatedState(onSkipNextClick)
                val curPrev by rememberUpdatedState(onSkipPreviousClick)
                // Saat seek bar digeser, tampilkan posisi jari dulu; lagu baru dipindah saat jari dilepas.
                var seekPreview by remember { mutableStateOf<Float?>(null) }
                val shownProgress = seekPreview ?: progress
                val shownPosMs = (shownProgress * effectiveDur).toLong()

                val dynamicState = remember(
                    livePosterState, track.id, track.isFavorite, shownProgress,
                    playbackPositionMs, activeLine, posterVolume, effectiveDur
                ) {
                    livePosterState.copy(
                        likedIds = if (track.isFavorite) setOf(track.id) else emptySet(),
                        progressMap = mapOf(track.id to shownProgress),
                        elapsedTextMap = mapOf(track.id to formatMs(shownPosMs)),
                        remainingTextMap = mapOf(track.id to "-" + formatMs((effectiveDur - shownPosMs).coerceAtLeast(0L))),
                        volume = posterVolume,
                        activeLyricLine = activeLine?.text ?: track.title,
                        activeLyricTranslation = activeLine?.translation
                    )
                }

                val posterDrag = remember(track.id) { PosterDrag() }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.background),
                    contentAlignment = Alignment.Center
                ) {
                    PosterPreview(
                        request = PosterRequest(
                            dynamicState, listOf(track), listOf(coverBitmap), customPhoto, customCutout,
                            brand = false, isPlaying = isPlaying
                        ),
                        drag = posterDrag, width = 810, hdWidth = null,
                        modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(track.id) {
                                    // Satu penangan sentuh: kontrol di kartu (prev, play/pause, next, seek, volume),
                                    // selain itu geser, cubit, dan putar kartu seperti sebelumnya.
                                    val slop = viewConfiguration.touchSlop
                                    // Gambar poster mengisi kotak dengan ContentScale.Crop, jadi petakan sentuhan ke koordinat poster.
                                    fun toPoster(pos: androidx.compose.ui.geometry.Offset): Pair<Float, Float> {
                                        val sc = maxOf(size.width / PosterRenderer.BW, size.height / PosterRenderer.BH).coerceAtLeast(0.0001f)
                                        val ox = (size.width - PosterRenderer.BW * sc) / 2f
                                        val oy = (size.height - PosterRenderer.BH * sc) / 2f
                                        return ((pos.x - ox) / sc) to ((pos.y - oy) / sc)
                                    }
                                    fun applyValue(kind: PosterRenderer.Hit, frac: Float, commit: Boolean) {
                                        when (kind) {
                                            PosterRenderer.Hit.SEEK -> {
                                                if (commit) { viewModel.seekTo((frac * curDur).toLong()); seekPreview = null }
                                                else seekPreview = frac
                                            }
                                            PosterRenderer.Hit.VOLUME -> {
                                                val mx = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                                audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, (frac * mx).toInt().coerceIn(0, mx), 0)
                                                posterVolume = frac
                                                if (commit) volumeDragging = false
                                            }
                                            else -> {}
                                        }
                                    }
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val (dx, dy) = toPoster(down.position)
                                        val hit = PosterRenderer.hitTest(livePosterState, listOf(track), 0, dx, dy)
                                        if (hit != null && (hit.kind == PosterRenderer.Hit.SEEK || hit.kind == PosterRenderer.Hit.VOLUME)) {
                                            // Slider: ikuti jari sampai dilepas, walau jari keluar dari garis slider.
                                            down.consume()
                                            if (hit.kind == PosterRenderer.Hit.VOLUME) volumeDragging = true
                                            applyValue(hit.kind, hit.frac, commit = false)
                                            var last = hit.frac
                                            while (true) {
                                                val ev = awaitPointerEvent()
                                                val ch = ev.changes.firstOrNull() ?: break
                                                val (mx2, my2) = toPoster(ch.position)
                                                val q = PosterRenderer.cardLocal(livePosterState, listOf(track), 0, mx2, my2)
                                                if (q != null) last = PosterRenderer.fracOf(hit.kind, q[0])
                                                ch.consume()
                                                if (!ch.pressed) break
                                                applyValue(hit.kind, last, commit = false)
                                            }
                                            applyValue(hit.kind, last, commit = true)
                                        } else if (hit != null) {
                                            // Tombol: dianggap ketukan kalau jari tidak bergeser jauh.
                                            down.consume()
                                            var moved = false
                                            while (true) {
                                                val ev = awaitPointerEvent()
                                                val ch = ev.changes.firstOrNull() ?: break
                                                if ((ch.position - down.position).getDistance() > slop) moved = true
                                                ch.consume()
                                                if (!ch.pressed) break
                                            }
                                            if (!moved) when (hit.kind) {
                                                PosterRenderer.Hit.PREV -> curPrev()
                                                PosterRenderer.Hit.PLAY -> curPlay()
                                                PosterRenderer.Hit.NEXT -> curNext()
                                                else -> {}
                                            }
                                        } else {
                                            // Bukan kontrol: satu jari menggeser (tanpa render ulang), dua jari ukuran dan putar.
                                            val start = livePosterState.adj[track.id] ?: CardAdj()
                                            var sizeF = start.size.toFloat()
                                            var rotF = start.rot.toFloat()
                                            var travel = androidx.compose.ui.geometry.Offset.Zero
                                            var pinched = false
                                            do {
                                                val ev = awaitPointerEvent()
                                                if (ev.changes.any { it.isConsumed }) break
                                                val pan = ev.calculatePan()
                                                val sc = maxOf(size.width / PosterRenderer.BW, size.height / PosterRenderer.BH).coerceAtLeast(0.0001f)
                                                if (ev.changes.count { it.pressed } > 1) {
                                                    if (!pinched && posterDrag.id != null && !posterDrag.released) livePosterState = posterDrag.end(livePosterState)
                                                    pinched = true
                                                    sizeF = (sizeF * ev.calculateZoom()).coerceIn(55f, 165f)
                                                    rotF = (rotF + ev.calculateRotation()).coerceIn(-45f, 45f)
                                                    val o = livePosterState.offsets[track.id] ?: (0f to 0f)
                                                    livePosterState = livePosterState.copy(
                                                        offsets = livePosterState.offsets + (track.id to (o.first + pan.x / sc to o.second + pan.y / sc)),
                                                        adj = livePosterState.adj + (track.id to start.copy(size = sizeF.toInt(), rot = rotF.toInt()))
                                                    )
                                                } else if (!pinched) {
                                                    travel += pan
                                                    if (posterDrag.id != null && !posterDrag.released) posterDrag.delta += pan / sc
                                                    else if (travel.getDistance() > slop) { posterDrag.begin(track.id); posterDrag.delta = travel / sc }
                                                    else continue
                                                }
                                                ev.changes.forEach { if (it.positionChanged()) it.consume() }
                                            } while (ev.changes.any { it.pressed })
                                            if (posterDrag.id != null && !posterDrag.released) livePosterState = posterDrag.end(livePosterState)
                                        }
                                    }
                                }
                    )

                    // Gradient bawah agar menyatu dengan panel kontrol pemutar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, colors.background)
                                )
                            )
                    )

                    // Toolbar mini khusus Gaya Poster (Foto, Kaca, Lirik, Rapikan)
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.58f))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PosterMiniPill(
                            label = if (isCuttingBg) "..." else if (customPhoto == null) (if (isEn) "Photo" else "Foto") else (if (isEn) "Change" else "Ganti Foto"),
                            active = customPhoto != null
                        ) { photoPicker.launch("image/*") }

                        PosterMiniPill(
                            label = when (livePosterState.glass) {
                                GlassType.SMOKE -> if (isEn) "Smoke" else "Kaca"
                                GlassType.CLEAR -> if (isEn) "Clear" else "Bening"
                                GlassType.MILK -> if (isEn) "Milk" else "Susu"
                                GlassType.DARK -> if (isEn) "Dark" else "Gelap"
                            },
                            active = false
                        ) {
                            val next = GlassType.entries[(livePosterState.glass.ordinal + 1) % GlassType.entries.size]
                            livePosterState = livePosterState.copy(glass = next)
                        }

                        PosterMiniPill(
                            label = if (isEn) "Lyrics" else "Lirik",
                            active = livePosterState.showLyricsOnPoster
                        ) {
                            livePosterState = livePosterState.copy(showLyricsOnPoster = !livePosterState.showLyricsOnPoster)
                        }

                        PosterMiniPill(
                            label = if (isEn) "Center" else "Rapikan",
                            active = false
                        ) {
                            livePosterState = livePosterState.tidy()
                        }
                    }
                }

                topBar(Modifier.align(Alignment.TopCenter))
            }
        }

        // -------------------------------------------------------------
        // KONTROL UTAMA
        // -------------------------------------------------------------
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = Typography.headlineMedium.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = track.artist,
                        style = Typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = onFavoriteClick, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (track.isFavorite) NexIcons.Favorite else NexIcons.FavoriteBorder,
                        contentDescription = S.cd("Favorite"),
                        tint = if (track.isFavorite) Color(0xFFFF3B30) else colors.textMuted,
                        modifier = Modifier.size(28.dp)
                    )
                }

                IconButton(
                    onClick = { showMoreMenu = true },
                    modifier = Modifier
                        .size(44.dp)
                        .onGloballyPositioned { c ->
                            val p = c.positionInRoot()
                            moreAnchor = androidx.compose.ui.geometry.Offset(p.x + c.size.width / 2f, p.y + c.size.height / 2f)
                        }
                ) {
                    Icon(
                        imageVector = NexIcons.MoreHoriz,
                        contentDescription = S.menuMore,
                        tint = colors.textMuted,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isGlass) Modifier
                            .nexGlass(RoundedCornerShape(32.dp), GlassLevel.Regular, floating = true, material = true, fixedDarkContent = false)
                            .glassTouchLight()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                        else Modifier
                    )
            ) {
            PlayerScrubber(viewModel = viewModel, track = track)

            Spacer(modifier = Modifier.height(if (isGlass) 10.dp else 14.dp))

            // Transport: acak, sebelumnya, putar/jeda, berikutnya, ulang
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onShuffleClick, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = NexIcons.Shuffle,
                        contentDescription = S.cd("Shuffle"),
                        tint = if (isShuffle) colors.textPrimary else colors.textSecondary.copy(alpha = 0.4f),
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(onClick = onSkipPreviousClick, modifier = Modifier.size(52.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_nexrify_rewind),
                        contentDescription = S.cd("Previous Track"),
                        tint = colors.textPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(colors.textPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(color = colors.background, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
                    } else {
                        IconButton(onClick = onPlayPauseClick, modifier = Modifier.size(72.dp)) {
                            Icon(
                                painter = if (isPlaying) painterResource(R.drawable.ic_nexrify_pause) else painterResource(R.drawable.ic_nexrify_play),
                                contentDescription = if (isPlaying) S.cd("Pause") else S.cd("Play"),
                                tint = colors.background,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                }

                IconButton(onClick = onSkipNextClick, modifier = Modifier.size(52.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_nexrify_fast_forward),
                        contentDescription = S.cd("Next Track"),
                        tint = colors.textPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }

                IconButton(onClick = onRepeatClick, modifier = Modifier.size(44.dp)) {
                    val icon = if (repeatMode == Player.REPEAT_MODE_ONE) NexIcons.RepeatOne else NexIcons.Repeat
                    val tint = if (repeatMode != Player.REPEAT_MODE_OFF) colors.textPrimary else colors.textSecondary.copy(alpha = 0.4f)
                    Icon(imageVector = icon, contentDescription = S.cd("Repeat"), tint = tint, modifier = Modifier.size(22.dp))
                }
            }

            Spacer(modifier = Modifier.height(if (isGlass) 8.dp else 12.dp))
            // Volume musik sistem (tipis, menebal saat disentuh)
            PlayerVolumeRow()
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Pemilih output audio (speaker / headset / Bluetooth)
            Row(
                modifier = Modifier
                    .nexGlass(RoundedCornerShape(20.dp), GlassLevel.Thin)
                    .clickable { viewModel.openAudioOutputSettings() }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val icon = when (audioDeviceState.iconType) {
                    id.nexrify.music.data.audio.OutputType.WIRED -> NexIcons.Headphones
                    id.nexrify.music.data.audio.OutputType.BLUETOOTH -> NexIcons.BluetoothAudio
                    id.nexrify.music.data.audio.OutputType.SPEAKER -> NexIcons.VolumeUp
                }
                Icon(
                    imageVector = icon,
                    contentDescription = S.cd("Audio Output"),
                    tint = colors.textPrimary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = S.deviceLabel(audioDeviceState.title),
                    style = Typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Satu-satunya deretan aksi: playlist, unduh, timer tidur, kecepatan, bagikan
            PlayerQuickActions(
                track = track,
                viewModel = viewModel,
                onAddToPlaylist = { showAddToPlaylist = true },
                request = quickRequest,
                onRequestHandled = { quickRequest = null },
                showRow = false
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Lirik
            val hasLyrics = currentLyrics != null && currentLyrics!!.lines.isNotEmpty() &&
                    currentLyrics!!.lines.none { it.text.trim().equals("null", ignoreCase = true) }

            run {
                val lyricsHeight = if (!hasLyrics && !isLoadingLyrics) 150.dp else if (isLyricsExpanded) 380.dp else 185.dp
                SyncedLyricsView(
                    lyricsData = currentLyrics,
                    isLoading = isLoadingLyrics,
                    onRetry = { viewModel.retryLyrics() },
                    playbackPositionFlow = viewModel.playbackPosition,
                    onSeekTo = { viewModel.seekTo(it) },
                    onOpenFull = { showFullLyrics = true },
                    isExpanded = isLyricsExpanded,
                    onExpandToggle = {
                        isLyricsExpanded = !isLyricsExpanded
                        if (isLyricsExpanded) {
                            scope.launch { scrollState.animateScrollTo(scrollState.maxValue) }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(lyricsHeight)
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
    // Halaman lirik layar penuh (masuk dari bawah, keluar ke bawah)
    androidx.compose.animation.AnimatedVisibility(
        visible = showFullLyrics,
        enter = androidx.compose.animation.slideInVertically(
            animationSpec = androidx.compose.animation.core.tween(380, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f))
        ) { it } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)),
        exit = androidx.compose.animation.slideOutVertically(
            animationSpec = androidx.compose.animation.core.tween(280, easing = androidx.compose.animation.core.FastOutLinearInEasing)
        ) { it } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(220))
    ) {
        FullLyricsScreen(
            viewModel = viewModel,
            track = track,
            lyricsData = currentLyrics,
            isLoading = isLoadingLyrics,
            isPlaying = isPlaying,
            onPlayPause = onPlayPauseClick,
            onPrevious = onSkipPreviousClick,
            onNext = onSkipNextClick,
            onClose = { showFullLyrics = false }
        )
    }
    PlayerMoreMenu(
        visible = showMoreMenu,
        anchor = moreAnchor,
        track = track,
        viewModel = viewModel,
        onDismiss = { showMoreMenu = false },
        onFavorite = onFavoriteClick,
        onAddToPlaylist = { showAddToPlaylist = true },
        onQuick = { quickRequest = it },
        onPoster = {
            visualMode = PlayerVisualMode.POSTER_LIVE
            scope.launch { scrollState.animateScrollTo(0) }
        },
        onTogether = { id.nexrify.music.data.mubar.MubarManager.getInstance().openSheet() },
        onComments = { showSongComments = true },
        onOpenArtist = { onOpenArtist(track.artist) },
        onEqualizer = { showEqualizer = true },
        onCopyLink = {
            runCatching {
                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("link", track.url))
                // Di dalam event handler (bukan composable): pakai currentStrings(), bukan S.
                val st = id.nexrify.music.i18n.currentStrings()
                NexNotifier.success(st.menuLinkCopied, st.menuCopyLink)
            }
        }
    )
    }

    if (showEqualizer) {
        EqualizerSheet(onDismiss = { showEqualizer = false })
    }

    if (showAddToPlaylist) {
        AddToPlaylistDialog(
            track = track,
            viewModel = viewModel,
            onDismiss = { showAddToPlaylist = false }
        )
    }

    if (showQueue) {
        QueueSheet(viewModel = viewModel, onDismiss = { showQueue = false })
    }

    if (showSongComments) {
        SongCommentsSheet(track = track, onDismiss = { showSongComments = false })
    }
}

@Composable
private fun PlayerRoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, iconSize: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(if (NexrifyAppTheme.isGlass) 40.dp else 38.dp)
            .then(
                if (NexrifyAppTheme.isGlass) Modifier.nexGlass(CircleShape, GlassLevel.Thick, material = true)
                else Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
            )
    ) {
        Icon(imageVector = icon, contentDescription = desc, tint = Color.White, modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun ModeTabPill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = Typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
            color = if (selected) Color.Black else Color.White.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun PosterMiniPill(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) Color.White else Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = Typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = if (active) Color.Black else Color.White
        )
    }
}

@Composable
fun PlayerScrubber(
    viewModel: MusicViewModel,
    track: Track,
    modifier: Modifier = Modifier
) {
    val currentPositionMs by viewModel.playbackPosition.collectAsState()
    val durationMs by viewModel.duration.collectAsState()

    val effectiveDuration = if (durationMs > 0) durationMs else (track.durationSeconds * 1000L).coerceAtLeast(1L)
    val progress = if (effectiveDuration > 0) {
        (currentPositionMs.toFloat() / effectiveDuration.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val currentFormatted = formatMs(currentPositionMs)
    val totalFormatted = formatMs(effectiveDuration)

    val colors = NexrifyAppTheme.colors

    Column(modifier = modifier.fillMaxWidth()) {
        Slider(
            value = progress,
            onValueChange = { newProgress ->
                viewModel.seekTo((newProgress * effectiveDuration).toLong())
            },
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.border.copy(alpha = 0.72f)
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = currentFormatted, style = Typography.bodyMedium, color = colors.textSecondary)
            Text(text = totalFormatted, style = Typography.bodyMedium, color = colors.textSecondary)
        }
    }
}

private fun formatMs(ms: Long): String {
    if (ms <= 0) return "00:00"
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}
