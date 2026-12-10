package id.nexrify.music.ui.screens

import id.nexrify.music.ui.components.NexAlertDialog
import id.nexrify.music.i18n.S

import id.nexrify.music.ui.icons.NexIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import id.nexrify.music.data.model.Track
import id.nexrify.music.data.playlist.Playlist
import id.nexrify.music.ui.components.AddToPlaylistDialog
import id.nexrify.music.ui.components.GlassLevel
import id.nexrify.music.ui.components.LibrarySearchField
import id.nexrify.music.ui.components.nexGlass
import id.nexrify.music.ui.components.SearchNoResult
import id.nexrify.music.ui.components.matchesQuery
import id.nexrify.music.ui.components.matchesText
import id.nexrify.music.ui.components.TrackItem
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import id.nexrify.music.viewmodel.MusicViewModel

@Composable
fun LibraryScreen(
    viewModel: MusicViewModel,
    modifier: Modifier = Modifier
) {
    val favorites by viewModel.favorites.collectAsState()
    val watchLater by viewModel.watchLaterTracks.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val isLoadingTrack by viewModel.isLoadingTrack.collectAsState()
    val currentTrack by viewModel.currentTrack.collectAsState()
    val currentAccount by viewModel.authState.collectAsState()

    var selectedTab by rememberSaveable { mutableStateOf(0) } // 0: Liked Songs, 1: Playlists, 2: Offline, 3: Putar Nanti
    val openOffline by viewModel.openOfflineTab.collectAsState()
    androidx.compose.runtime.LaunchedEffect(openOffline) {
        if (openOffline) {
            selectedTab = 2
            viewModel.consumeOfflineTab()
        }
    }
    var selectedPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var posterStep by remember { mutableStateOf(0) } // 0 tidak ada, 1 pilih lagu, 2 editor
    var posterTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(selectedTab) { query = "" }
    var trackForPlaylist by remember { mutableStateOf<Track?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showSpotifyImport by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    val colors = NexrifyAppTheme.colors
    val selectedPlaylist = playlists.firstOrNull { it.id == selectedPlaylistId }

    // Tombol kembali sistem/gesture saat di dalam playlist: tutup detail playlist saja, tetap di Library (tidak lompat ke Home).
    BackHandler(enabled = selectedPlaylistId != null) { selectedPlaylistId = null }
    // Picker dan editor poster: sembunyikan mini player yang menutupi daftar dan panel pengaturan.
    androidx.compose.runtime.DisposableEffect(posterStep != 0) {
        id.nexrify.music.ui.components.PlayerChrome.hideMiniPlayer.value = posterStep != 0
        onDispose { id.nexrify.music.ui.components.PlayerChrome.hideMiniPlayer.value = false }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 16.dp)
    ) {
        if (selectedPlaylist != null) {
            // Playlist Detail View
            if (posterStep == 1) {
                id.nexrify.music.ui.screens.PosterSongPicker(
                    playlist = selectedPlaylist,
                    onBack = { posterStep = 0 },
                    onNext = { posterTracks = it; posterStep = 2 }
                )
            } else if (posterStep == 2) {
                id.nexrify.music.ui.screens.PosterScreen(playlist = selectedPlaylist, initial = posterTracks, onBack = { posterStep = 1 })
            } else PlaylistDetailView(
                playlist = selectedPlaylist,
                viewModel = viewModel,
                currentTrack = currentTrack,
                isLoadingTrack = isLoadingTrack,
                onBack = { selectedPlaylistId = null },
                onAddTrackClick = { trackForPlaylist = it },
                onMakePoster = { posterStep = 1 }
            )
        } else {
            val tabLabels = listOf(S.likedSongs, S.playlistsTab(playlists.size), S.offlineTab, S.watchLaterTab)
            val countLine = when (selectedTab) {
                0 -> S.likedCount(favorites.size)
                1 -> S.playlistCount(playlists.size)
                else -> S.offlineTitle
            }
            val searchHint = when (selectedTab) {
                0 -> S.searchLikedHint
                1 -> S.searchPlaylistsHint
                else -> S.searchOfflineHint
            }

            val isGlass = false
            val headerBlock: @Composable () -> Unit = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (isGlass) 20.dp else 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = S.library,
                            style = Typography.headlineLarge,
                            color = colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = countLine,
                            style = Typography.bodyMedium,
                            color = colors.textMuted
                        )
                    }
                }
            }

            // Tab berbentuk segmen kaca: satu kapsul, pilihan aktif menyala dengan aksen.
            val pillsBlock: @Composable () -> Unit = {
              if (!isGlass) {
                // NORMAL (tata letak ori): pil terpisah yang bisa digeser, aktif = terisi penuh.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tabLabels.forEachIndexed { index, label ->
                        val sel = selectedTab == index
                        val pillShape = RoundedCornerShape(20.dp)
                        Box(
                            modifier = Modifier
                                .clip(pillShape)
                                .background(if (sel) colors.accent else colors.card)
                                .border(1.dp, if (sel) colors.accent else colors.border, pillShape)
                                .clickable { selectedTab = index }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = Typography.labelMedium.copy(fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium),
                                color = if (sel) colors.background else colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
              } else {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth()
                        .nexGlass(RoundedCornerShape(24.dp), GlassLevel.Regular)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    tabLabels.forEachIndexed { index, label ->
                        val sel = selectedTab == index
                        val pillShape = RoundedCornerShape(20.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .then(
                                    if (sel) Modifier.nexGlass(pillShape, GlassLevel.Thick, tint = colors.accent)
                                    else Modifier.clip(pillShape)
                                )
                                .clickable { selectedTab = index }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = Typography.labelMedium.copy(fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium),
                                color = if (sel) colors.accent else colors.textSecondary,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                    }
                }
              }
            }

            val searchBlock: @Composable () -> Unit = {
                LibrarySearchField(
                    value = query,
                    onValueChange = { query = it },
                    hint = searchHint,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            headerBlock()
            Spacer(modifier = Modifier.height(14.dp))
            pillsBlock()
            Spacer(modifier = Modifier.height(12.dp))
            searchBlock()
            Spacer(modifier = Modifier.height(10.dp))

            if (selectedTab == 0) {
                // Tab 0: Liked Songs
                if (favorites.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = NexIcons.LibraryMusic,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(56.dp)
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = S.libraryEmpty,
                                style = Typography.titleMedium,
                                color = colors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = S.libraryEmptyHint,
                                style = Typography.bodyMedium,
                                color = colors.textMuted
                            )
                        }
                    }
                } else {
                    val shownFavorites = remember(favorites, query) { favorites.filter { it.matchesQuery(query) } }
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (shownFavorites.isEmpty()) {
                            item { SearchNoResult(query = query) }
                        }
                        items(shownFavorites, key = { it.id }, contentType = { "track" }) { track ->
                            TrackItem(
                                track = track,
                                isPlaying = currentTrack?.id == track.id,
                                isLoading = isLoadingTrack && currentTrack?.id == track.id,
                                onClick = { viewModel.playTrack(track, shownFavorites) },
                                onFavoriteClick = { viewModel.toggleFavorite(track) },
                                onMoreClick = { trackForPlaylist = track }
                            )
                        }
                        item {
                            Spacer(modifier = Modifier.height(100.dp + id.nexrify.music.ui.components.LocalContentBottomInset.current))
                        }
                    }
                }
            } else if (selectedTab == 2) {
                OfflineTab(viewModel = viewModel, query = query)
            } else if (selectedTab == 3) {
                // Tab 3: Putar Nanti
                if (watchLater.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(NexIcons.Timer, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(56.dp))
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(S.watchLaterEmpty, style = Typography.titleMedium, color = colors.textPrimary)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(S.watchLaterEmptyHint, style = Typography.bodyMedium, color = colors.textMuted)
                        }
                    }
                } else {
                    val shownLater = remember(watchLater, query) { watchLater.filter { it.matchesQuery(query) } }
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (query.isBlank()) item(key = "later_actions") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier.weight(1f).nexGlass(RoundedCornerShape(18.dp), GlassLevel.Regular, tint = colors.accent)
                                        .clickable { viewModel.playWatchLater() }.padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) { Text(S.playAll, color = colors.accent, fontWeight = FontWeight.Bold) }
                                Box(
                                    modifier = Modifier.weight(1f).nexGlass(RoundedCornerShape(18.dp), GlassLevel.Regular)
                                        .clickable { viewModel.playWatchLater(shuffle = true) }.padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) { Text(S.shuffle, color = colors.textPrimary, fontWeight = FontWeight.Bold) }
                            }
                        }
                        if (shownLater.isEmpty()) {
                            item { SearchNoResult(query = query) }
                        }
                        items(shownLater, key = { "later_" + it.id }, contentType = { "track" }) { track ->
                            TrackItem(
                                track = track.copy(isFavorite = favorites.any { it.id == track.id }),
                                isPlaying = currentTrack?.id == track.id,
                                isLoading = isLoadingTrack && currentTrack?.id == track.id,
                                onClick = { viewModel.playWatchLater(startTrack = track) },
                                onFavoriteClick = { viewModel.toggleFavorite(track) },
                                onMoreClick = { trackForPlaylist = track }
                            )
                        }
                        item { Spacer(modifier = Modifier.height(100.dp + id.nexrify.music.ui.components.LocalContentBottomInset.current)) }
                    }
                }
            } else {
                // Tab 1: Playlists
                val shownPlaylists = remember(playlists, query) {
                    if (query.isBlank()) playlists
                    else playlists.filter { pl ->
                        matchesText(query, pl.name) || pl.tracks.any { it.matchesQuery(query) }
                    }
                }
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    if (query.isBlank()) item {
                        // Button to create new playlist
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .nexGlass(RoundedCornerShape(12.dp), GlassLevel.Thin)
                                .clickable { showCreateDialog = true }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = NexIcons.Add,
                                    contentDescription = S.cd("New Playlist"),
                                    tint = colors.background,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = S.newPlaylist,
                                    style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = S.newPlaylistHint,
                                    style = Typography.bodySmall,
                                    color = colors.textMuted
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .nexGlass(RoundedCornerShape(12.dp), GlassLevel.Thin)
                                .clickable { showSpotifyImport = true }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(40.dp).clip(CircleShape).background(colors.accent),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = NexIcons.Download,
                                    contentDescription = S.importSpotify,
                                    tint = colors.background,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = S.importSpotify,
                                    style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = S.importSpotifyHint,
                                    style = Typography.bodySmall,
                                    color = colors.textMuted
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (query.isNotBlank() && shownPlaylists.isEmpty()) {
                        item { SearchNoResult(query = query) }
                    } else if (playlists.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = NexIcons.QueueMusic,
                                        contentDescription = null,
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(52.dp)
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = S.noPlaylistTitle,
                                        style = Typography.titleMedium,
                                        color = colors.textPrimary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = S.noPlaylistHint,
                                        style = Typography.bodyMedium,
                                        color = colors.textMuted
                                    )
                                }
                            }
                        }
                    } else {
                        items(shownPlaylists, key = { it.id }) { playlist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.card)
                                    .clickable { selectedPlaylistId = playlist.id }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PlaylistCollageIcon(playlist = playlist, size = 52)
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${playlist.tracks.size} lagu",
                                        style = Typography.bodySmall,
                                        color = colors.textMuted
                                    )
                                }
                                IconButton(onClick = {
                                    viewModel.deletePlaylist(playlist.id)
                                    id.nexrify.music.i18n.currentStrings().let {
                                        id.nexrify.music.ui.components.NexNotifier.info(it.notePlaylistDeleted(playlist.name), it.notePlaylistDeletedTitle)
                                    }
                                }) {
                                    Icon(
                                        imageVector = NexIcons.DeleteOutline,
                                        contentDescription = S.cd("Delete"),
                                        tint = colors.textMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(100.dp + id.nexrify.music.ui.components.LocalContentBottomInset.current))
                    }
                }
            }
        }
    }

    if (showSpotifyImport) {
        id.nexrify.music.ui.components.SpotifyImportDialog(
            viewModel = viewModel,
            onDismiss = { showSpotifyImport = false },
            onOpenPlaylist = { selectedPlaylistId = it }
        )
    }

    if (showCreateDialog) {
        NexAlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = {
                Text(
                    text = S.namePlaylist,
                    style = Typography.titleLarge,
                    color = colors.textPrimary
                )
            },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    placeholder = { Text(S.playlistNameExample, color = colors.textMuted) },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.card,
                        unfocusedContainerColor = colors.card,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        cursorColor = colors.textPrimary,
                        focusedIndicatorColor = colors.accent,
                        unfocusedIndicatorColor = colors.border
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            val created = viewModel.createPlaylist(newPlaylistName.trim())
                            selectedPlaylistId = created.id
                            newPlaylistName = ""
                            showCreateDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.background
                    )
                ) {
                    Text(S.create)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text(S.cancel, color = colors.textMuted)
                }
            },
            containerColor = colors.background
        )
    }

    if (trackForPlaylist != null) {
        AddToPlaylistDialog(
            track = trackForPlaylist!!,
            viewModel = viewModel,
            onDismiss = { trackForPlaylist = null }
        )
    }
}

/** Model gambar untuk sampul playlist, atau null kalau kosong/filenya hilang (mis. akun dipakai di HP lain). */
private fun usablePlaylistCover(url: String): Any? {
    val u = url.trim()
    if (u.isEmpty()) return null
    if (u.startsWith("http://") || u.startsWith("https://") || u.startsWith("data:image/")) return u
    if (u.startsWith("file://")) {
        val f = java.io.File(u.removePrefix("file://"))
        return if (f.exists()) f else null
    }
    return null
}

@Composable
fun PlaylistCollageIcon(playlist: Playlist, size: Int = 50) {
    val colors = NexrifyAppTheme.colors
    val tracks = playlist.tracks
    val cover = remember(playlist.coverUrl) { usablePlaylistCover(playlist.coverUrl) }

    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.border),
        contentAlignment = Alignment.Center
    ) {
        if (cover != null) {
            AsyncImage(
                model = cover,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else if (tracks.size >= 4) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.weight(1f)) {
                    AsyncImage(
                        model = tracks[0].highResThumbnailUrl,
                        contentDescription = null,
                        modifier = Modifier.weight(1f).fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    AsyncImage(
                        model = tracks[1].highResThumbnailUrl,
                        contentDescription = null,
                        modifier = Modifier.weight(1f).fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
                Row(modifier = Modifier.weight(1f)) {
                    AsyncImage(
                        model = tracks[2].highResThumbnailUrl,
                        contentDescription = null,
                        modifier = Modifier.weight(1f).fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    AsyncImage(
                        model = tracks[3].highResThumbnailUrl,
                        contentDescription = null,
                        modifier = Modifier.weight(1f).fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
            }
        } else if (tracks.isNotEmpty()) {
            AsyncImage(
                model = tracks[0].highResThumbnailUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Icon(
                imageVector = NexIcons.QueueMusic,
                contentDescription = null,
                tint = colors.textPrimary,
                modifier = Modifier.size((size * 0.5).dp)
            )
        }
    }
}

@Composable
fun PlaylistDetailView(
    playlist: Playlist,
    viewModel: MusicViewModel,
    currentTrack: Track?,
    isLoadingTrack: Boolean,
    onBack: () -> Unit,
    onAddTrackClick: (Track) -> Unit,
    onMakePoster: () -> Unit = {}
) {
    val colors = NexrifyAppTheme.colors
    var trackQuery by rememberSaveable { mutableStateOf("") }
    val shownTracks = remember(playlist.tracks, trackQuery) { playlist.tracks.filter { it.matchesQuery(trackQuery) } }
    var showCoverMenu by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    val coverScope = androidx.compose.runtime.rememberCoroutineScope()
    val coverPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) coverScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            viewModel.saveCoverFromUri(playlist.id, uri)?.let { viewModel.setPlaylistCover(playlist.id, it) }
        }
    }

    if (showShare) {
        id.nexrify.music.ui.components.SharePlaylistDialog(
            playlist = playlist,
            viewModel = viewModel,
            onDismiss = { showShare = false }
        )
    }

    if (showCoverMenu) {
        id.nexrify.music.ui.components.NexDialogCard(
            icon = NexIcons.ImagePick,
            title = S.coverTitle,
            onDismiss = { showCoverMenu = false }
        ) {
            Text(S.coverHint, style = Typography.bodyMedium, color = colors.textMuted)
            Spacer(modifier = Modifier.height(18.dp))
            Button(
                onClick = { showCoverMenu = false; coverPicker.launch("image/*") },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.background)
            ) { Text(S.coverPick, fontWeight = FontWeight.Bold) }
            if (playlist.coverUrl.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                androidx.compose.material3.OutlinedButton(
                    onClick = { showCoverMenu = false; viewModel.setPlaylistCover(playlist.id, "") },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, colors.border)
                ) { Text(S.coverUseCollage, color = colors.textSecondary, fontWeight = FontWeight.SemiBold) }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Back Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = NexIcons.ArrowBack,
                    contentDescription = S.cd("Back"),
                    tint = colors.textPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = playlist.name,
                style = Typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { showShare = true }) {
                Icon(
                    imageVector = NexIcons.Share,
                    contentDescription = S.sharePlaylistAction,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box {
                        PlaylistCollageIcon(playlist = playlist, size = 180)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(colors.background.copy(alpha = 0.78f))
                                .clickable { showCoverMenu = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = NexIcons.Edit,
                                contentDescription = S.coverTitle,
                                tint = colors.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = playlist.name,
                        style = Typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = S.songCount(playlist.tracks.size),
                        style = Typography.bodyMedium,
                        color = colors.textMuted
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    if (playlist.tracks.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = { viewModel.playPlaylist(playlist, shuffle = false) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = colors.background
                                ),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(NexIcons.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(S.playAll, fontWeight = FontWeight.Bold)
                            }

                            Button(
                                onClick = { viewModel.playPlaylist(playlist, shuffle = true) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.card,
                                    contentColor = colors.textPrimary
                                ),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(NexIcons.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(S.shuffle, fontWeight = FontWeight.SemiBold)
                            }
                            Box {
                                var menuOpen by remember { mutableStateOf(false) }
                                IconButton(
                                    onClick = { menuOpen = true },
                                    modifier = Modifier.size(48.dp).clip(CircleShape).background(colors.card)
                                ) { Icon(NexIcons.MoreVert, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(22.dp)) }
                                id.nexrify.music.ui.components.NexTransparentDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    id.nexrify.music.ui.components.GlassDropdownContainer(modifier = Modifier.width(260.dp)) {
                                        id.nexrify.music.ui.components.NexMenuRow(
                                            icon = NexIcons.ImagePick,
                                            label = S.posterMake,
                                            hint = S.posterMakeHint,
                                            onClick = { menuOpen = false; onMakePoster() }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (playlist.tracks.isNotEmpty()) {
                    LibrarySearchField(
                        value = trackQuery,
                        onValueChange = { trackQuery = it },
                        hint = S.searchPlaylistSongsHint,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            if (playlist.tracks.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = S.playlistEmpty,
                            style = Typography.bodyMedium,
                            color = colors.textMuted,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        )
                    }
                }
            } else {
                if (shownTracks.isEmpty()) {
                    item { SearchNoResult(query = trackQuery) }
                }
                items(shownTracks, key = { it.id }) { track ->
                    TrackItem(
                        track = track,
                        isPlaying = currentTrack?.id == track.id,
                        isLoading = isLoadingTrack && currentTrack?.id == track.id,
                        onClick = { viewModel.playPlaylist(playlist, startTrack = track) },
                        onFavoriteClick = { viewModel.toggleFavorite(track) },
                        onMoreClick = { onAddTrackClick(track) },
                        onRemoveClick = {
                            viewModel.removeTrackFromPlaylist(playlist.id, track.id)
                            id.nexrify.music.i18n.currentStrings().let {
                                id.nexrify.music.ui.components.NexNotifier.info(
                                    it.notePlaylistRemoved(track.title, playlist.name), it.notePlaylistRemovedTitle
                                )
                            }
                        }
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(100.dp + id.nexrify.music.ui.components.LocalContentBottomInset.current))
            }
        }
    }
}
