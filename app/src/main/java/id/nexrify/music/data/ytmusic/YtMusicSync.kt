package id.nexrify.music.data.ytmusic

import android.content.Context
import android.content.SharedPreferences
import id.nexrify.music.data.auth.AuthManager
import id.nexrify.music.data.download.OfflineManager
import id.nexrify.music.data.model.Track
import id.nexrify.music.data.playlist.PlaylistManager
import id.nexrify.music.data.remote.MusicRepository
import id.nexrify.music.data.settings.SettingsManager
import id.nexrify.music.util.CrashReporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

enum class LibraryError { NOT_LOGGED_IN, SESSION_EXPIRED, NETWORK }

/** [complete] false berarti sebagian halaman gagal diambil: lagu yang sudah didapat tetap dipakai, tapi tidak ada yang dihapus. */
data class LibraryFetchResult(
    val tracks: List<Track>,
    val error: LibraryError? = null
) {
    val complete: Boolean get() = error == null
}

sealed class YtmSyncState {
    object Idle : YtmSyncState()
    object Syncing : YtmSyncState()
    data class Done(val total: Int, val added: Int, val queuedDownloads: Int, val at: Long) : YtmSyncState()
    data class Failed(val error: LibraryError) : YtmSyncState()
}

/**
 * Menyinkronkan Library akun YouTube Music yang terhubung ke playlist "YT Music" di Nexrify.
 *
 * Catatan penting: daftar "Download" di aplikasi YT Music hanya disimpan lokal di ponsel dan tidak bisa dibaca
 * dari akun, jadi yang disinkronkan adalah Library akun (lagu yang disimpan/di-download di YT Music umumnya
 * ikut masuk Library). Playlist dibuat otomatis; lagu yang ditambahkan sendiri oleh pengguna ke playlist itu
 * tidak ikut terhapus.
 */
class YtMusicSync private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CrashReporter.handler)
    private val lock = Mutex()
    private val repository = MusicRepository()

    private val _autoSync = MutableStateFlow(prefs.getBoolean(KEY_AUTO_SYNC, true))
    val autoSync: StateFlow<Boolean> = _autoSync.asStateFlow()

    private val _autoDownload = MutableStateFlow(prefs.getBoolean(KEY_AUTO_DOWNLOAD, false))
    val autoDownload: StateFlow<Boolean> = _autoDownload.asStateFlow()

    private val _lastSyncAt = MutableStateFlow(prefs.getLong(KEY_LAST_SYNC, 0L))
    val lastSyncAt: StateFlow<Long> = _lastSyncAt.asStateFlow()

    private val _lastCount = MutableStateFlow(prefs.getInt(KEY_LAST_COUNT, 0))
    val lastCount: StateFlow<Int> = _lastCount.asStateFlow()

    private val _state = MutableStateFlow<YtmSyncState>(YtmSyncState.Idle)
    val state: StateFlow<YtmSyncState> = _state.asStateFlow()

    @Volatile private var lastAttemptAt = 0L

    fun setAutoSync(on: Boolean) {
        _autoSync.value = on
        prefs.edit().putBoolean(KEY_AUTO_SYNC, on).apply()
        if (on) scope.launch { maybeAutoSync(force = false) }
    }

    fun setAutoDownload(on: Boolean) {
        _autoDownload.value = on
        prefs.edit().putBoolean(KEY_AUTO_DOWNLOAD, on).apply()
        if (on) scope.launch { runCatching { sync() } }
    }

    private fun startWatching() {
        // Segera sinkron saat akun YouTube baru dihubungkan (cookie berubah), lalu cek berkala selama proses hidup.
        scope.launch {
            val auth = AuthManager.getInstance()
            auth.authState.collect { acc ->
                if (acc == null) return@collect
                val sig = acc.cookie.hashCode()
                val changed = prefs.getInt(KEY_COOKIE_SIG, 0) != sig
                if (changed) prefs.edit().putInt(KEY_COOKIE_SIG, sig).apply()
                delay(2_500) // beri waktu profil akun selesai dimuat
                maybeAutoSync(force = changed)
            }
        }
        scope.launch {
            while (true) {
                delay(30 * 60_000L)
                maybeAutoSync(force = false)
            }
        }
    }

    private suspend fun maybeAutoSync(force: Boolean) {
        if (!_autoSync.value) return
        if (!AuthManager.getInstance().isLoggedIn()) return
        val now = System.currentTimeMillis()
        if (now - lastAttemptAt < MIN_RETRY_MS) return
        if (!force && now - _lastSyncAt.value < AUTO_INTERVAL_MS) return
        sync()
    }

    /** Sinkron sekarang. Aman dipanggil dari mana saja; kalau sedang berjalan, panggilan kedua diabaikan. */
    suspend fun sync(): YtmSyncState {
        if (!lock.tryLock()) return _state.value
        lastAttemptAt = System.currentTimeMillis()
        try {
            if (!AuthManager.getInstance().isLoggedIn()) {
                return YtmSyncState.Failed(LibraryError.NOT_LOGGED_IN).also { _state.value = it }
            }
            _state.value = YtmSyncState.Syncing
            val res = repository.getLibrarySongs()
            if (res.tracks.isEmpty()) {
                // Kosong tidak pernah menghapus apa pun (cookie kedaluwarsa bisa terlihat seperti library kosong).
                val st = res.error?.let { YtmSyncState.Failed(it) }
                    ?: YtmSyncState.Done(0, 0, 0, System.currentTimeMillis())
                _state.value = st
                if (st is YtmSyncState.Done) markSynced(0)
                return st
            }

            val pm = PlaylistManager.getInstance(appContext)
            val previous = loadSyncedIds()
            val fetched = res.tracks
            val fetchedIds = fetched.map { it.id }.toHashSet()
            val existing = pm.playlists.value.firstOrNull { it.id == prefs.getString(KEY_PLAYLIST_ID, null) }

            val playlistId = if (existing == null) {
                pm.createPlaylistWithTracks(PLAYLIST_NAME, fetched).id
            } else {
                // Lagu tambahan pengguna sendiri (bukan dari sinkron) dipertahankan.
                val userAdded = existing.tracks.filter { it.id !in previous && it.id !in fetchedIds }
                val merged = if (res.complete) {
                    fetched + userAdded
                } else {
                    (fetched + existing.tracks).distinctBy { it.id }
                }
                pm.replaceTracks(existing.id, merged)
                existing.id
            }
            prefs.edit().putString(KEY_PLAYLIST_ID, playlistId).apply()
            saveSyncedIds(if (res.complete) fetchedIds else previous + fetchedIds)

            val added = fetched.count { it.id !in previous }
            val queued = if (_autoDownload.value) queueDownloads(fetched) else 0
            markSynced(fetched.size)

            val done = YtmSyncState.Done(fetched.size, added, queued, System.currentTimeMillis())
            _state.value = if (res.error != null) YtmSyncState.Failed(res.error) else done
            return _state.value
        } catch (e: kotlinx.coroutines.CancellationException) {
            _state.value = YtmSyncState.Idle
            throw e
        } catch (e: Throwable) {
            CrashReporter.logNonFatal(e)
            return YtmSyncState.Failed(LibraryError.NETWORK).also { _state.value = it }
        } finally {
            lock.unlock()
        }
    }

    private fun queueDownloads(tracks: List<Track>): Int {
        val off = runCatching { OfflineManager.getInstance() }.getOrNull() ?: return 0
        val quality = SettingsManager.getInstance().downloadQuality.value
        val pending = off.downloads.value
        val todo = tracks.asSequence()
            .filter { !off.isDownloaded(it.id) && pending[it.id] == null }
            .take(AUTO_DOWNLOAD_CAP)
            .toList()
        todo.forEach { runCatching { off.enqueue(it, quality) } }
        return todo.size
    }

    private fun markSynced(count: Int) {
        val now = System.currentTimeMillis()
        _lastSyncAt.value = now
        _lastCount.value = count
        prefs.edit().putLong(KEY_LAST_SYNC, now).putInt(KEY_LAST_COUNT, count).apply()
    }

    private fun loadSyncedIds(): Set<String> =
        prefs.getString(KEY_SYNCED_IDS, null)?.split(',')?.filter { it.isNotBlank() }?.toHashSet() ?: emptySet()

    private fun saveSyncedIds(ids: Set<String>) {
        prefs.edit().putString(KEY_SYNCED_IDS, ids.joinToString(",")).apply()
    }

    companion object {
        private const val PREF_NAME = "nexrify_ytm_sync"
        private const val KEY_AUTO_SYNC = "auto_sync"
        private const val KEY_AUTO_DOWNLOAD = "auto_download"
        private const val KEY_LAST_SYNC = "last_sync_at"
        private const val KEY_LAST_COUNT = "last_count"
        private const val KEY_PLAYLIST_ID = "playlist_id"
        private const val KEY_SYNCED_IDS = "synced_ids"
        private const val KEY_COOKIE_SIG = "cookie_sig"
        const val PLAYLIST_NAME = "YT Music"
        private const val AUTO_INTERVAL_MS = 6 * 60 * 60_000L
        private const val MIN_RETRY_MS = 3 * 60_000L
        /** Batas lagu yang diantrekan otomatis per sinkron, supaya kuota dan penyimpanan tidak habis sekaligus. */
        const val AUTO_DOWNLOAD_CAP = 50

        @Volatile private var instance: YtMusicSync? = null

        /** Aman dipanggil berulang; pengamatan akun hanya dimulai sekali. */
        fun init(context: Context): YtMusicSync =
            instance ?: synchronized(this) {
                instance ?: YtMusicSync(context).also {
                    instance = it
                    it.startWatching()
                }
            }

        fun get(context: Context): YtMusicSync = init(context)
    }
}
