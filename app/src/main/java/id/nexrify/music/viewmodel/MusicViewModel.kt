package id.nexrify.music.viewmodel

import id.nexrify.music.service.PlaybackBridge

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import id.nexrify.music.data.model.Track
import id.nexrify.music.data.remote.MusicRepository
import id.nexrify.music.service.PlaybackService
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.io.ByteArrayOutputStream
import id.nexrify.music.data.search.LyricSearchState
import id.nexrify.music.data.settings.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MusicViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = MusicRepository()
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack = _currentTrack.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying = _isPlaying.asStateFlow()

    private val _isLoadingTrack = MutableStateFlow(false)
    val isLoadingTrack = _isLoadingTrack.asStateFlow()

    private val _playbackPosition = MutableStateFlow(0L)
    val playbackPosition = _playbackPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration = _duration.asStateFlow()

    private val _isPlayerExpanded = MutableStateFlow(false)
    val isPlayerExpanded = _isPlayerExpanded.asStateFlow()

    private val _homeSections = MutableStateFlow<List<id.nexrify.music.data.model.HomeSection>>(emptyList())
    val homeSections = _homeSections.asStateFlow()

    private val _trendingTracks = MutableStateFlow<List<Track>>(emptyList())
    val trendingTracks = _trendingTracks.asStateFlow()

    private val _searchResults = MutableStateFlow<List<Track>>(emptyList())
    val searchResults = _searchResults.asStateFlow()
    /** Versi lain dari lagu yang sama (artis berbeda, cover, remix), dilipat di bawah hasil utama. */
    private val _searchOthers = MutableStateFlow<List<Track>>(emptyList())
    val searchOthers = _searchOthers.asStateFlow()

    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions = _suggestions.asStateFlow()

    private val favPrefs = getApplication<android.app.Application>().getSharedPreferences("nexrify_favorites", android.content.Context.MODE_PRIVATE)

    private val _favorites = MutableStateFlow<List<Track>>(loadStoredFavorites())
    val favorites = _favorites.asStateFlow()

    private fun loadStoredFavorites(): List<Track> {
        val jsonStr = favPrefs.getString("fav_list", null) ?: return emptyList()
        return try {
            val arr = org.json.JSONArray(jsonStr)
            val list = mutableListOf<Track>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    Track(
                        id = obj.getString("id"),
                        url = obj.getString("url"),
                        title = obj.getString("title"),
                        artist = obj.getString("artist"),
                        thumbnailUrl = obj.getString("thumbnailUrl"),
                        durationSeconds = obj.optLong("durationSeconds", 0L),
                        isFavorite = true
                    )
                )
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun saveStoredFavorites(list: List<Track>) {
        try {
            val arr = org.json.JSONArray()
            list.forEach { t ->
                val obj = org.json.JSONObject().apply {
                    put("id", t.id)
                    put("url", t.url)
                    put("title", t.title)
                    put("artist", t.artist)
                    put("thumbnailUrl", t.thumbnailUrl)
                    put("durationSeconds", t.durationSeconds)
                }
                arr.put(obj)
            }
            favPrefs.edit().putString("fav_list", arr.toString()).apply()
        } catch (e: Exception) {
            android.util.Log.e("NexrifyVM", "Save favorites error: ${e.message}")
        }
    }

    private val _isLoadingTrending = MutableStateFlow(false)
    val isLoadingTrending = _isLoadingTrending.asStateFlow()


    private val _isSearching = MutableStateFlow(false)
    val isSearching = _isSearching.asStateFlow()

    private val _isShuffle = MutableStateFlow(false)
    val isShuffle = _isShuffle.asStateFlow()

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeatMode = _repeatMode.asStateFlow()

    val authState = id.nexrify.music.data.auth.AuthManager.getInstance().authState

    val settingsManager = id.nexrify.music.data.settings.SettingsManager.getInstance()
    val themeMode = settingsManager.themeMode
    val themeStyle = settingsManager.themeStyle
    val audioQuality = settingsManager.audioQuality

    val audioOutputManager = id.nexrify.music.data.audio.AudioOutputManager.getInstance(getApplication())
    val audioDeviceState = audioOutputManager.deviceState
    fun openAudioOutputSettings() = audioOutputManager.openAudioSettings()

    val tasteManager = id.nexrify.music.data.recommendation.TasteManager.getInstance(getApplication())
    /** Streak api: 1 menit mendengarkan per hari menyalakan api. */
    val streakManager = id.nexrify.music.data.streak.StreakManager.getInstance(getApplication())
    private var lastStreakTick = 0L
    val recentlyPlayed = tasteManager.recentlyPlayed
    val onRepeatTracks = tasteManager.onRepeatTracks
    /** id lagu -> 1 suka / -1 tidak suka (tombol jempol di beranda). */
    val reactions = tasteManager.reactions

    /**
     * Suka / tidak suka dari beranda. Tidak suka: lagu langsung hilang dari rak dan jarang muncul lagi,
     * begitu juga lagu lain dari artis itu. Suka: lagu dan artisnya makin sering muncul di rak berikutnya.
     */
    fun reactToTrack(track: Track, reaction: Int) {
        val before = tasteManager.reactionOf(track.id)
        tasteManager.react(track, reaction)
        val now = tasteManager.reactionOf(track.id)
        val st = id.nexrify.music.i18n.currentStrings()
        if (now == -1) {
            _homeSections.value = _homeSections.value
                .map { it.copy(tracks = it.tracks.filter { t -> t.id != track.id }) }
                .filter { it.tracks.isNotEmpty() }
            _trendingTracks.value = _trendingTracks.value.filter { it.id != track.id }
            id.nexrify.music.ui.components.NexNotifier.info(st.reactDislikedMsg, st.reactTitle)
            if (_currentTrack.value?.id == track.id) skipNext()
        } else if (now == 1) {
            id.nexrify.music.ui.components.NexNotifier.success(st.reactLikedMsg, st.reactTitle)
            // Segarkan rak selera di latar supaya lagu serupa langsung muncul.
            viewModelScope.launch { refreshTasteShelves() }
        } else if (before != 0) {
            id.nexrify.music.ui.components.NexNotifier.info(st.reactClearedMsg, st.reactTitle)
        }
    }

    private suspend fun buildTasteShelves(): List<id.nexrify.music.data.model.HomeSection> {
        val st = id.nexrify.music.i18n.currentStrings()
        val shelves = mutableListOf<id.nexrify.music.data.model.HomeSection>()
        val liked = tasteManager.likedTracks()
        val likedIds = liked.mapTo(HashSet()) { it.id }
        if (liked.isNotEmpty()) {
            val seeds = liked.shuffled().take(2)
            val similar = seeds.flatMap { runCatching { repository.getRadioTracks(it.id) }.getOrDefault(emptyList()) }
                .filter { it.id !in likedIds }.distinctBy { it.id }
            val ranked = tasteManager.personalize(similar).take(14)
            if (ranked.isNotEmpty()) {
                shelves.add(id.nexrify.music.data.model.HomeSection(st.similarShelfTitle, st.similarShelfSub, ranked))
            }
        }
        val artists = tasteManager.favoriteArtists(4).shuffled().take(2)
        for (artist in artists) {
            val shelf = repository.getDiscoverShelf(artist, st.moreFromArtist(artist), st.moreFromArtistSub)
            if (shelf != null) {
                val clean = tasteManager.personalize(shelf.tracks).filter { it.id !in likedIds }
                if (clean.isNotEmpty()) shelves.add(shelf.copy(tracks = clean))
            }
        }
        return shelves
    }

    private suspend fun refreshTasteShelves() = addExtraShelves(withDiscover = false)

    /** Sisipkan rak selera (dan rak penemuan acak) tepat setelah rak pertama; rak lama jenis yang sama diganti. */
    private suspend fun addExtraShelves(withDiscover: Boolean) {
        val st = id.nexrify.music.i18n.currentStrings()
        val fresh = buildTasteShelves().toMutableList()
        if (withDiscover) {
            val q = DISCOVER_QUERIES.shuffled().first()
            repository.getDiscoverShelf(q.first, q.second, st.discoverSub)?.let { sh ->
                val ranked = tasteManager.personalize(sh.tracks)
                if (ranked.isNotEmpty()) fresh.add(sh.copy(tracks = ranked))
            }
        }
        if (fresh.isEmpty()) return
        val discoverTitles = DISCOVER_QUERIES.mapTo(HashSet()) { it.second }
        val kept = _homeSections.value.filterNot {
            it.title == st.similarShelfTitle || it.title.startsWith(st.moreFromArtistPrefix) ||
                (withDiscover && it.title in discoverTitles)
        }
        val insertAt = minOf(kept.size, if (kept.firstOrNull()?.title == "Lagi Sering Kamu Putar") 2 else 1)
        _homeSections.value = kept.toMutableList().also { it.addAll(insertAt, fresh) }
    }

    val searchHistoryManager = id.nexrify.music.data.search.SearchHistoryManager(application)
    val searchHistory = searchHistoryManager.history
    val topSearches = searchHistoryManager.topSearches
    fun removeSearchHistory(query: String) = searchHistoryManager.remove(query)
    fun clearSearchHistory() = searchHistoryManager.clear()

    private val _initialLoadDone = MutableStateFlow(false)
    /** True setelah katalog beranda selesai dimuat pertama kali (berhasil atau gagal). Dipakai layar loading. */
    val initialLoadDone = _initialLoadDone.asStateFlow()

    val playlistManager = id.nexrify.music.data.playlist.PlaylistManager.getInstance(getApplication())
    val playlists = playlistManager.playlists

    val watchLaterTracks = playlistManager.watchLaterTracks
    fun toggleWatchLater(track: Track): Boolean = playlistManager.toggleWatchLater(track)
    fun removeFromWatchLater(trackId: String) = playlistManager.removeFromWatchLater(trackId)

    /** Putar daftar Putar Nanti. Konteks pencarian lama dihapus karena sumbernya sekarang daftar ini. */
    fun playWatchLater(startTrack: Track? = null, shuffle: Boolean = false) {
        val tracks = watchLaterTracks.value
        if (tracks.isEmpty()) return
        val list = if (shuffle) tracks.shuffled() else tracks
        playTrack(startTrack ?: list.first(), list)
    }

    fun createPlaylist(name: String) = playlistManager.createPlaylist(name)
    fun deletePlaylist(id: String) = playlistManager.deletePlaylist(id)
    fun renamePlaylist(id: String, name: String) = playlistManager.renamePlaylist(id, name)
    fun setPlaylistCover(id: String, coverUrl: String) = playlistManager.setCover(id, coverUrl)
    fun setPlaylistShareId(id: String, shareId: String) = playlistManager.setShareId(id, shareId)
    fun importSharedPlaylist(p: id.nexrify.music.data.playlist.SharedPlaylist) = playlistManager.importPlaylist(p.name, p.tracks, p.coverUrl)
    fun saveCoverFromUri(id: String, uri: android.net.Uri): String? = playlistManager.saveCoverFromUri(id, uri)
    fun addTrackToPlaylist(id: String, track: Track) = playlistManager.addTrackToPlaylist(id, track)
    fun removeTrackFromPlaylist(id: String, trackId: String) = playlistManager.removeTrackFromPlaylist(id, trackId)

    // ---- Import playlist Spotify -> YouTube Music/Nexrify ----
    data class SpotifyImportState(
        val running: Boolean = false,
        val done: Int = 0,
        val total: Int = 0,
        val error: String? = null,
        val playlistId: String? = null,
        val playlistName: String? = null,
        val matchedCount: Int = 0,
        val notFound: List<String> = emptyList(),
        /** Info yang tampil selama proses: nama + sampul Spotify, lagu yang sedang dicocokkan, jumlah cocok sejauh ini. */
        val sourceName: String = "",
        val coverUrl: String = "",
        val current: String = "",
        val matchedSoFar: Int = 0,
        val retrying: Boolean = false,
        /** 0f..1f, tidak pernah mundur. Putaran 1 = 0..90%, putaran 2 = 90..100%. */
        val progress: Float = 0f,
        val retryDone: Int = 0,
        val retryTotal: Int = 0,
        val saving: Boolean = false
    )

    private val _spotifyImport = MutableStateFlow(SpotifyImportState())
    val spotifyImport = _spotifyImport.asStateFlow()
    private var spotifyImportJob: Job? = null

    fun importSpotifyPlaylist(link: String) {
        if (_spotifyImport.value.running) return
        _spotifyImport.value = SpotifyImportState(running = true)
        spotifyImportJob = viewModelScope.launch {
            try {
                val res = id.nexrify.music.data.importer.SpotifyImporter.import(
                    repository, link,
                    onMeta = { m ->
                        _spotifyImport.value = _spotifyImport.value.copy(sourceName = m.name, coverUrl = m.coverUrl, total = m.total)
                    },
                    onProgress = { d, t, cur, hit ->
                        if (throttle(d >= t)) _spotifyImport.update {
                            it.copy(
                                done = maxOf(it.done, d), total = t, current = cur,
                                matchedSoFar = maxOf(it.matchedSoFar, hit), retrying = false,
                                progress = maxOf(it.progress, 0.9f * d / t.coerceAtLeast(1))
                            )
                        }
                    },
                    onRetryStart = { missing ->
                        _spotifyImport.update {
                            it.copy(
                                retrying = missing > 0, retryTotal = missing, retryDone = 0,
                                progress = if (missing == 0) 1f else maxOf(it.progress, 0.9f),
                                current = if (missing == 0) it.current else ""
                            )
                        }
                    },
                    onRetryProgress = { d, t, cur, hit ->
                        if (throttle(d >= t)) _spotifyImport.update {
                            it.copy(
                                retrying = true, retryDone = maxOf(it.retryDone, d), retryTotal = t, current = cur,
                                matchedSoFar = maxOf(it.matchedSoFar, hit),
                                progress = maxOf(it.progress, 0.9f + 0.1f * d / t.coerceAtLeast(1))
                            )
                        }
                    }
                )
                if (res.matched.isEmpty()) {
                    _spotifyImport.value = SpotifyImportState(error = "Tidak ada lagu yang berhasil dicocokkan")
                    return@launch
                }
                // Sampul Spotify ikut dibawa; kalau kosong playlist memakai kolase lagu seperti biasa.
                _spotifyImport.update { it.copy(saving = true, progress = 1f, retrying = false) }
                // Menulis JSON playlist ke disk tidak boleh di thread utama (penyebab layar macet di 100%).
                val pl = withContext(Dispatchers.IO) {
                    playlistManager.createPlaylistWithTracks(res.playlistName, res.matched, res.coverUrl)
                }
                _spotifyImport.value = SpotifyImportState(
                    playlistId = pl.id,
                    playlistName = pl.name,
                    coverUrl = pl.coverUrl,
                    sourceName = pl.name,
                    done = res.matched.size + res.notFound.size,
                    total = res.matched.size + res.notFound.size,
                    matchedCount = res.matched.size,
                    notFound = res.notFound.map { (it.artist + " - " + it.title).trim(' ', '-') }
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                _spotifyImport.value = SpotifyImportState()
                throw e
            } catch (e: id.nexrify.music.data.importer.SpotifyImporter.ImportException) {
                _spotifyImport.value = SpotifyImportState(error = e.message)
                // Kesalahan pengguna (playlist privat, link salah, kosong) tidak dilaporkan; yang lain biasanya tanda parser rusak.
                val m = e.message.orEmpty()
                if (!(m.contains("privat") || m.contains("Link playlist") || m.contains("kosong"))) {
                    id.nexrify.music.util.CrashReporter.reportEvent("import", "Import Spotify gagal: $m")
                }
            } catch (e: Exception) {
                _spotifyImport.value = SpotifyImportState(error = "Gagal import: " + (e.message ?: "kesalahan jaringan"))
                id.nexrify.music.util.CrashReporter.reportEvent("import", "Import Spotify gagal (tak terduga)", e)
            }
        }
    }

    private val lastImportEmit = java.util.concurrent.atomic.AtomicLong(0L)
    /** Batasi pembaruan UI ±8x/detik; [force] untuk langkah terakhir supaya angka akhir tetap muncul. */
    private fun throttle(force: Boolean): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        val last = lastImportEmit.get()
        if (!force && now - last < 120) return false
        return lastImportEmit.compareAndSet(last, now) || force
    }

    fun cancelSpotifyImport() { spotifyImportJob?.cancel() }
    fun resetSpotifyImport() { _spotifyImport.value = SpotifyImportState() }

    fun playPlaylist(playlist: id.nexrify.music.data.playlist.Playlist, startTrack: Track? = null, shuffle: Boolean = false) {
        if (playlist.tracks.isEmpty()) return
        val list = if (shuffle) playlist.tracks.shuffled() else playlist.tracks
        val initialTrack = startTrack ?: list.first()
        playTrack(initialTrack, list)
    }

    val lyricsRepository = id.nexrify.music.data.lyrics.LyricsRepository(getApplication())

    // ---- Lyrics Search Engine ----
    /** Menghubungkan mesin pencarian lirik ke LyricsRepository (LRCLIB lalu YouTube Music, dengan cache memori + disk). */
    private val lyricSearchSource = object : id.nexrify.music.data.search.LyricsSource {
        override fun peek(trackId: String) = lyricsRepository.peekCachedLyrics(trackId)
        override fun knownWithoutLyrics(trackId: String) = lyricsRepository.isKnownWithoutLyrics(trackId)
        override suspend fun fetch(track: Track, failed: java.util.concurrent.atomic.AtomicBoolean) =
            lyricsRepository.getLyrics(
                trackId = track.id, title = track.title, artist = track.artist,
                durationSeconds = track.durationSeconds, autoTranslate = false, failureSink = failed
            )
    }
    private val lyricsSearchEngine = id.nexrify.music.data.search.LyricsSearchEngine(lyricSearchSource)
    private val _lyricSearch = MutableStateFlow<LyricSearchState>(LyricSearchState.Idle)
    val lyricSearch = _lyricSearch.asStateFlow()
    private var lyricSearchJob: Job? = null

    private val _currentLyrics = MutableStateFlow<id.nexrify.music.data.lyrics.LyricsData?>(null)
    val currentLyrics = _currentLyrics.asStateFlow()

    private val _isLoadingLyrics = MutableStateFlow(false)
    val isLoadingLyrics = _isLoadingLyrics.asStateFlow()

    private val playlistQueue = java.util.Collections.synchronizedList(mutableListOf<Track>())
    private var currentIndex = -1

    // ---- Search Context Lock & prioritas pemutaran ----
    /** Konteks sesi putar aktif (mis. "DJ Sad"). Null = tanpa konteks. Diganti saat pengguna memutar dari pencarian/playlist baru. */
    @Volatile private var playbackContext: id.nexrify.music.data.search.SearchContext.MusicContext? = null
    /** Lagu yang ditambahkan pengguna lewat "Putar berikutnya"/"Tambah ke antrean". Selalu diputar sebelum lagu autoplay. */
    private val manualIds = java.util.Collections.synchronizedSet(HashSet<String>())
    /** Lagu yang dimasukkan sistem (hasil pencarian lanjutan, radio). */
    private val autoIds = java.util.Collections.synchronizedSet(HashSet<String>())
    /** Kata kunci yang menghasilkan daftar hasil pencarian yang sedang tampil. */
    @Volatile private var resultsQuery: String = ""
    private val playHistory = java.util.ArrayDeque<String>()
    private var suppressHistory = false
    private val shufflePlayed = HashSet<String>()
    private var topUpJob: Job? = null
    private var playedFromAuto = false

    private val _playFailure = MutableStateFlow<Track?>(null)
    /** Lagu yang gagal diputar dan menunggu pengguna mencoba lagi. Null kalau tidak ada. */
    val playFailure = _playFailure.asStateFlow()

    private val offline = id.nexrify.music.data.download.OfflineManager.getInstance()
    private val network = id.nexrify.music.data.network.NetworkMonitor.getInstance()
    val isOnline = network.online

    private var consecutiveErrors = 0
    private var forceNetworkOnce: String? = null

    private val _openOfflineTab = MutableStateFlow(false)
    val openOfflineTab = _openOfflineTab.asStateFlow()
    fun requestOfflineTab() { _openOfflineTab.value = true }
    fun consumeOfflineTab() { _openOfflineTab.value = false }

    /** Indeks lagu berikutnya yang sudah diunduh, dipakai saat tidak ada internet. -1 kalau tidak ada. */
    private fun nextOfflineIndex(): Int {
        val q = synchronized(playlistQueue) { playlistQueue.toList() }
        val playable = q.indices.filter { it != currentIndex && offline.isDownloaded(q[it].id) }
        if (playable.isEmpty()) return -1
        if (_isShuffle.value) return playable.random()
        playable.firstOrNull { it > currentIndex }?.let { return it }
        return if (_repeatMode.value == Player.REPEAT_MODE_ALL) playable.first() else -1
    }

    private fun prevOfflineIndex(): Int {
        val q = synchronized(playlistQueue) { playlistQueue.toList() }
        val playable = q.indices.filter { it != currentIndex && offline.isDownloaded(q[it].id) }
        if (playable.isEmpty()) return -1
        playable.lastOrNull { it < currentIndex }?.let { return it }
        // Lagu pertama: berputar ke lagu terakhir hanya saat Ulangi Semua.
        return if (_repeatMode.value == Player.REPEAT_MODE_ALL) playable.last() else -1
    }
    val offlineTracks = offline.offlineTracks
    val downloads = offline.downloads
    fun downloadTrack(track: Track) = offline.enqueue(track, settingsManager.downloadQuality.value)
    fun retryDownload(trackId: String) = offline.retry(trackId, settingsManager.downloadQuality.value)
    fun cancelDownload(trackId: String) = offline.cancel(trackId)
    val downloadsPaused = offline.paused
    fun pauseDownloads() = offline.pauseAll()
    fun resumeDownloads() = offline.resumeAll()
    fun retryAllDownloads() = offline.retryAllFailed(settingsManager.downloadQuality.value)
    fun storageInfo() = offline.storageInfo()
    fun deleteOffline(trackId: String) = offline.delete(trackId)
    fun deleteAllOffline() = offline.deleteAll()
    fun offlineThumb(trackId: String): java.io.File? = offline.localThumb(trackId)

    private val _queueFlow = MutableStateFlow<List<Track>>(emptyList())
    /** Salinan antrian untuk ditampilkan di UI. */
    val queue = _queueFlow.asStateFlow()
    private val _queueIndex = MutableStateFlow(-1)
    val queueIndex = _queueIndex.asStateFlow()

    private fun publishQueue() {
        // Antrean berubah: lagu yang sudah disiapkan mungkin tidak lagi yang benar, siapkan ulang nanti.
        invalidatePreload()
        _queueFlow.value = synchronized(playlistQueue) { playlistQueue.toList() }
        _queueIndex.value = currentIndex
    }

    fun playFromQueue(index: Int) {
        if (mubarBlocked()) return
        val track = synchronized(playlistQueue) { playlistQueue.getOrNull(index) } ?: return
        currentIndex = index
        playTrack(track)
    }

    fun removeFromQueue(index: Int) {
        synchronized(playlistQueue) {
            if (index !in playlistQueue.indices || index == currentIndex) return
            playlistQueue.removeAt(index)
            if (index < currentIndex) currentIndex--
        }
        publishQueue()
        saveSnapshot()
    }

    fun moveInQueue(from: Int, to: Int) {
        synchronized(playlistQueue) {
            if (from !in playlistQueue.indices || to !in playlistQueue.indices || from == to) return
            val item = playlistQueue.removeAt(from)
            playlistQueue.add(to, item)
            currentIndex = when {
                currentIndex == from -> to
                from < currentIndex && to >= currentIndex -> currentIndex - 1
                from > currentIndex && to <= currentIndex -> currentIndex + 1
                else -> currentIndex
            }
        }
        publishQueue()
        saveSnapshot()
    }

    fun clearUpcoming() {
        synchronized(playlistQueue) {
            if (currentIndex < 0 || currentIndex >= playlistQueue.size) return
            while (playlistQueue.size > currentIndex + 1) playlistQueue.removeAt(playlistQueue.size - 1)
        }
        publishQueue()
        saveSnapshot()
    }

    /** Sisipkan lagu tepat setelah lagu yang sedang diputar. Kalau belum ada yang diputar, langsung diputar. */
    fun playNext(track: Track) {
        if (mubarBlocked()) return
        val current = _currentTrack.value
        if (current == null || synchronized(playlistQueue) { playlistQueue.isEmpty() }) {
            playTrackFromSearch(track)
            return
        }
        if (current.id == track.id) return
        synchronized(playlistQueue) {
            val existing = playlistQueue.indexOfFirst { it.id == track.id }
            if (existing >= 0) {
                playlistQueue.removeAt(existing)
                if (existing < currentIndex) currentIndex--
            }
            playlistQueue.add((currentIndex + 1).coerceIn(0, playlistQueue.size), track.copy(streamUrl = null))
            manualIds.add(track.id)
            autoIds.remove(track.id)
        }
        publishQueue()
        saveSnapshot()
    }

    /** Tambahkan lagu ke akhir antrian (dilewati kalau sudah ada). */
    fun addToQueue(track: Track) {
        // Di ruang Dengar Bersama antrean diatur server; antrean lokal tidak boleh diubah diam-diam.
        if (mubarBlocked()) return
        if (_currentTrack.value == null || synchronized(playlistQueue) { playlistQueue.isEmpty() }) {
            playTrackFromSearch(track)
            return
        }
        synchronized(playlistQueue) {
            if (playlistQueue.none { it.id == track.id }) {
                // Pilihan manual didahulukan dari lagu autoplay: masuk setelah antrean manual yang sudah ada, sebelum lagu otomatis.
                var at = (currentIndex + 1).coerceIn(0, playlistQueue.size)
                while (at < playlistQueue.size && playlistQueue[at].id in manualIds) at++
                playlistQueue.add(at, track.copy(streamUrl = null))
                manualIds.add(track.id)
            }
        }
        publishQueue()
        saveSnapshot()
    }

    // Lanjut dari terakhir: antrian dan posisi dipulihkan dari penyimpanan, lagu baru diputar setelah pengguna menekan play.
    private val playbackStore = id.nexrify.music.data.playback.PlaybackStateStore(application)
    private var restoredPending = false
    private var restoredPositionMs = 0L
    private var progressJob: Job? = null
    private var suggestJob: Job? = null
    private var playJob: Job? = null
    private var lyricsJob: Job? = null
    private var lyricsRefreshedFor: String? = null

    /** Muat lirik untuk [track]. [forceRefresh] melewati cache (dipakai tombol "Cari lirik lagi"). */
    private fun loadLyrics(track: Track, forceRefresh: Boolean) {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch(Dispatchers.IO) {
            _isLoadingLyrics.value = true
            if (!forceRefresh) _currentLyrics.value = null
            try {
                val data = lyricsRepository.getLyrics(
                    trackId = track.id,
                    title = track.title,
                    artist = track.artist,
                    durationSeconds = track.durationSeconds,
                    autoTranslate = false,
                    forceRefresh = forceRefresh
                )
                // Lagu sudah ganti selagi lirik dimuat: buang hasil lama.
                if (_currentTrack.value?.id != track.id) return@launch
                _currentLyrics.value = data
                _isLoadingLyrics.value = false

                if (data != null && data.lines.isNotEmpty() && settingsManager.autoTranslate.value) {
                    val translated = lyricsRepository.translateLyrics(data)
                    if (_currentTrack.value?.id == track.id) _currentLyrics.value = translated
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("NexrifyVM", "Lyrics load error: ${e.message}")
                if (_currentTrack.value?.id == track.id) {
                    _currentLyrics.value = null
                    _isLoadingLyrics.value = false
                }
            } finally {
                // Pekerjaan ini dibatalkan oleh lagu lain? Biarkan pekerjaan baru yang mengatur indikator.
                if (_currentTrack.value?.id == track.id) _isLoadingLyrics.value = false
            }
        }
    }

    /** Tombol "Cari lirik lagi": abaikan cache dan cari ulang untuk lagu yang sedang diputar. */
    fun retryLyrics() {
        val track = _currentTrack.value ?: return
        loadLyrics(track, forceRefresh = true)
    }
    private var searchJob: Job? = null
    private var pendingTrackToPlay: Track? = null
    /** Posisi awal milik [pendingTrackToPlay], supaya lagu yang dilanjutkan tidak mulai dari 0:00 saat pemutar baru terhubung. */
    private var pendingStartPositionMs = 0L
    private var pendingFromAutoAdvance = false
    /** Percobaan pulih untuk lagu yang sedang diputar (URL kedaluwarsa / koneksi putus). Direset saat suara benar-benar jalan. */
    private var streamRetries = 0
    /** Penanda generasi: bertambah tiap playTrack(), supaya hasil/aba-aba dari lagu lama tidak menimpa lagu yang baru dipilih. */
    @Volatile private var playGen = 0L
    /** True selama lagu baru sedang disiapkan (URL stream dicari). Event selesai/error dari lagu lama di saat ini harus diabaikan. */
    @Volatile private var resolvingTrack = false
    /** Pengguna menekan jeda selagi lagu baru masih disiapkan: lagu dimuat tapi tidak langsung diputar. */
    @Volatile private var pauseRequestedWhileResolving = false

    /**
     * Event pemutar yang bukan milik lagu yang sekarang dipilih (sisa lagu lama saat lagu baru masih disiapkan).
     * Dulu event seperti ini memicu skipNext() sehingga lagu A yang dipilih malah diganti lagu B.
     */
    /**
     * Lagu gagal diputar. Tidak ada penggantian diam diam:
     *  - Dipilih langsung oleh pengguna: tetap di lagu itu, tampilkan status asli, tombol putar = coba lagi.
     *  - Datang dari autoplay/antrean otomatis: lanjut ke lagu berikutnya, tapi pengguna diberi tahu lagu mana yang dilewati.
     */
    /** Alasan terakhir pemutar gagal (nama kode error ExoPlayer, atau STREAM_NOT_FOUND), untuk laporan otomatis. */
    @Volatile private var lastPlayErrorReason = ""

    private fun reportPlaybackFailure(track: Track) {
        val reason = lastPlayErrorReason.ifBlank { "UNKNOWN" }
        lastPlayErrorReason = ""
        id.nexrify.music.util.CrashReporter.reportEvent(
            "playback", "Lagu tidak bisa diputar: $reason",
            ctx = mapOf("title" to ("Lagu tidak bisa diputar: $reason"), "track" to track.id, "name" to track.title, "offline" to (!network.isOnline()).toString())
        )
    }

    private fun reportUnplayable(track: Track, countError: Boolean = true) {
        reportPlaybackFailure(track)
        val st = id.nexrify.music.i18n.currentStrings()
        _isLoadingTrack.value = false
        _isPlaying.value = false
        val nextTrack = synchronized(playlistQueue) { playlistQueue.getOrNull(currentIndex + 1) }
        if (playedFromAuto && nextTrack != null && consecutiveErrors < 3) {
            // onPlayerError sudah menghitung error ini sendiri; jangan dihitung dua kali.
            if (countError) consecutiveErrors++
            id.nexrify.music.ui.components.NexNotifier.warning(st.trackUnavailableSkipped(track.title, nextTrack.title), st.trackUnavailableTitle)
            skipNext(fromAuto = true)
        } else {
            _playFailure.value = track
            mediaController?.pause()
            id.nexrify.music.ui.components.NexNotifier.error(st.trackUnavailable(track.title), st.trackUnavailableTitle)
        }
    }

    private fun isStalePlayerEvent(): Boolean {
        if (resolvingTrack) return true
        val cur = _currentTrack.value ?: return false
        val itemId = mediaController?.currentMediaItem?.mediaId
        return itemId != null && itemId.isNotBlank() && itemId != cur.id
    }

    private fun buildMediaItem(track: Track, url: String, mime: String?): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setArtworkUri(Uri.parse(track.highResThumbnailUrl))
            .setDisplayTitle(track.title)
            .build()
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(url)
            .apply { if (!mime.isNullOrBlank()) setMimeType(mime) }
            .setMediaMetadata(meta)
            .build()
    }

    // ------------------------------------------------------------------ transisi antar lagu (gapless / fade)
    //
    // Pemutar hanya memegang satu lagu, dan lagu berikutnya baru dicari setelah lagu selesai, jadi ada jeda.
    // Di mode Gapless/Fade, ~25 detik sebelum lagu habis lagu berikutnya (yang akan dipilih skipNext otomatis) dicari
    // alamatnya dan ditambahkan ke daftar putar pemutar. ExoPlayer lalu memuat lebih dulu dan berpindah tanpa jeda.
    // Mode Fade menambahkan volume yang memudar di ujung lagu dan menguat di awal lagu berikutnya.

    private var preloaded: Track? = null
    private var preloadedIndex = -1
    private var preloadJob: Job? = null
    private var lastPreloadAttemptAt = 0L
    private val preloadBlacklist = HashSet<String>()
    private var fadeInActive = false
    private var volumeScaled = false

    private fun transitionMode() = settingsManager.trackTransition.value

    /** Indeks lagu berikutnya kalau lagu ini selesai sendiri. Meniru skipNext(fromAuto = true) tanpa mengubah state. */
    private fun peekNextAutoIndex(): Int {
        if (mubarLocked) return -1
        if (_repeatMode.value == Player.REPEAT_MODE_ONE) return -1
        val q = synchronized(playlistQueue) { playlistQueue.toList() }
        if (q.isEmpty()) return -1
        if (!network.isOnline()) return nextOfflineIndex()
        if (_isShuffle.value) {
            val others = q.indices.filter { it != currentIndex }
            val fresh = others.filter { q[it].id !in shufflePlayed }
            return when {
                fresh.isNotEmpty() -> fresh.random()
                others.isNotEmpty() && _repeatMode.value == Player.REPEAT_MODE_ALL -> others.random()
                else -> -1
            }
        }
        return when {
            currentIndex + 1 < q.size -> currentIndex + 1
            _repeatMode.value == Player.REPEAT_MODE_ALL -> 0
            else -> -1
        }
    }

    /** Dipanggil tiap tick progres (250 ms) saat lagu diputar. */
    private fun transitionTick(posMs: Long, durMs: Long) {
        val mode = transitionMode()
        if (mode == SettingsManager.TRANSITION_OFF) {
            restoreVolume()
            return
        }
        maybePreload(posMs, durMs)
        if (mode != SettingsManager.TRANSITION_FADE) {
            restoreVolume()
            return
        }
        val fadeMs = settingsManager.fadeSeconds.value * 1000L
        var v = 1f
        val remaining = durMs - posMs
        // Memudar keluar hanya kalau lagu berikutnya sudah siap; kalau tidak, ujung lagu tidak dibisukan percuma.
        if (durMs > 0 && preloaded != null && remaining in 0 until fadeMs) v = minOf(v, remaining.toFloat() / fadeMs)
        if (fadeInActive) {
            if (posMs < fadeMs) v = minOf(v, posMs.toFloat() / fadeMs) else fadeInActive = false
        }
        setPlayerVolume(v.coerceIn(0f, 1f))
    }

    private fun setPlayerVolume(v: Float) {
        val c = mediaController ?: return
        if (!c.isCommandAvailable(Player.COMMAND_SET_VOLUME)) return
        if (kotlin.math.abs(c.volume - v) < 0.02f) return
        c.volume = v
        volumeScaled = v < 0.999f
    }

    private fun restoreVolume() {
        if (!volumeScaled) return
        volumeScaled = false
        mediaController?.takeIf { it.isCommandAvailable(Player.COMMAND_SET_VOLUME) }?.volume = 1f
    }

    private fun maybePreload(posMs: Long, durMs: Long) {
        val c = mediaController ?: return
        val cur = _currentTrack.value ?: return
        if (resolvingTrack || restoredPending || mubarLocked || mubarBlocked()) return
        if (preloaded != null || preloadJob?.isActive == true) return
        if (c.mediaItemCount != 1 || c.currentMediaItem?.mediaId != cur.id) return
        if (durMs <= 0) return
        val remaining = durMs - posMs
        if (remaining > PRELOAD_WINDOW_MS && !(durMs <= PRELOAD_WINDOW_MS && posMs > 2_000L)) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastPreloadAttemptAt < 3_000L) return
        lastPreloadAttemptAt = now

        val idx = peekNextAutoIndex()
        val next = synchronized(playlistQueue) { playlistQueue.getOrNull(idx) } ?: return
        if (next.id == cur.id || next.id in preloadBlacklist) return
        val shuffle = _isShuffle.value
        val repeat = _repeatMode.value
        val gen = playGen
        preloadJob = viewModelScope.launch {
            val local = offline.localFile(next.id)
            val stream = withContext(Dispatchers.IO) {
                if (local != null) id.nexrify.music.data.remote.ResolvedStream(Uri.fromFile(local).toString(), offline.mimeOf(next.id))
                else repository.getAudioStream(next.url, settingsManager.audioQuality.value)
            } ?: return@launch
            val thumb = withContext(Dispatchers.IO) {
                if (local != null) (offline.localThumb(next.id)?.let { Uri.fromFile(it).toString() } ?: next.thumbnailUrl)
                else repository.resolveBestThumbnail(next)
            }
            ensureActive()
            val ctrl = mediaController ?: return@launch
            // Keadaan berubah selagi menyiapkan (ganti lagu, acak, ulang, antrean): batalkan.
            if (gen != playGen || resolvingTrack || _currentTrack.value?.id != cur.id) return@launch
            if (shuffle != _isShuffle.value || repeat != _repeatMode.value) return@launch
            if (synchronized(playlistQueue) { playlistQueue.getOrNull(idx)?.id } != next.id) return@launch
            if (ctrl.mediaItemCount != 1 || ctrl.currentMediaItem?.mediaId != cur.id) return@launch
            val updated = next.copy(streamUrl = stream.url, mimeType = stream.mimeType, thumbnailUrl = thumb)
            ctrl.addMediaItem(buildMediaItem(updated, stream.url, stream.mimeType))
            preloaded = updated
            preloadedIndex = idx
        }
    }

    /** Buang lagu yang sudah disiapkan (hanya yang belum diputar), mis. karena acak/ulang/antrean berubah. */
    private fun invalidatePreload() {
        preloadJob?.cancel()
        preloadJob = null
        val p = preloaded ?: return
        preloaded = null
        val c = mediaController ?: return
        // Hanya item di depan lagu aktif dengan id yang sama; jangan sampai lagu yang sedang diputar ikut terhapus.
        for (i in c.mediaItemCount - 1 downTo c.currentMediaItemIndex + 1) {
            if (c.getMediaItemAt(i).mediaId == p.id) c.removeMediaItem(i)
        }
    }

    /**
     * Pemutar sudah berpindah sendiri ke lagu yang disiapkan. Samakan state aplikasi dengan apa yang dilakukan
     * skipNext(fromAuto = true) + playTrack() untuk perpindahan biasa. True kalau peristiwa ini milik preload.
     */
    private fun handleGaplessAdvance(item: MediaItem?): Boolean {
        val next = preloaded ?: return false
        if (item?.mediaId != next.id) return false
        val controller = mediaController ?: return false
        val prev = _currentTrack.value
        // Buang lagu yang sudah selesai dari daftar putar pemutar; yang sedang diputar tidak terganggu.
        while (controller.currentMediaItemIndex > 0) controller.removeMediaItem(0)
        preloaded = null
        preloadJob = null
        lastPreloadAttemptAt = 0L

        restoredPending = false
        playedFromAuto = true
        _playFailure.value = null
        consecutiveErrors = 0
        streamRetries = 0
        prev?.id?.let { p ->
            if (p != next.id && playHistory.peekLast() != p) {
                playHistory.addLast(p)
                while (playHistory.size > 200) playHistory.pollFirst()
            }
        }
        if (_isShuffle.value && next.id in shufflePlayed) shufflePlayed.clear()
        shufflePlayed.add(next.id)
        val idx = synchronized(playlistQueue) { playlistQueue.indexOfFirst { it.id == next.id } }.takeIf { it >= 0 } ?: preloadedIndex
        currentIndex = idx
        val track = next.copy(isFavorite = _favorites.value.any { it.id == next.id })
        _currentTrack.value = track
        _playbackPosition.value = 0L
        _duration.value = controller.duration.takeIf { it > 0 } ?: (track.durationSeconds * 1000L)
        _isLoadingTrack.value = false
        trackStartTime = System.currentTimeMillis()
        lastRecordedPlaybackStart = trackStartTime
        tasteManager.recordTrackPlayed(track)
        loadLyrics(track, forceRefresh = false)
        fadeInActive = transitionMode() == SettingsManager.TRANSITION_FADE
        publishQueue()
        saveSnapshot()
        val size = synchronized(playlistQueue) { playlistQueue.size }
        if (size - idx <= 3 && size > 0) topUpAutoplay(track)
        return true
    }

    /** Pulihkan lagu yang putus di tengah jalan: ambil URL baru lalu lanjut dari posisi terakhir, bukan dari awal / loncat lagu. */
    private fun recoverCurrentStream(track: Track, resumeAtMs: Long): Boolean {
        if (streamRetries >= 2) return false
        streamRetries++
        val attempt = streamRetries
        val gen = playGen
        viewModelScope.launch(Dispatchers.IO) {
            repository.invalidateStream(track.url)
            val quality = settingsManager.audioQuality.value
            var fresh = if (attempt == 1) repository.getAudioStream(track.url, quality) else null
            if (fresh == null || (attempt > 1 && fresh?.url == track.streamUrl)) {
                fresh = repository.getFallbackStream(track.url, failedUrl = track.streamUrl)
            }
            withContext(Dispatchers.Main) {
                // Pengguna sudah pindah lagu selagi menunggu: jangan timpa.
                if (gen != playGen || _currentTrack.value?.id != track.id) return@withContext
                val f = fresh
                if (f == null) {
                    streamRetries = 0
                    _isLoadingTrack.value = false
                    _isPlaying.value = false
                    mediaController?.pause()
                    return@withContext
                }
                val updated = track.copy(streamUrl = f.url, mimeType = f.mimeType)
                _currentTrack.value = updated
                invalidatePreload()
                mediaController?.let { ctrl ->
                    ctrl.setMediaItem(buildMediaItem(updated, f.url, f.mimeType), resumeAtMs)
                    ctrl.prepare()
                    ctrl.play()
                }
            }
        }
        return true
    }
    private var trackStartTime = 0L
    private var lastRecordedPlaybackStart = -1L

    private val mediaActionReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
            when (intent?.action) {
                PlaybackService.ACTION_NEXT -> skipNext()
                PlaybackService.ACTION_PREV -> skipPrevious()
            }
        }
    }

    private fun restoreSnapshot() {
        val snap = playbackStore.load() ?: return
        playlistQueue.clear()
        playlistQueue.addAll(snap.queue)
        currentIndex = snap.index.coerceIn(0, snap.queue.lastIndex)
        val track = snap.queue[currentIndex].let { t -> t.copy(isFavorite = _favorites.value.any { it.id == t.id }) }
        _currentTrack.value = track
        _playbackPosition.value = snap.positionMs
        _duration.value = if (track.durationSeconds > 0) track.durationSeconds * 1000L else 0L
        _isShuffle.value = snap.shuffle
        _repeatMode.value = snap.repeatMode
        restoredPositionMs = snap.positionMs
        restoredPending = true
        publishQueue()
        // Lanjut putar otomatis: hanya kalau tadi sedang diputar dan belum lewat 12 jam.
        if (settingsManager.resumeOnLaunch.value && snap.wasPlaying && System.currentTimeMillis() - snap.savedAt < 12L * 3600_000L) {
            PlaybackBridge.widgetPlay.value = true
        }
    }

    private fun saveSnapshot() {
        val track = _currentTrack.value ?: return
        val queue = synchronized(playlistQueue) { playlistQueue.toList() }.ifEmpty { listOf(track) }
        // Utamakan indeks yang sedang aktif: playlist bisa berisi lagu yang sama dua kali, dan pencarian ID saja akan
        // menunjuk salinan pertama sehingga posisi antrean melompat saat aplikasi dibuka lagi.
        val index = currentIndex.takeIf { it in queue.indices && queue[it].id == track.id }
            ?: queue.indexOfFirst { it.id == track.id }.takeIf { it >= 0 }
            ?: currentIndex.coerceIn(0, queue.lastIndex)
        playbackStore.save(
            id.nexrify.music.data.playback.PlaybackStateStore.Snapshot(
                queue = queue,
                index = index,
                positionMs = if (restoredPending) restoredPositionMs else _playbackPosition.value,
                shuffle = _isShuffle.value,
                repeatMode = _repeatMode.value,
                wasPlaying = _isPlaying.value
            )
        )
    }

    /** Simpan antrean, lagu, dan posisi sekarang juga (dipanggil saat aplikasi ke latar belakang). */
    fun persistPlaybackNow() = saveSnapshot()

    private fun resumeRestored(startMs: Long = restoredPositionMs) {
        val track = _currentTrack.value ?: return
        restoredPending = false
        playTrack(track, startPositionMs = startMs)
    }

    /** Suka atau batal suka lagu yang sedang diputar (dipakai notifikasi dan kapsul). */
    fun toggleCurrentFavorite() {
        _currentTrack.value?.let { toggleFavorite(it) }
    }

    /** Muat ulang data dari penyimpanan setelah data akun diterapkan atau dihapus. */
    fun reloadFromStorage() {
        _favorites.value = loadStoredFavorites()
        tasteManager.reload()
        playlistManager.reload()
        searchHistoryManager.reload()
        settingsManager.reloadFromPrefs()
        id.nexrify.music.data.mailbox.MailboxManager.getInstance().reload()
    }

    init {
        id.nexrify.music.data.account.AccountSync.getInstance().addReloadHook { reloadFromStorage() }
        PlaybackBridge.onToggleFavorite = { toggleCurrentFavorite() }
        viewModelScope.launch { _isLoadingTrack.collect { PlaybackBridge.isLoading.value = it } }
        viewModelScope.launch { _currentLyrics.collect { PlaybackBridge.lyrics.value = it } }
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(_currentTrack, _favorites) { track, favs ->
                track != null && favs.any { it.id == track.id }
            }.collect { PlaybackBridge.isFavorite.value = it }
        }
        // Tombol Putar di widget saat pemutar belum hidup: lanjutkan lagu terakhir.
        viewModelScope.launch {
            PlaybackBridge.widgetPlay.collect { want ->
                if (!want) return@collect
                PlaybackBridge.widgetPlay.value = false
                var waited = 0
                while (mediaController == null && waited < 50) { delay(100L); waited++ }
                if (_currentTrack.value != null && !_isPlaying.value) togglePlayPause()
            }
        }
        restoreSnapshot()
        viewModelScope.launch {
            while (true) {
                delay(5_000L)
                if (_isPlaying.value) saveSnapshot()
            }
        }
        initializeMediaController()
        loadTrending()
        try {
            val filter = android.content.IntentFilter().apply {
                addAction(PlaybackService.ACTION_NEXT)
                addAction(PlaybackService.ACTION_PREV)
            }
            androidx.core.content.ContextCompat.registerReceiver(
                getApplication(),
                mediaActionReceiver,
                filter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (_: Exception) {}
    }

    private fun initializeMediaController() {
        val sessionToken = SessionToken(
            getApplication(),
            ComponentName(getApplication(), PlaybackService::class.java)
        )
        controllerFuture = MediaController.Builder(getApplication(), sessionToken).buildAsync()
        controllerFuture?.addListener({
            try {
                mediaController = controllerFuture?.get()
                pendingTrackToPlay?.let { pending ->
                    pendingTrackToPlay = null
                    val startAt = pendingStartPositionMs
                    val fromAuto = pendingFromAutoAdvance
                    pendingStartPositionMs = 0L
                    pendingFromAutoAdvance = false
                    playTrack(pending, startPositionMs = startAt, fromAutoAdvance = fromAuto)
                }
                mediaController?.addListener(object : Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        // Perpindahan otomatis ke lagu yang sudah disiapkan (gapless): perbarui state aplikasi sendiri.
                        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && handleGaplessAdvance(mediaItem)) return
                        syncTrackFromController()
                    }

                    override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                        syncTrackFromController()
                    }

                    override fun onIsPlayingChanged(playing: Boolean) {
                        _isPlaying.value = playing
                        if (playing) { consecutiveErrors = 0; streamRetries = 0 }
                        saveSnapshot()
                        if (playing) {
                            _isLoadingTrack.value = false
                            startProgressTracking()
                            // Record a play when playback actually starts, not only when the song ends.
                            val startedAt = trackStartTime
                            val track = _currentTrack.value
                            if (track != null && startedAt > 0L && startedAt != lastRecordedPlaybackStart) {
                                lastRecordedPlaybackStart = startedAt
                                tasteManager.recordTrackPlayed(track)
                            }
                        } else {
                            stopProgressTracking()
                        }
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        when (playbackState) {
                            Player.STATE_BUFFERING -> {
                                _isLoadingTrack.value = true
                            }
                            Player.STATE_READY -> {
                                _isLoadingTrack.value = false
                                isSeeking = false
                                mediaController?.let { controller ->
                                    val d = controller.duration
                                    if (d > 0) {
                                        _duration.value = d
                                        val currentLrc = _currentLyrics.value
                                        val currentTrk = _currentTrack.value
                                        if (currentTrk != null && (currentLrc == null || !currentLrc.isSynced) && lyricsRefreshedFor != currentTrk.id) {
                                            val realDurSec = d / 1000L
                                            if (realDurSec > 0 && kotlin.math.abs(realDurSec - currentTrk.durationSeconds) > 1) {
                                                // Durasi asli lagu berbeda dari data pencarian: cari lirik ber-timestamp sekali lagi dengan durasi yang benar.
                                                lyricsRefreshedFor = currentTrk.id
                                                lyricsJob?.cancel()
                                                lyricsJob = viewModelScope.launch(Dispatchers.IO) {
                                                    val refreshed = lyricsRepository.getLyrics(
                                                        trackId = currentTrk.id,
                                                        title = currentTrk.title,
                                                        artist = currentTrk.artist,
                                                        durationSeconds = realDurSec,
                                                        autoTranslate = false,
                                                        forceRefresh = true
                                                    )
                                                    if (refreshed != null && _currentTrack.value?.id == currentTrk.id) {
                                                        _currentLyrics.value = if (settingsManager.autoTranslate.value) lyricsRepository.translateLyrics(refreshed) else refreshed
                                                    }
                                                    if (_currentTrack.value?.id == currentTrk.id) _isLoadingLyrics.value = false
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Player.STATE_ENDED -> {
                                _isLoadingTrack.value = false
                                // Abaikan "selesai" milik lagu lama saat lagu baru masih disiapkan.
                                if (isStalePlayerEvent()) return
                                // Di Musik Bareng giliran berikutnya diatur server, jangan lompat ke lagu antrian.
                                if (!mubarLocked) skipNext(fromAuto = true)
                            }
                            Player.STATE_IDLE -> {
                                _isLoadingTrack.value = false
                            }
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        Log.e("NexrifyMusicViewModel", "Player error: ${error.message}", error)
                        lastPlayErrorReason = error.errorCodeName
                        // Lagu yang disiapkan untuk gapless gagal dimuat saat lagu sekarang masih berjalan: buang dan jangan
                        // siapkan lagi, lanjutkan lagu sekarang apa adanya (peralihan berikutnya lewat jalur biasa).
                        preloaded?.let { bad ->
                            val c = mediaController
                            if (c != null && c.mediaItemCount > 1 && c.currentMediaItemIndex == 0) {
                                preloadBlacklist.add(bad.id)
                                invalidatePreload()
                                c.prepare()
                                return
                            }
                        }
                        // Error dari lagu lama yang sudah diganti: abaikan (jangan loncat ke lagu lain).
                        if (isStalePlayerEvent()) return
                        consecutiveErrors++
                        val failing = _currentTrack.value
                        val resumeAt = (mediaController?.currentPosition ?: 0L).coerceAtLeast(0L)
                        // Terlalu banyak gagal beruntun: berhenti, jangan loncat terus dari lagu ke lagu.
                        if (consecutiveErrors >= 4) {
                            failing?.let { reportPlaybackFailure(it) }
                            consecutiveErrors = 0
                            streamRetries = 0
                            _isLoadingTrack.value = false
                            _isPlaying.value = false
                            mediaController?.pause()
                            return
                        }
                        // Lagu hasil unduhan bermasalah: jangan loncat ke lagu lain.
                        // Kalau ada internet putar lewat streaming, kalau tidak ada berhenti saja.
                        if (failing != null && failing.streamUrl?.startsWith("file:") == true) {
                            _isLoadingTrack.value = false
                            _isPlaying.value = false
                            if (network.isOnline()) {
                                forceNetworkOnce = failing.id
                                playTrack(failing, startPositionMs = resumeAt)
                            } else {
                                mediaController?.pause()
                            }
                            return
                        }
                        // Streaming gagal karena tidak ada internet: tahan di lagu ini (lanjut otomatis saat online),
                        // kecuali ada lagu offline di antrean.
                        if (!network.isOnline()) {
                            _isLoadingTrack.value = false
                            _isPlaying.value = false
                            val next = nextOfflineIndex()
                            if (next >= 0) {
                                currentIndex = next
                                playTrack(playlistQueue[next])
                            } else {
                                mediaController?.pause()
                            }
                            return
                        }
                        // Streaming gagal padahal online (URL kedaluwarsa, koneksi putus sesaat): ambil URL baru lalu
                        // lanjut dari posisi terakhir. Baru kalau dua kali gagal, lompat ke lagu berikutnya.
                        if (failing != null && recoverCurrentStream(failing, resumeAt)) {
                            _isLoadingTrack.value = true
                            return
                        }
                        streamRetries = 0
                        _isLoadingTrack.value = false
                        _isPlaying.value = false
                        failing?.let { reportUnplayable(it, countError = false) } ?: skipNext(fromAuto = true)
                    }
                })
                // The service can outlive the Activity after it is swiped from Recents.
                // Rehydrate UI state immediately from its live MediaSession instead of
                // assuming that an empty ViewModel means playback has stopped.
                syncTrackFromController()
                mediaController?.let { controller ->
                    _isPlaying.value = controller.isPlaying
                    _playbackPosition.value = controller.currentPosition.coerceAtLeast(0L)
                    if (controller.duration > 0L) _duration.value = controller.duration
                    if (controller.isPlaying) startProgressTracking()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }, MoreExecutors.directExecutor())
    }

    private fun syncTrackFromController() {
        val controller = mediaController ?: return
        val item = controller.currentMediaItem ?: return
        val metadata = item.mediaMetadata
        val title = metadata.title?.toString().orEmpty()
        val artist = metadata.artist?.toString().orEmpty()
        if (title.isBlank() && artist.isBlank()) return
        val mediaId = item.mediaId.takeIf { it.isNotBlank() } ?: item.localConfiguration?.uri?.toString().orEmpty()
        // Akar masalah "pilih A tapi tampil/putar B": selagi lagu baru disiapkan, pemutar masih memegang lagu lama. Event metadata
        // dari lagu lama itu dulu menimpa _currentTrack sehingga Mini Player, Now Playing, dan antrean kembali ke lagu lama.
        val selected = _currentTrack.value
        if (resolvingTrack && selected != null && selected.id != mediaId) return
        val artwork = metadata.artworkUri?.toString().orEmpty()
        val existing = _currentTrack.value
        val recovered = if (existing != null && existing.id == mediaId) {
            existing.copy(
                title = title.ifBlank { existing.title },
                artist = artist.ifBlank { existing.artist },
                thumbnailUrl = artwork.ifBlank { existing.thumbnailUrl },
                streamUrl = item.localConfiguration?.uri?.toString() ?: existing.streamUrl,
                durationSeconds = if (controller.duration > 0L) controller.duration / 1000L else existing.durationSeconds
            )
        } else {
            Track(
                id = mediaId,
                url = mediaId,
                title = title.ifBlank { id.nexrify.music.i18n.currentStrings().unknownTrack },
                artist = artist.ifBlank { id.nexrify.music.i18n.currentStrings().unknownArtist },
                thumbnailUrl = artwork,
                durationSeconds = if (controller.duration > 0L) controller.duration / 1000L else 0L,
                streamUrl = item.localConfiguration?.uri?.toString(),
                isFavorite = _favorites.value.any { it.id == mediaId }
            )
        }
        restoredPending = false
        _currentTrack.value = recovered
        _isPlaying.value = controller.isPlaying
        _playbackPosition.value = controller.currentPosition.coerceAtLeast(0L)
        if (controller.duration > 0L) _duration.value = controller.duration
        if (controller.playbackState == Player.STATE_BUFFERING) _isLoadingTrack.value = true
        else if (controller.playbackState == Player.STATE_READY) _isLoadingTrack.value = false
    }

    private var isSeeking = false
    private var lastSeekTimestamp = 0L
    /** Batas "Sebelumnya" = ulang lagu dari awal (lebih dari ini) vs pindah ke lagu sebelumnya. */
    private val RESTART_THRESHOLD_MS = 3_000L
    /** Berapa lama sebelum lagu habis, lagu berikutnya mulai disiapkan untuk gapless/fade. */
    private val PRELOAD_WINDOW_MS = 25_000L

    private fun startProgressTracking() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                if (isSeeking && (now - lastSeekTimestamp < 1200L)) {
                    // Grace period: allow ExoPlayer to complete async seek over network without bouncing back
                } else {
                    isSeeking = false
                    mediaController?.let { controller ->
                        val pos = controller.currentPosition.coerceAtLeast(0)
                        runCatching { transitionTick(pos, controller.duration) }
                        _playbackPosition.value = pos
                        val realDuration = controller.duration
                        if (realDuration > 0) {
                            _duration.value = realDuration
                        }
                    }
                }
                // Hitung lama mendengarkan nyata (hanya saat lagu benar-benar jalan) untuk streak.
                // Pakai jam monotonik; batas 10 detik supaya loop yang tertunda di background tidak menghilangkan waktu.
                val tick = android.os.SystemClock.elapsedRealtime()
                if (_isPlaying.value && lastStreakTick > 0L) {
                    streakManager.addListening((tick - lastStreakTick).coerceIn(0L, 10_000L))
                }
                lastStreakTick = tick
                delay(250)
            }
        }
    }

    private fun stopProgressTracking() {
        progressJob?.cancel()
        lastStreakTick = 0L
    }

    fun loadTrending(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            _isLoadingTrending.value = true
            try {
            // Lagu yang sering dilewati tidak ikut ditampilkan lagi di beranda.
            // Lagu/artis yang di-dislike disaring, yang disukai naik, sisanya diacak halus tiap muat.
            val rawShelves = repository.getHomeShelves(forceRefresh)
                .map { it.copy(tracks = tasteManager.personalize(it.tracks)) }
                .filter { it.tracks.isNotEmpty() }
                .toMutableList()
            val onRepeat = tasteManager.onRepeatTracks.value
            if (onRepeat.isNotEmpty()) {
                rawShelves.add(0, id.nexrify.music.data.model.HomeSection(
                    title = "Lagi Sering Kamu Putar",
                    subtitle = "Berdasarkan selera musikmu",
                    tracks = onRepeat
                ))
            }
            _homeSections.value = rawShelves
            val tracks = if (rawShelves.isNotEmpty()) {
                rawShelves.flatMap { it.tracks }.distinctBy { it.id }
            } else {
                repository.getTrendingTracks()
            }
            _trendingTracks.value = tracks
            _isLoadingTrending.value = false
            _initialLoadDone.value = true

            // Rak selera + penemuan acak dimuat di belakang layar, supaya beranda utama tidak tertahan.
            launch { runCatching { addExtraShelves(withDiscover = true) } }

            // Pre-warm audio URLs for top 2 tracks in background with chosen quality
            launch(Dispatchers.IO) {
                delay(2000)
                tracks.take(2).forEach {
                    repository.getAudioStreamUrl(it.url, settingsManager.audioQuality.value)
                }
            }
            } catch (e: Exception) {
                Log.e("NexrifyVM", "Gagal memuat beranda", e)
            } finally {
                _isLoadingTrending.value = false
                _initialLoadDone.value = true
            }
        }
    }

    /**
     * Dipanggil tiap huruf diketik: saran muncul cepat, hasil lagunya ikut dicari langsung (tanpa tekan enter),
     * jadi daftar saran dan hasil tampil bersamaan.
     */
    fun loadSuggestions(query: String) {
        suggestJob?.cancel()
        searchJob?.cancel()
        resetLyricSearchFor(query, _searchFilter.value)
        if (query.isBlank()) {
            _suggestions.value = emptyList()
            _searchResults.value = emptyList()
            _searchOthers.value = emptyList()
            _isSearching.value = false
            resultsQuery = ""
            cancelLyricSearch()
            return
        }
        suggestJob = viewModelScope.launch {
            delay(150)
            _suggestions.value = repository.getSuggestions(query).take(6)
        }
        searchJob = viewModelScope.launch {
            delay(350)
            _isSearching.value = true
            try {
                val filter = _searchFilter.value
                val ranked = if (usesFullSearch(filter)) repository.searchTracksRanked(query)
                else repository.searchTracksRankedFiltered(query, filter)
                _searchResults.value = ranked.primary
                _searchOthers.value = ranked.others
                // Konteks putar dibuat dari kata kunci yang benar benar menghasilkan daftar ini, termasuk pencarian saat mengetik.
                resultsQuery = query.trim()
                // Saat mengetik, pencarian lirik baru jalan untuk kueri berbentuk potongan lirik (3 kata+), setelah jeda tambahan.
                if (usesLyricSearch(filter) && (filter == "Lyrics" || id.nexrify.music.data.search.LyricsMatcher.looksLikeLyricQuery(query))) {
                    startLyricSearch(query, ranked.primary + ranked.others, delayMs = 500)
                } else cancelLyricSearch()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("NexrifyVM", "Pencarian langsung gagal", e)
                cancelLyricSearch()
            } finally {
                _isSearching.value = false
            }
        }
    }

    /** Pencarian yang sedang tren: nama artis dari lagu trending di beranda. */
    fun trendingSearchTerms(): List<String> =
        _trendingTracks.value.map { it.artist.trim() }
            .filter { it.isNotBlank() && it.length <= 30 }
            .distinctBy { it.lowercase() }.take(8)

    /** Catat kata yang diketik ke riwayat (dipakai saat pengguna memutar lagu dari hasil pencarian). */
    fun rememberSearch(query: String) = searchHistoryManager.add(query)

    /** Pencarian yang diketik atau dipilih pengguna: dicatat ke riwayat. */
    fun searchAndRemember(query: String) {
        searchHistoryManager.add(query)
        search(query)
    }

    fun clearSearchResults() {
        searchJob?.cancel()
        cancelLyricSearch()
        _isSearching.value = false
        _suggestions.value = emptyList()
        _searchResults.value = emptyList()
        _searchOthers.value = emptyList()
        resultsQuery = ""
    }

    private val _searchFilter = MutableStateFlow("All")
    /** Filter hasil pencarian: "All", "Songs", atau "Videos". */
    val searchFilter = _searchFilter.asStateFlow()

    fun resetSearchFilter() { _searchFilter.value = "All" }

    fun setSearchFilter(filter: String, query: String) {
        if (_searchFilter.value == filter) return
        _searchFilter.value = filter
        if (query.isNotBlank()) search(query)
    }

    fun search(query: String, forceRefresh: Boolean = false) {
        searchJob?.cancel()
        resetLyricSearchFor(query, _searchFilter.value)
        _suggestions.value = emptyList()
        if (query.isBlank()) {
            _searchResults.value = emptyList()
            _searchOthers.value = emptyList()
            _isSearching.value = false
            resultsQuery = ""
            cancelLyricSearch()
            return
        }
        searchJob = viewModelScope.launch {
            _isSearching.value = true
            try {
                val filter = _searchFilter.value
                val ranked = if (usesFullSearch(filter)) repository.searchTracksRanked(query, forceRefresh)
                else repository.searchTracksRankedFiltered(query, filter)
                val results = ranked.primary
                _searchResults.value = results
                _searchOthers.value = ranked.others
                resultsQuery = query.trim()
                // Pencarian yang dikirim pengguna (enter / pilih saran): lirik ikut dicari untuk tab Semua dan Lirik.
                if (usesLyricSearch(filter)) startLyricSearch(query, results + ranked.others, delayMs = 0)
                else cancelLyricSearch()

                // Pre-warm audio URLs for top 2 search results in background
                launch(Dispatchers.IO) {
                    delay(1500)
                    results.take(2).forEach {
                        repository.getAudioStreamUrl(it.url, settingsManager.audioQuality.value)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("NexrifyVM", "Pencarian gagal", e)
                cancelLyricSearch()
                _searchResults.value = emptyList()
                _searchOthers.value = emptyList()
            } finally {
                // Kalau dibatalkan karena pencarian baru, biarkan pencarian baru yang mengatur indikator.
                if (kotlinx.coroutines.currentCoroutineContext()[Job]?.isActive == true) _isSearching.value = false
            }
        }
    }

    // ---- Lyrics Search: orkestrasi di ViewModel ----

    /** Tab All, Artists, dan Lyrics memakai pencarian penuh (Lagu + Video); Songs dan Videos memakai filter YouTube Music. */
    private fun usesFullSearch(filter: String) = filter == "All" || filter == "Artists" || filter == "Lyrics"

    /** Pencarian lirik hanya untuk tab Semua dan Lirik. */
    private fun usesLyricSearch(filter: String) = filter == "All" || filter == "Lyrics"

    private fun cancelLyricSearch() {
        lyricSearchJob?.cancel()
        _lyricSearch.value = LyricSearchState.Idle
    }

    /**
     * Kueri berubah: hasil lirik lama tidak boleh tampil untuk kueri baru. Batalkan pekerjaan lama, lalu tandai "memuat"
     * kalau pencarian lirik akan segera jalan untuk kueri ini (tab Lirik, atau tab Semua dengan kueri berbentuk lirik).
     */
    private fun resetLyricSearchFor(query: String, filter: String) {
        lyricSearchJob?.cancel()
        val q = query.trim()
        val willRun = usesLyricSearch(filter) && q.length >= 2 &&
            (filter == "Lyrics" || id.nexrify.music.data.search.LyricsMatcher.looksLikeLyricQuery(q))
        _lyricSearch.value = if (willRun) LyricSearchState.Loading(q) else LyricSearchState.Idle
    }

    /** Lagu koleksi pengguna (favorit, unduhan, playlist). Hanya diperiksa lewat cache lirik lokal, tanpa jaringan. */
    private fun libraryTracksForLyricSearch(): List<Track> =
        (_favorites.value + offline.offlineTracks.value.map { it.track } + playlists.value.flatMap { it.tracks })
            .distinctBy { it.id }.take(400)

    /**
     * Jalankan pencarian lirik untuk [query]. [base] = hasil pencarian online yang sudah ada (dipakai sebagai kandidat).
     * Untuk kueri berbentuk lirik, kandidat tambahan dicari dengan kata "lyrics" supaya lagu yang cocok lebih mudah muncul.
     * Tanpa internet: hanya memakai lirik tersimpan di perangkat, dan jujur memberi tahu kalau tidak ada.
     */
    private fun startLyricSearch(query: String, base: List<Track>, delayMs: Long) {
        lyricSearchJob?.cancel()
        val q = query.trim()
        if (q.length < 2) { _lyricSearch.value = LyricSearchState.Idle; return }
        _lyricSearch.value = LyricSearchState.Loading(q)
        lyricSearchJob = viewModelScope.launch {
            try {
                if (delayMs > 0) delay(delayMs)
                if (!network.isOnline()) {
                    val out = withContext(Dispatchers.IO) { lyricsSearchEngine.search(q, emptyList(), libraryTracksForLyricSearch()) }
                    _lyricSearch.value = if (out.lyricHits.isNotEmpty()) LyricSearchState.Success(out, offline = true) else LyricSearchState.Offline(q)
                    return@launch
                }
                val candidates = ArrayList<Track>(base)
                if (id.nexrify.music.data.search.LyricsMatcher.looksLikeLyricQuery(q)) {
                    val extra = runCatching { repository.searchTracksRanked("$q lyrics") }.getOrNull()
                    if (extra != null) candidates += extra.primary + extra.others
                }
                val out = withContext(Dispatchers.IO) { lyricsSearchEngine.search(q, candidates, libraryTracksForLyricSearch()) }
                _lyricSearch.value = LyricSearchState.Success(out)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("NexrifyVM", "Pencarian lirik gagal", e)
                _lyricSearch.value = if (!network.isOnline()) LyricSearchState.Offline(q) else LyricSearchState.Error(q, e.message.orEmpty())
            }
        }
    }

    /** Ulangi pencarian lirik dengan kueri yang sama (tombol Coba lagi). */
    fun retryLyricSearch() {
        val q = resultsQuery.ifBlank { return }
        startLyricSearch(q, _searchResults.value + _searchOthers.value, delayMs = 0)
    }

    /** Paginasi: periksa lirik kandidat berikutnya yang belum diperiksa. */
    fun loadMoreLyricResults() {
        val cur = _lyricSearch.value as? LyricSearchState.Success ?: return
        if (cur.loadingMore || cur.outcome.pending.isEmpty() || !network.isOnline()) return
        _lyricSearch.value = cur.copy(loadingMore = true)
        lyricSearchJob = viewModelScope.launch {
            try {
                val more = withContext(Dispatchers.IO) { lyricsSearchEngine.loadMore(cur.outcome) }
                _lyricSearch.value = LyricSearchState.Success(more)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("NexrifyVM", "Muat lebih banyak lirik gagal", e)
                _lyricSearch.value = cur.copy(loadingMore = false)
            }
        }
    }

    /**
     * Putar lagu yang dipilih dari hasil pencarian lirik. Persis lagu yang diketuk, tanpa konteks genre/mood
     * (kata di lirik seperti "love" atau "sad" bukan permintaan genre) dan tanpa mengganti dengan versi lain.
     */
    fun playLyricResult(track: Track) = playTrackFromSearch(track)

    /** Putar satu lagu tanpa konteks pencarian (dari Beranda, DM, dll). Konteks lama dihapus: sesi baru. */
    fun playTrackFromSearch(track: Track) {
        if (mubarBlocked()) return
        playbackContext = null
        resetQueueBookkeeping()
        playlistQueue.clear()
        playlistQueue.add(track)
        currentIndex = 0
        playTrack(track, playlistQueue)
    }

    /**
     * Putar lagu yang dipilih dari daftar hasil pencarian dan kunci konteks pencariannya.
     * Pilihan pengguna selalu diputar lebih dulu. Untuk pencarian bermaksud (genre/mood, mis. "DJ Sad") sisa hasil yang
     * relevan menjadi antrean berikutnya, sehingga autoplay tidak keluar dari konteks.
     */
    fun playFromSearchResults(track: Track) {
        if (mubarBlocked()) return
        val query = resultsQuery
        val results = _searchResults.value + _searchOthers.value
        if (query.isBlank() || results.none { it.id == track.id }) {
            playTrackFromSearch(track)
            return
        }
        val ctx = id.nexrify.music.data.search.SearchContext.parse(
            query, id.nexrify.music.data.search.SearchContext.Source.SEARCH, track
        )
        playbackContext = ctx
        resetQueueBookkeeping()
        val upcoming = if (ctx.isDescriptive) {
            results.filter { it.id != track.id }
                .filter { id.nexrify.music.data.search.SearchContext.acceptableForAutoplay(ctx, it, relaxed = true) }
                .take(40)
        } else emptyList()
        synchronized(playlistQueue) {
            playlistQueue.clear()
            playlistQueue.add(track)
            playlistQueue.addAll(upcoming)
            autoIds.addAll(upcoming.map { it.id })
            currentIndex = 0
        }
        playTrack(track, playlistQueue)
    }

    private fun resetQueueBookkeeping() {
        manualIds.clear()
        autoIds.clear()
        shufflePlayed.clear()
        playHistory.clear()
        topUpJob?.cancel()
    }

    /**
     * Isi antrean autoplay. Konteks deskriptif (genre/mood/bahasa) menyaring dan mengurutkan menurut relevansi; tanpa konteks
     * dipakai selera pengguna. Sumber: radio lagu jangkar, radio lagu sekarang, dan pencarian ulang kata kunci konteks.
     */
    private fun topUpAutoplay(seed: Track) {
        if (!network.isOnline()) return
        topUpJob?.cancel()
        val ctx = playbackContext
        topUpJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val gathered = ArrayList<Track>()
                if (ctx != null && ctx.isDescriptive) {
                    ctx.anchorTrackId?.let { gathered += repository.getRadioTracks(it) }
                    if (seed.id != ctx.anchorTrackId) gathered += repository.getRadioTracks(seed.id)
                    gathered += repository.searchTracksRanked(ctx.query).primary
                } else {
                    gathered += repository.getRadioTracks(seed.id)
                }
                val stillValid = if (ctx != null && ctx.isDescriptive) playbackContext === ctx else _currentTrack.value?.id == seed.id
                if (!stillValid) return@launch
                var added = appendAutoplay(seed, gathered, ctx)
                if (added == 0 && ctx != null && ctx.isDescriptive) {
                    // Tidak ada kandidat yang cocok sama sekali: pakai rekomendasi umum dan beri tahu pengguna.
                    val general = repository.getRadioTracks(seed.id)
                    if (playbackContext === ctx) {
                        playbackContext = null
                        added = appendAutoplay(seed, general, null)
                        if (added > 0) id.nexrify.music.ui.components.NexNotifier.info(id.nexrify.music.i18n.currentStrings().autoplayFallback(ctx.query))
                    }
                }
                if (added > 0) {
                    val second = synchronized(playlistQueue) { playlistQueue.getOrNull(currentIndex + 1) }
                    if (second != null) repository.getAudioStreamUrl(second.url, settingsManager.audioQuality.value)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d("NexrifyVM", "Autoplay top up: ${e.message}")
            }
        }
    }

    /** Tambahkan kandidat autoplay ke akhir antrean. Mengembalikan jumlah lagu yang benar-benar ditambahkan. */
    private fun appendAutoplay(
        seed: Track,
        raw: List<Track>,
        ctx: id.nexrify.music.data.search.SearchContext.MusicContext?
    ): Int {
        val added: List<Track>
        synchronized(playlistQueue) {
            val existing = playlistQueue.map { it.id }.toHashSet()
            val fresh = raw.filter { it.id.isNotBlank() && it.id != seed.id && it.id !in existing }.distinctBy { it.id }
            added = if (ctx != null && ctx.isDescriptive) {
                val relevant = id.nexrify.music.data.search.SearchContext.filterForAutoplay(ctx, fresh)
                id.nexrify.music.data.search.SearchContext.sortByRelevance(ctx, tasteManager.personalize(relevant))
            } else {
                tasteManager.personalize(fresh)
            }
            playlistQueue.addAll(added)
            autoIds.addAll(added.map { it.id })
        }
        if (added.isNotEmpty()) publishQueue()
        return added.size
    }

    fun playTrack(track: Track, newQueue: List<Track> = emptyList(), startPositionMs: Long = 0L, fromAutoAdvance: Boolean = false, fromMubar: Boolean = false) {
        // Selama di dalam ruang, lagu hanya boleh diputar oleh sinkronisasi ruang (fromMubar), bukan dari bagian aplikasi yang lain.
        if (!fromMubar && mubarBlocked()) return
        // Tanpa internet hanya lagu yang sudah diunduh yang bisa diputar.
        if (!offline.isDownloaded(track.id) && !network.isOnline()) {
            val st = id.nexrify.music.i18n.currentStrings()
            id.nexrify.music.ui.components.NexNotifier.warning(st.offlineNotDownloaded, st.noteOfflineTitle)
            _isLoadingTrack.value = false
            return
        }
        playJob?.cancel()
        // Lagu yang disiapkan untuk gapless dibuang dulu supaya pemutar tidak berpindah sendiri selagi lagu baru dicari.
        invalidatePreload()
        lastPreloadAttemptAt = 0L
        fadeInActive = false
        restoreVolume()
        restoredPending = false
        // Antrean baru dari sumber lain (playlist, favorit, Putar Nanti): konteks pencarian lama tidak berlaku lagi.
        // Pemutaran dari hasil pencarian memakai daftar antrean yang sama, jadi konteksnya tidak ikut terhapus.
        if (newQueue.isNotEmpty() && newQueue !== playlistQueue) {
            playbackContext = null
            resetQueueBookkeeping()
        }
        playedFromAuto = fromAutoAdvance
        _playFailure.value = null
        // Riwayat untuk tombol Sebelumnya (terutama saat acak): catat lagu yang ditinggalkan, kecuali sedang mundur.
        _currentTrack.value?.id?.let { prev ->
            if (!suppressHistory && prev != track.id && playHistory.peekLast() != prev) {
                playHistory.addLast(prev)
                while (playHistory.size > 200) playHistory.pollFirst()
            }
        }
        suppressHistory = false
        shufflePlayed.add(track.id)
        val gen = ++playGen
        resolvingTrack = true
        // Pilihan lagu baru selalu berarti "putar"; permintaan jeda untuk lagu sebelumnya tidak berlaku lagi.
        pauseRequestedWhileResolving = false
        streamRetries = 0
        playJob = viewModelScope.launch {
          try {
            _currentTrack.value = track
            _isLoadingTrack.value = true
            _playbackPosition.value = startPositionMs
            _duration.value = if (track.durationSeconds > 0) track.durationSeconds * 1000L else 0L

            synchronized(playlistQueue) {
                if (newQueue.isNotEmpty() && newQueue !== playlistQueue) {
                    val copy = newQueue.toList()
                    playlistQueue.clear()
                    playlistQueue.addAll(copy)
                    currentIndex = playlistQueue.indexOfFirst { it.id == track.id }
                    if (currentIndex == -1) {
                        // Lagu yang diputar tidak ada di antrian baru: jangan biarkan indeks -1.
                        playlistQueue.add(0, track)
                        currentIndex = 0
                    }
                } else if (currentIndex == -1 || playlistQueue.getOrNull(currentIndex)?.id != track.id) {
                    val idx = playlistQueue.indexOfFirst { it.id == track.id }
                    if (idx != -1) {
                        currentIndex = idx
                    } else if (playlistQueue.isEmpty()) {
                        playlistQueue.add(track)
                        currentIndex = 0
                    } else {
                        // Lagu dipilih dari luar antrean: sisipkan tepat setelah lagu aktif dan jadikan posisi sekarang.
                        // Dulu indeks dibiarkan menunjuk lagu lain, sehingga "berikutnya" dan pemulihan error memutar lagu yang salah.
                        val at = (currentIndex + 1).coerceIn(0, playlistQueue.size)
                        playlistQueue.add(at, track)
                        currentIndex = at
                    }
                }
            }

            publishQueue()
            saveSnapshot()

            // Antrean pendek (diputar tunggal): isi autoplay sesuai konteks.
            if (playlistQueue.size <= 2) topUpAutoplay(track)

                // Lirik + terjemahan dimuat di latar belakang supaya lagu langsung bisa diputar.
                loadLyrics(track, forceRefresh = false)

                // Resolve direct audio stream URL via NewPipeExtractor with user chosen Audio Quality!
            trackStartTime = System.currentTimeMillis()
            // Lagu yang sudah diunduh diputar dari file di aplikasi, tanpa internet.
            val localFile = if (forceNetworkOnce == track.id) null else offline.localFile(track.id)
            if (forceNetworkOnce == track.id) forceNetworkOnce = null
            val resolvedStream = if (localFile != null) {
                id.nexrify.music.data.remote.ResolvedStream(Uri.fromFile(localFile).toString(), offline.mimeOf(track.id))
            } else {
                repository.getAudioStream(track.url, settingsManager.audioQuality.value)
            }
            val bestThumbnail = if (localFile != null) {
                offline.localThumb(track.id)?.let { Uri.fromFile(it).toString() } ?: track.thumbnailUrl
            } else {
                repository.resolveBestThumbnail(track)
            }
            if (resolvedStream != null) {
                val updatedTrack = track.copy(
                    streamUrl = resolvedStream.url,
                    mimeType = resolvedStream.mimeType,
                    thumbnailUrl = bestThumbnail
                )
                _currentTrack.value = updatedTrack

                val controller = mediaController
                if (controller != null) {
                    val mediaMetadata = MediaMetadata.Builder()
                        .setTitle(updatedTrack.title)
                        .setArtist(updatedTrack.artist)
                        .setArtworkUri(Uri.parse(updatedTrack.highResThumbnailUrl))
                        .setDisplayTitle(updatedTrack.title)
                        .build()

                    val mediaItemBuilder = MediaItem.Builder()
                        .setMediaId(updatedTrack.id)
                        .setUri(resolvedStream.url)
                        .setMediaMetadata(mediaMetadata)

                    if (!resolvedStream.mimeType.isNullOrBlank()) {
                        mediaItemBuilder.setMimeType(resolvedStream.mimeType)
                    }

                    controller.setMediaItem(mediaItemBuilder.build(), startPositionMs)
                    controller.prepare()
                    if (pauseRequestedWhileResolving) {
                        // Jeda ditekan saat loading: siapkan lagu di posisinya, tunggu pengguna menekan putar.
                        controller.playWhenReady = false
                        pauseRequestedWhileResolving = false
                        _isPlaying.value = false
                    } else {
                        controller.play()
                    }
                    if (gen == playGen) resolvingTrack = false
                } else {
                    pendingTrackToPlay = updatedTrack
                    pendingStartPositionMs = startPositionMs
                    pendingFromAutoAdvance = fromAutoAdvance
                }

                // Pre-fetch next track in background for instantaneous next play!
                if (playlistQueue.isNotEmpty() && currentIndex + 1 < playlistQueue.size) {
                    val nextTrack = playlistQueue[currentIndex + 1]
                    launch(Dispatchers.IO) {
                        repository.getAudioStreamUrl(nextTrack.url, settingsManager.audioQuality.value)
                    }
                }
            } else {
                _isLoadingTrack.value = false
                Log.e("NexrifyMusicViewModel", "Failed to resolve stream URL for ${track.title}")
                if (gen == playGen) resolvingTrack = false
                if (gen == playGen) { lastPlayErrorReason = "STREAM_NOT_FOUND"; reportUnplayable(track) }
            }
          } finally {
            if (gen == playGen) resolvingTrack = false
          }
        }
    }

    fun togglePlayPause() {
        // Aplikasi baru dibuka lagi: lagu terakhir belum dimuat ke pemutar, mulai dari posisi tersimpan.
        if (restoredPending && mediaController?.currentMediaItem == null) {
            resumeRestored()
            return
        }
        // Lagu terakhir gagal diputar: tombol putar berarti "coba lagi lagu ini", bukan memutar sisa lagu lama di pemutar.
        _playFailure.value?.let { failed ->
            _playFailure.value = null
            forceNetworkOnce = null
            repository.invalidateStream(failed.url)
            playTrack(failed)
            return
        }
        // Lagu baru masih disiapkan: pemutar masih memegang lagu lama, jadi jangan dihidupkan. Tombol ini dicatat sebagai
        // permintaan jeda/lanjut untuk lagu yang sedang dimuat (dulu diabaikan, lalu lagu tetap diputar begitu siap).
        if (resolvingTrack) {
            pauseRequestedWhileResolving = !pauseRequestedWhileResolving
            if (pauseRequestedWhileResolving) {
                mediaController?.pause()
                _isPlaying.value = false
            }
            return
        }
        mediaController?.let { controller ->
            if (controller.isPlaying) {
                controller.pause()
            } else {
                controller.play()
            }
        }
    }

    /** Jeda musik untuk pengingat Maghrib. True kalau tadinya sedang diputar. */
    fun pauseForPrayer(): Boolean {
        val controller = mediaController ?: return false
        val wasPlaying = controller.isPlaying || controller.playWhenReady
        if (wasPlaying) controller.pause()
        return wasPlaying
    }

    /** Lanjutkan musik setelah popup Maghrib ditutup. */
    fun resumeAfterPrayer() {
        mediaController?.play()
    }

    /** Hentikan musik saat pengguna keluar dari aplikasi lewat popup Maghrib. Tidak diputar lagi otomatis. */
    fun stopForExit() {
        mediaController?.pause()
        _isPlaying.value = false
    }

    fun getProgress(): Float {
        val d = if (_duration.value > 0) _duration.value else ((_currentTrack.value?.durationSeconds ?: 0) * 1000L)
        return if (d > 0) (_playbackPosition.value.toFloat() / d.toFloat()).coerceIn(0f, 1f) else 0f
    }

    fun seekTo(positionMs: Long) {
        if (mubarBlocked()) return
        val target = positionMs.coerceAtLeast(0L)
        if (restoredPending && mediaController?.currentMediaItem == null) {
            resumeRestored(target)
            return
        }
        // Lagu baru masih disiapkan: seek akan jatuh ke lagu lama.
        if (resolvingTrack) return
        _playbackPosition.value = target
        lastSeekTimestamp = System.currentTimeMillis()
        isSeeking = true
        mediaController?.let { controller ->
            controller.seekTo(target)
            if (!controller.isPlaying) {
                controller.play()
            }
        }
    }

    fun getPositionMs(): Long = _playbackPosition.value

    fun skipNext(fromAuto: Boolean = false) {
        if (mubarBlocked()) return
        if (playlistQueue.isEmpty()) return
        val current = _currentTrack.value
        if (!fromAuto && current != null && trackStartTime > 0L) {
            val playedSec = (System.currentTimeMillis() - trackStartTime) / 1000L
            // Putaran lagu sudah dicatat saat pemutaran dimulai (onIsPlayingChanged); di sini cukup catat skip.
            if (playedSec in 1..14) {
                tasteManager.recordTrackSkipped(current)
            }
        }
        if (_repeatMode.value == Player.REPEAT_MODE_ONE && fromAuto) {
            _currentTrack.value?.let { playTrack(it, fromAutoAdvance = true) }
            return
        }
        val nextIndex = if (!network.isOnline()) {
            nextOfflineIndex()
        } else if (_isShuffle.value) {
            // Acak tanpa mengubah antrean asli dan tanpa mengulang lagu yang sudah keluar di putaran ini.
            val others = (0 until playlistQueue.size).filter { it != currentIndex }
            val fresh = others.filter { playlistQueue.getOrNull(it)?.id !in shufflePlayed }
            when {
                fresh.isNotEmpty() -> fresh.random()
                others.isNotEmpty() && _repeatMode.value == Player.REPEAT_MODE_ALL -> { shufflePlayed.clear(); others.random() }
                else -> -1
            }
        } else if (currentIndex + 1 < playlistQueue.size) {
            currentIndex + 1
        } else if (_repeatMode.value == Player.REPEAT_MODE_ALL) {
            0
        } else {
            -1
        }

        if (nextIndex in 0 until playlistQueue.size) {
            currentIndex = nextIndex
            val target = playlistQueue[nextIndex]
            playTrack(target, fromAutoAdvance = fromAuto)
            // Hampir habis: isi autoplay sesuai konteks (bukan radio dari lagu terakhir saja, supaya genre tidak melenceng).
            if (playlistQueue.size - nextIndex <= 3 && playlistQueue.isNotEmpty()) topUpAutoplay(target)
        } else {
            // Antrean habis. Kalau masih ada koneksi, coba isi autoplay sekali lagi sebelum berhenti.
            if (network.isOnline() && current != null && _repeatMode.value != Player.REPEAT_MODE_ALL) {
                topUpAutoplay(current)
            }
            _isPlaying.value = false
            mediaController?.pause()
        }
    }

    fun skipPrevious() {
        if (mubarBlocked()) return
        if (playlistQueue.isEmpty()) return
        // Perilaku standar pemutar musik: kalau lagu sudah berjalan lebih dari 3 detik, "Sebelumnya" mengulang lagu ini dari awal.
        val position = mediaController?.currentPosition ?: _playbackPosition.value
        if (!resolvingTrack && mediaController?.currentMediaItem != null && position > RESTART_THRESHOLD_MS) {
            restartCurrentTrack()
            return
        }
        val repeatAll = _repeatMode.value == Player.REPEAT_MODE_ALL
        val prevIndex = if (!network.isOnline()) {
            prevOfflineIndex()
        } else if (_isShuffle.value) {
            // Saat acak, "sebelumnya" = lagu yang benar-benar diputar sebelumnya, bukan tetangga di antrean.
            var found = -1
            while (playHistory.isNotEmpty() && found < 0) {
                val id = playHistory.pollLast() ?: break
                val idx = synchronized(playlistQueue) { playlistQueue.indexOfFirst { it.id == id } }
                if (idx >= 0 && idx != currentIndex) found = idx
            }
            found
        } else if (currentIndex - 1 >= 0) {
            currentIndex - 1
        } else if (repeatAll) {
            // Hanya saat Ulangi Semua lagu pertama boleh berputar ke lagu terakhir.
            playlistQueue.size - 1
        } else {
            -1
        }
        if (prevIndex !in 0 until playlistQueue.size) {
            // Tidak ada lagu sebelumnya (lagu pertama, atau riwayat acak kosong): ulang lagu ini, jangan loncat ke lagu lain.
            restartCurrentTrack()
            return
        }
        currentIndex = prevIndex
        suppressHistory = true
        playTrack(playlistQueue[prevIndex])
    }

    /** Kembali ke awal lagu yang sedang diputar tanpa mengubah status putar/jeda. */
    private fun restartCurrentTrack() {
        if (resolvingTrack) return
        if (restoredPending && mediaController?.currentMediaItem == null) {
            restoredPositionMs = 0L
            _playbackPosition.value = 0L
            saveSnapshot()
            return
        }
        val controller = mediaController ?: return
        _playbackPosition.value = 0L
        lastSeekTimestamp = System.currentTimeMillis()
        isSeeking = true
        controller.seekTo(0L)
    }

    fun toggleShuffle() {
        _isShuffle.value = !_isShuffle.value
        invalidatePreload()
        saveSnapshot()
    }

    fun toggleRepeat() {
        val next = when (_repeatMode.value) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        _repeatMode.value = next
        invalidatePreload()
        saveSnapshot()
        mediaController?.repeatMode = if (next == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        if (next == Player.REPEAT_MODE_ONE) {
            _currentTrack.value?.let { tasteManager.recordTrackRepeated(it) }
        }
    }

    fun toggleFavorite(track: Track) {
        val currentFavs = _favorites.value.toMutableList()
        val exists = currentFavs.any { it.id == track.id }
        if (exists) {
            currentFavs.removeAll { it.id == track.id }
            tasteManager.recordTrackUnliked(track)
        } else {
            currentFavs.add(track.copy(isFavorite = true))
            tasteManager.recordTrackLiked(track)
        }
        _favorites.value = currentFavs
        saveStoredFavorites(currentFavs)
        val noteStrings = id.nexrify.music.i18n.currentStrings()
        id.nexrify.music.ui.components.NexNotifier.success(
            if (exists) noteStrings.favRemoved(track.title) else noteStrings.favAdded(track.title),
            if (exists) noteStrings.favTitleRemoved else noteStrings.favTitleAdded
        )

        if (_currentTrack.value?.id == track.id) {
            _currentTrack.value = _currentTrack.value?.copy(isFavorite = !exists)
        }
    }

    // ---- Timer tidur & kecepatan putar ----
    private var sleepJob: kotlinx.coroutines.Job? = null
    /** Sisa waktu timer tidur dalam detik, null kalau mati. -1 berarti "sampai lagu ini selesai". */
    private val _sleepRemainingSec = MutableStateFlow<Int?>(null)
    val sleepRemainingSec = _sleepRemainingSec.asStateFlow()
    private var sleepEndOfTrackId: String? = null

    fun startSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        sleepEndOfTrackId = null
        val endAt = android.os.SystemClock.elapsedRealtime() + minutes * 60_000L
        _sleepRemainingSec.value = minutes * 60
        sleepJob = viewModelScope.launch {
            // Hitung dari jam nyata (bukan menjumlah delay) supaya tidak melenceng saat layar mati / Doze.
            while (true) {
                val leftMs = endAt - android.os.SystemClock.elapsedRealtime()
                if (leftMs <= 0L) break
                _sleepRemainingSec.value = ((leftMs + 999L) / 1000L).toInt()
                kotlinx.coroutines.delay(minOf(1000L, leftMs))
            }
            finishSleepTimer()
        }
    }

    fun startSleepUntilEndOfTrack() {
        sleepJob?.cancel()
        sleepEndOfTrackId = _currentTrack.value?.id
        _sleepRemainingSec.value = -1
        sleepJob = viewModelScope.launch {
            // Pantau sampai lagu berganti atau selesai, lalu jeda.
            while (_currentTrack.value?.id == sleepEndOfTrackId) {
                kotlinx.coroutines.delay(500L)
            }
            finishSleepTimer()
        }
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        sleepEndOfTrackId = null
        _sleepRemainingSec.value = null
    }

    private fun finishSleepTimer() {
        sleepJob = null
        sleepEndOfTrackId = null
        _sleepRemainingSec.value = null
        mediaController?.pause()
        val st = id.nexrify.music.i18n.currentStrings()
        id.nexrify.music.ui.components.NexNotifier.info(st.sleepFired, st.noteSleepTitle)
    }

    private val _playbackSpeed = MutableStateFlow(1f)
    val playbackSpeed = _playbackSpeed.asStateFlow()

    /* ---------------- Musik Bareng: kontrol pemutar dikunci selama di dalam ruangan ---------------- */

    @Volatile var mubarLocked: Boolean = false
        private set

    fun setMubarLocked(on: Boolean) { mubarLocked = on }

    private var lastMubarToast = 0L

    private fun mubarBlocked(): Boolean {
        if (!mubarLocked) return false
        val now = System.currentTimeMillis()
        if (now - lastMubarToast > 3_000L) {
            lastMubarToast = now
            id.nexrify.music.ui.components.MubarBubble.show()
        }
        return true
    }

    /** Dipanggil sinkronisasi Musik Bareng: loncat ke posisi bersama tanpa terhalang kunci. */
    fun mubarSeek(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        _playbackPosition.value = target
        mediaController?.let { c ->
            c.seekTo(target)
            if (!c.isPlaying) c.play()
        }
    }

    /** Lagu dihentikan oleh pemegang giliran: berhenti, kontrol tetap terkunci. */
    fun mubarPause() { mediaController?.pause() }

    /** Sinkronisasi Musik Bareng saat host menjeda: berhenti di posisi bersama. Kalau lagunya belum dimuat, muat dulu lalu jeda. */
    fun mubarHoldAt(track: Track, positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        val c = mediaController
        if (c != null && currentTrack.value?.id == track.id) {
            c.seekTo(target)
            c.pause()
            _playbackPosition.value = target
            return
        }
        playTrack(track, startPositionMs = target, fromMubar = true)
        viewModelScope.launch {
            repeat(30) {
                kotlinx.coroutines.delay(300L)
                if (isPlaying.value && currentTrack.value?.id == track.id) { mediaController?.pause(); return@launch }
            }
        }
    }

    /** Ruangan bubar / keluar: lagu bersama berhenti dan kontrol dibuka lagi. */
    fun mubarStop() {
        mubarLocked = false
        mediaController?.pause()
    }

    private val _voiceStyle = MutableStateFlow(VoiceStyle.NORMAL)
    val voiceStyle = _voiceStyle.asStateFlow()

    /** Gaya suara: mengatur kecepatan, nada, dan gema sekaligus. Kembali ke Normal tiap aplikasi dibuka ulang, sama seperti kecepatan. */
    fun setVoiceStyle(style: VoiceStyle) {
        _voiceStyle.value = style
        _playbackSpeed.value = style.speed
        mediaController?.playbackParameters = androidx.media3.common.PlaybackParameters(style.speed, style.pitch)
        id.nexrify.music.service.PlaybackService.setReverb(style.reverb)
    }

    fun setPlaybackSpeed(speed: Float) {
        // Memilih kecepatan manual berarti keluar dari gaya suara: nada dikembalikan normal dan gema dimatikan.
        if (_voiceStyle.value != VoiceStyle.NORMAL) {
            _voiceStyle.value = VoiceStyle.NORMAL
            id.nexrify.music.service.PlaybackService.setReverb(false)
        }
        _playbackSpeed.value = speed
        mediaController?.playbackParameters = androidx.media3.common.PlaybackParameters(speed, 1f)
    }

    fun expandPlayer(expand: Boolean) {
        _isPlayerExpanded.value = expand
    }



    fun logout() {
        id.nexrify.music.data.auth.AuthManager.getInstance().logout()
    }

    /**
     * Keluar dari akun Nexrify: hentikan musik yang sedang diputar dan kosongkan semua status pemutar
     * (antrian, lagu aktif, snapshot, timer tidur, widget) supaya tidak terbawa ke akun berikutnya.
     * Dipanggil sebelum data akun dihapus dari perangkat.
     */
    fun resetSession() {
        playJob?.cancel()
        playbackContext = null
        resetQueueBookkeeping()
        _playFailure.value = null
        resultsQuery = ""
        sleepJob?.cancel()
        sleepEndOfTrackId = null
        _sleepRemainingSec.value = null
        stopProgressTracking()
        mediaController?.let { c ->
            runCatching {
                c.pause()
                c.stop()
                c.clearMediaItems()
                c.playbackParameters = androidx.media3.common.PlaybackParameters(1f, 1f)
                id.nexrify.music.service.PlaybackService.setReverb(false)
            }
        }
        synchronized(playlistQueue) { playlistQueue.clear() }
        currentIndex = -1
        restoredPending = false
        restoredPositionMs = 0L
        _currentTrack.value = null
        _isPlaying.value = false
        _isLoadingTrack.value = false
        _playbackPosition.value = 0L
        _duration.value = 0L
        _isPlayerExpanded.value = false
        _isShuffle.value = false
        _repeatMode.value = Player.REPEAT_MODE_OFF
        _playbackSpeed.value = 1f
        _voiceStyle.value = VoiceStyle.NORMAL
        _currentLyrics.value = null
        _isLoadingLyrics.value = false
        _searchResults.value = emptyList()
        _searchOthers.value = emptyList()
        _suggestions.value = emptyList()
        publishQueue()
        playbackStore.clear()
        PlaybackBridge.isFavorite.value = false
        PlaybackBridge.isLoading.value = false
        id.nexrify.music.NexrifyWidgetProvider.reset(getApplication<android.app.Application>())
    }

    /** Muat ulang beranda untuk akun yang baru masuk, bukan sisa data akun sebelumnya. */
    fun refreshAfterLogin() {
        _homeSections.value = emptyList()
        loadTrending(forceRefresh = true)
    }

    override fun onCleared() {
        super.onCleared()
        try {
            getApplication<android.app.Application>().unregisterReceiver(mediaActionReceiver)
        } catch (_: Exception) {}
        saveSnapshot()
        PlaybackBridge.onToggleFavorite = null
        stopProgressTracking()
        suggestJob?.cancel()
        controllerFuture?.let { MediaController.releaseFuture(it) }
    }

    private val DISCOVER_QUERIES = listOf(
        "lagu galau indonesia terbaru" to "Teman Galau",
        "lagu santai sore hari" to "Santai Sore",
        "dj viral tiktok slow bass" to "Lagi Viral",
        "lagu semangat pagi" to "Semangat Pagi",
        "lagu indie indonesia" to "Indie Pilihan",
        "lagu pop barat terbaru" to "Pop Barat Terbaru",
        "lagu akustik cafe" to "Akustik Cafe",
        "lagu jawa campursari terbaru" to "Campursari",
        "lagu k-pop terbaru" to "K-Pop Hari Ini",
        "lagu lofi belajar" to "Lo-Fi Fokus",
        "lagu rock klasik" to "Rock Klasik",
        "lagu anime opening" to "Anime Pilihan",
        "lagu religi islami" to "Religi",
        "lagu dangdut koplo" to "Dangdut Koplo"
    )
}

/** Gaya suara pemutar. Nada ikut berubah bersama kecepatan, seperti versi speed up / slowed di internet. */
enum class VoiceStyle(val speed: Float, val pitch: Float, val reverb: Boolean) {
    NORMAL(1f, 1f, false),
    SPEED_UP(1.25f, 1.25f, false),
    SLOWED_REVERB(0.85f, 0.85f, true)
}
