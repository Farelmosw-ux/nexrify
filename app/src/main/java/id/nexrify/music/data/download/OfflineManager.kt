package id.nexrify.music.data.download

import id.nexrify.music.data.account.AccountManager

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import id.nexrify.music.data.auth.AuthManager
import id.nexrify.music.data.auth.UserAccount
import id.nexrify.music.data.model.Track
import id.nexrify.music.data.remote.HttpClientProvider
import id.nexrify.music.data.remote.MusicRepository
import id.nexrify.music.data.settings.AudioQuality
import id.nexrify.music.service.OfflineDownloadService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.io.RandomAccessFile
import android.os.StatFs
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.ArrayDeque

/** Lagu yang sudah diunduh dan siap diputar tanpa internet. */
data class OfflineTrack(
    val track: Track,
    val sizeBytes: Long,
    val mimeType: String?,
    val downloadedAt: Long
)

sealed class DownloadState {
    object Queued : DownloadState()
    data class Downloading(val progress: Float) : DownloadState()
    /** Menunggu internet kembali, atau menunggu giliran coba ulang otomatis. Bagian yang sudah terunduh dipertahankan. */
    data class Waiting(val retryIn: Int = 0) : DownloadState()
    /** Dijeda pengguna. Dilanjutkan dari bagian yang sudah terunduh. */
    object Paused : DownloadState()
    data class Failed(val message: String, val storageFull: Boolean = false) : DownloadState()
}

/** Pemakaian dan sisa penyimpanan HP, untuk ditampilkan di tab Offline. */
data class StorageInfo(val offlineBytes: Long, val freeBytes: Long, val totalBytes: Long)

data class DownloadItem(val track: Track, val state: DownloadState)

/**
 * Unduhan lagu offline.
 *
 *  - Disimpan di penyimpanan privat aplikasi (filesDir), bukan galeri, Downloads, atau MediaStore,
 *    jadi tidak muncul di pengelola file dan hanya bisa diputar dari dalam Nexrify.
 *  - Terikat ke akun yang sedang masuk: setiap akun punya folder dan daftar sendiri, dan akun lain tidak
 *    melihat unduhan akun ini. Tanpa login dipakai folder tamu.
 */
class OfflineManager private constructor(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + id.nexrify.music.util.CrashReporter.handler)
    private val repository = MusicRepository()

    private var accountKey: String = keyFor(AccountManager.getInstance().userId())

    private val _tracks = MutableStateFlow<List<OfflineTrack>>(emptyList())
    val offlineTracks: StateFlow<List<OfflineTrack>> = _tracks.asStateFlow()

    private val _downloads = MutableStateFlow<Map<String, DownloadItem>>(emptyMap())
    /** Unduhan yang sedang antre, berjalan, atau gagal. Yang selesai pindah ke [offlineTracks]. */
    val downloads: StateFlow<Map<String, DownloadItem>> = _downloads.asStateFlow()

    private val queue = ArrayDeque<Pair<Track, AudioQuality>>()
    private var worker: Job? = null
    @Volatile private var activeId: String? = null
    @Volatile private var activeJob: Job? = null
    @Volatile private var activeEntry: Pair<Track, AudioQuality>? = null
    /** Jeda diminta pengguna: unduhan aktif berhenti tapi bagian yang sudah ada disimpan. */
    @Volatile private var pausing = false
    private val network by lazy { runCatching { id.nexrify.music.data.network.NetworkMonitor.getInstance() }.getOrNull() }

    private val _paused = MutableStateFlow(false)
    /** True kalau pengguna menjeda semua unduhan. */
    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    init {
        reload()
        restoreQueue()
        scope.launch {
            AccountManager.getInstance().user.collect { account ->
                val key = keyFor(account?.id)
                if (key != accountKey) {
                    cancelEverything()
                    accountKey = key
                    reload()
                    restoreQueue()
                }
            }
        }
    }

    // ------------------------------------------------------------------ query

    fun localFile(trackId: String): File? {
        if (_tracks.value.none { it.track.id == trackId }) return null
        return File(dirFor(accountKey), safeName(trackId) + AUDIO_EXT).takeIf { it.exists() }
    }

    fun localThumb(trackId: String): File? {
        if (_tracks.value.none { it.track.id == trackId }) return null
        return File(dirFor(accountKey), safeName(trackId) + THUMB_EXT).takeIf { it.exists() }
    }

    fun mimeOf(trackId: String): String? = _tracks.value.firstOrNull { it.track.id == trackId }?.mimeType

    fun isDownloaded(trackId: String): Boolean = _tracks.value.any { it.track.id == trackId }

    // ------------------------------------------------------------------ actions

    fun enqueue(track: Track, quality: AudioQuality) {
        if (isDownloaded(track.id)) return
        val existing = _downloads.value[track.id]
        if (existing != null && existing.state !is DownloadState.Failed) return
        setState(track, if (_paused.value) DownloadState.Paused else DownloadState.Queued)
        synchronized(queue) {
            queue.removeAll { it.first.id == track.id }
            queue.addLast(track to quality)
        }
        persistQueue()
        startService()
        ensureWorker()
    }

    fun retry(trackId: String, quality: AudioQuality) {
        val item = _downloads.value[trackId] ?: return
        enqueue(item.track, quality)
    }

    /** Coba ulang semua unduhan yang gagal sekaligus (bagian yang sudah terunduh dilanjutkan). */
    fun retryAllFailed(quality: AudioQuality) {
        _downloads.value.values.filter { it.state is DownloadState.Failed }.forEach { enqueue(it.track, quality) }
    }

    /** Batalkan unduhan yang antre atau berjalan, atau buang yang gagal dari daftar. Bagian yang sudah terunduh dihapus. */
    fun cancel(trackId: String) {
        synchronized(queue) { queue.removeAll { it.first.id == trackId } }
        if (activeId == trackId) activeJob?.cancel()
        _downloads.update { it - trackId }
        discardPartial(trackId)
        persistQueue()
    }

    /** Jeda semua unduhan. Yang sedang berjalan berhenti dan nanti dilanjutkan dari titik yang sama. */
    fun pauseAll() {
        if (_paused.value) return
        _paused.value = true
        pausing = true
        synchronized(queue) { queue.forEach { (t, _) -> setState(t, DownloadState.Paused) } }
        activeJob?.cancel()
    }

    fun resumeAll() {
        if (!_paused.value) return
        _paused.value = false
        pausing = false
        _downloads.update { map -> map.mapValues { (_, v) -> if (v.state is DownloadState.Paused) v.copy(state = DownloadState.Queued) else v } }
        startService()
        ensureWorker()
    }

    /** Berapa banyak yang dipakai unduhan, dan sisa ruang kosong HP. */
    fun storageInfo(): StorageInfo {
        val stat = runCatching { StatFs(context.filesDir.path) }.getOrNull()
        return StorageInfo(
            offlineBytes = _tracks.value.sumOf { it.sizeBytes },
            freeBytes = stat?.availableBytes ?: 0L,
            totalBytes = stat?.totalBytes ?: 0L
        )
    }

    fun delete(trackId: String) {
        val dir = dirFor(accountKey)
        val name = safeName(trackId)
        File(dir, name + AUDIO_EXT).delete()
        File(dir, name + THUMB_EXT).delete()
        val updated = _tracks.value.filterNot { it.track.id == trackId }
        _tracks.value = updated
        writeIndex(accountKey, updated)
    }

    fun deleteAll() {
        val dir = dirFor(accountKey)
        dir.listFiles()?.forEach { it.delete() }
        _tracks.value = emptyList()
    }

    // ------------------------------------------------------------------ worker

    private fun ensureWorker() {
        synchronized(queue) {
            if (worker != null) return
            val job = scope.launch(start = CoroutineStart.LAZY) {
                while (true) {
                    // Dijeda: tunggu sampai dilanjutkan.
                    if (_paused.value) _paused.first { !it }
                    val next = synchronized(queue) {
                        val n = queue.pollFirst()
                        if (n == null) worker = null
                        n
                    } ?: break
                    val (track, quality) = next
                    activeEntry = next
                    activeId = track.id
                    val child = launch { runDownload(track, quality) }
                    activeJob = child
                    child.join()
                    activeId = null
                    activeJob = null
                    activeEntry = null
                    persistQueue()
                }
            }
            worker = job
            job.start()
        }
    }

    private suspend fun runDownload(track: Track, quality: AudioQuality) {
        val key = accountKey
        val dir = dirFor(key).also { it.mkdirs() }
        val name = safeName(track.id)
        val part = File(dir, "$name.part")
        val meta = File(dir, "$name.part.json")
        val dest = File(dir, name + AUDIO_EXT)
        try {
            if (storageInfo().freeBytes < MIN_FREE_BYTES) {
                setState(track, DownloadState.Failed("Penyimpanan penuh", storageFull = true))
                return
            }
            var attempt = 0
            while (true) {
                try {
                    awaitOnline(track)
                    setState(track, DownloadState.Downloading(0f))
                    val stream = repository.getAudioStream(
                        track.url, quality,
                        runCatching { id.nexrify.music.data.settings.SettingsManager.getInstance().downloadSubQuality.value }.getOrNull()?.takeIf { it.parent == quality }
                    ) ?: throw NonRetryable("Alamat audio tidak ditemukan")

                    // Lanjutkan bagian lama hanya kalau formatnya sama; format beda berarti isi file beda, mulai dari awal.
                    val savedMime = runCatching { if (meta.exists()) meta.readText() else null }.getOrNull()
                    if (part.exists() && savedMime != (stream.mimeType ?: "")) part.delete()
                    runCatching { meta.writeText(stream.mimeType ?: "") }

                    var lastPercent = -1
                    val size = fetchToFile(stream.url, part, resume = true) { progress ->
                        val pct = (progress * 100f).toInt()
                        if (pct != lastPercent) {
                            lastPercent = pct
                            setState(track, DownloadState.Downloading(progress))
                        }
                    }
                    if (size <= 0L) throw IOException("File kosong")
                    if (dest.exists()) dest.delete()
                    if (!part.renameTo(dest)) throw IOException("Gagal menyimpan file")
                    meta.delete()

                    // Sampul disimpan juga supaya tampil saat offline. Kalau gagal, lagu tetap berhasil diunduh.
                    runCatching { fetchToFile(track.highResThumbnailUrl, File(dir, name + THUMB_EXT)) {} }

                    if (key != accountKey) {
                        dest.delete()
                        File(dir, name + THUMB_EXT).delete()
                        return
                    }
                    val entry = OfflineTrack(
                        track = track.copy(streamUrl = null, isFavorite = false),
                        sizeBytes = size,
                        mimeType = stream.mimeType,
                        downloadedAt = System.currentTimeMillis()
                    )
                    val updated = _tracks.value.filterNot { it.track.id == track.id } + entry
                    _tracks.value = updated
                    writeIndex(key, updated)
                    _downloads.update { it - track.id }
                    return
                } catch (e: CancellationException) {
                    throw e
                } catch (e: NonRetryable) {
                    throw e
                } catch (e: Exception) {
                    if (isStorageFull(e)) throw e
                    attempt++
                    if (attempt > MAX_RETRIES) throw e
                    // Jeda bertahap (3, 8, 20 detik) lalu lanjut dari bagian yang sudah terunduh.
                    val wait = RETRY_DELAYS[(attempt - 1).coerceAtMost(RETRY_DELAYS.lastIndex)]
                    for (left in wait downTo 1) {
                        setState(track, DownloadState.Waiting(left))
                        delay(1000)
                    }
                }
            }
        } catch (e: CancellationException) {
            if (pausing) {
                // Dijeda: simpan bagian yang ada, kembali ke depan antrean sebagai Paused.
                setState(track, DownloadState.Paused)
                synchronized(queue) { queue.addFirst(track to quality) }
            } else {
                // Dibatalkan: buang bagian yang sudah terunduh.
                part.delete(); meta.delete()
                _downloads.update { it - track.id }
            }
            throw e
        } catch (e: Exception) {
            // Gagal: bagian yang sudah terunduh DIPERTAHANKAN supaya "Coba ulang" melanjutkan, bukan mengulang dari nol.
            val full = isStorageFull(e)
            val reason = if (full) "Penyimpanan penuh" else (e.message ?: "Gagal mengunduh")
            setState(track, DownloadState.Failed(reason, storageFull = full))
            id.nexrify.music.util.CrashReporter.reportEvent(
                "download", "Unduhan gagal: " + (if (full) "penyimpanan penuh" else (e.message ?: e.javaClass.simpleName)), e,
                mapOf("track" to track.id)
            )
        }
    }

    /** Kesalahan yang percuma diulang (mis. alamat audio tidak ketemu). */
    private class NonRetryable(message: String) : IOException(message)

    private fun isStorageFull(e: Throwable): Boolean {
        val m = (e.message ?: "") + (e.cause?.message ?: "")
        return m.contains("ENOSPC", true) || m.contains("No space left", true)
    }

    /** Tidak ada internet: tampilkan Menunggu dan tahan sampai online lagi (bisa dibatalkan). */
    private suspend fun awaitOnline(track: Track) {
        val net = network ?: return
        if (net.isOnline()) return
        setState(track, DownloadState.Waiting(0))
        net.online.first { it }
        delay(500)
    }

    private fun discardPartial(trackId: String) {
        val dir = dirFor(accountKey)
        val name = safeName(trackId)
        File(dir, "$name.part").delete()
        File(dir, "$name.part.json").delete()
    }

    /**
     * Unduh bertahap pakai header Range, sama seperti pemutar, supaya tidak dibatasi server.
     * Dengan [resume], bagian yang sudah ada di [target] dilanjutkan; kalau server mengabaikan Range (membalas 200 penuh),
     * file dikosongkan dan diunduh ulang dari awal agar tidak rusak.
     */
    private suspend fun fetchToFile(url: String, target: File, resume: Boolean = false, onProgress: (Float) -> Unit): Long {
        var offset = if (resume && target.exists()) target.length() else 0L
        var total = -1L
        val buffer = ByteArray(32 * 1024)
        val client = HttpClientProvider.client
        RandomAccessFile(target, "rw").use { out ->
            if (offset == 0L) out.setLength(0)
            out.seek(offset)
            while (true) {
                currentCoroutineContext().ensureActive()
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Range", "bytes=$offset-${offset + CHUNK - 1}")
                    .build()
                var chunkBytes = 0L
                var whole = false
                var restarted = false
                client.newCall(request).execute().use { response ->
                    if (response.code == 416 && offset > 0) {
                        // Server bilang offset di luar jangkauan: kalau persis sama dengan ukuran file, unduhan sudah lengkap;
                        // kalau tidak, bagian lama tidak cocok, jadi mulai lagi dari awal.
                        val size = response.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                        if (size != null && size == offset) {
                            total = size
                            whole = true
                        } else {
                            offset = 0L
                            out.setLength(0)
                            out.seek(0)
                            restarted = true
                        }
                        return@use
                    }
                    if (response.code != 206 && response.code != 200) throw IOException("HTTP ${response.code}")
                    val range = response.header("Content-Range")
                    if (range != null) {
                        total = range.substringAfter('/').toLongOrNull() ?: total
                    } else if (response.code == 200) {
                        total = response.body?.contentLength() ?: -1L
                        whole = true
                        if (offset > 0) { offset = 0L; out.setLength(0); out.seek(0) }
                    }
                    val input = response.body?.byteStream() ?: throw IOException("Respons kosong")
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        chunkBytes += n
                        offset += n
                        if (total > 0) onProgress((offset.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                    }
                }
                if (restarted) continue
                if (whole || chunkBytes == 0L || (total in 1..offset)) break
            }
            // Ukuran harus cocok dengan yang dijanjikan server; kalau tidak, ada bagian yang hilang, jadi ulangi.
            if (total > 0 && out.length() != total) throw IOException("Ukuran file tidak cocok")
        }
        return target.length()
    }

    // ------------------------------------------------------------------ helpers

    private fun setState(track: Track, state: DownloadState) {
        _downloads.update { it + (track.id to DownloadItem(track, state)) }
    }

    private fun startService() {
        try {
            ContextCompat.startForegroundService(context, Intent(context, OfflineDownloadService::class.java))
        } catch (_: Exception) {
            // Tidak boleh memulai layanan dari latar belakang: unduhan tetap jalan selama proses hidup.
        }
    }

    private fun cancelEverything() {
        synchronized(queue) { queue.clear() }
        pausing = false
        _paused.value = false
        activeJob?.cancel()
        _downloads.value = emptyMap()
        _tracks.value = emptyList()
    }

    private fun reload() {
        _tracks.value = readIndex(accountKey)
    }

    // ------------------------------------------------------------------ antrean tersimpan

    private fun queueFile() = File(dirFor(accountKey), QUEUE_FILE)

    /** Simpan antrean (termasuk yang sedang berjalan) supaya unduhan berlanjut setelah aplikasi dibuka lagi. */
    private fun persistQueue() {
        runCatching {
            val items = synchronized(queue) { listOfNotNull(activeEntry) + queue.toList() }
                .distinctBy { it.first.id }
            val file = queueFile()
            if (items.isEmpty()) { file.delete(); return }
            file.parentFile?.mkdirs()
            val arr = JSONArray()
            items.forEach { (t, q) ->
                arr.put(JSONObject().apply {
                    put("id", t.id); put("url", t.url); put("title", t.title); put("artist", t.artist)
                    put("thumbnailUrl", t.thumbnailUrl); put("durationSeconds", t.durationSeconds)
                    put("quality", q.name)
                })
            }
            file.writeText(arr.toString())
        }
    }

    private fun restoreQueue() {
        val restored = runCatching {
            val file = queueFile()
            if (!file.exists()) return@runCatching emptyList<Pair<Track, AudioQuality>>()
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.getString("id")
                    if (isDownloaded(id)) continue
                    val quality = runCatching { AudioQuality.valueOf(o.optString("quality")) }.getOrDefault(AudioQuality.HIGH)
                    add(
                        Track(
                            id = id, url = o.getString("url"), title = o.getString("title"), artist = o.getString("artist"),
                            thumbnailUrl = o.optString("thumbnailUrl", ""), durationSeconds = o.optLong("durationSeconds", 0L)
                        ) to quality
                    )
                }
            }
        }.getOrDefault(emptyList())
        if (restored.isEmpty()) return
        synchronized(queue) { restored.forEach { (t, q) -> if (queue.none { it.first.id == t.id }) queue.addLast(t to q) } }
        restored.forEach { (t, _) -> if (_downloads.value[t.id] == null) setState(t, DownloadState.Queued) }
        startService()
        ensureWorker()
    }

    private fun dirFor(key: String) = File(context.filesDir, "offline/$key")

    private fun safeName(id: String) = id.replace(Regex("[^A-Za-z0-9_-]"), "_")

    private fun readIndex(key: String): List<OfflineTrack> {
        val file = File(dirFor(key), INDEX_FILE)
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText())
            val list = ArrayList<OfflineTrack>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.getString("id")
                if (!File(dirFor(key), safeName(id) + AUDIO_EXT).exists()) continue
                list.add(
                    OfflineTrack(
                        track = Track(
                            id = id,
                            url = o.getString("url"),
                            title = o.getString("title"),
                            artist = o.getString("artist"),
                            thumbnailUrl = o.optString("thumbnailUrl", ""),
                            durationSeconds = o.optLong("durationSeconds", 0L)
                        ),
                        sizeBytes = o.optLong("sizeBytes", 0L),
                        mimeType = o.optString("mimeType", "").ifBlank { null },
                        downloadedAt = o.optLong("downloadedAt", 0L)
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeIndex(key: String, list: List<OfflineTrack>) {
        try {
            val dir = dirFor(key).also { it.mkdirs() }
            val arr = JSONArray()
            list.forEach { e ->
                arr.put(JSONObject().apply {
                    put("id", e.track.id)
                    put("url", e.track.url)
                    put("title", e.track.title)
                    put("artist", e.track.artist)
                    put("thumbnailUrl", e.track.thumbnailUrl)
                    put("durationSeconds", e.track.durationSeconds)
                    put("sizeBytes", e.sizeBytes)
                    put("mimeType", e.mimeType ?: "")
                    put("downloadedAt", e.downloadedAt)
                })
            }
            File(dir, INDEX_FILE).writeText(arr.toString())
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val AUDIO_EXT = ".nxa"
        private const val THUMB_EXT = ".jpg"
        private const val INDEX_FILE = "index.json"
        private const val QUEUE_FILE = "queue.json"
        /** Ruang kosong minimum sebelum mulai mengunduh sebuah lagu. */
        private const val MIN_FREE_BYTES = 80L * 1024L * 1024L
        private const val MAX_RETRIES = 3
        private val RETRY_DELAYS = intArrayOf(3, 8, 20)
        private const val CHUNK = 1024L * 1024L
        private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

        @Volatile
        private var instance: OfflineManager? = null

        fun init(context: Context): OfflineManager =
            instance ?: synchronized(this) {
                instance ?: OfflineManager(context.applicationContext).also { instance = it }
            }

        fun getInstance(): OfflineManager =
            instance ?: throw IllegalStateException("OfflineManager belum di inisialisasi")

        /** Kunci folder per akun. Tidak memakai email mentah sebagai nama folder. */
        fun keyFor(accountId: String?): String {
            if (accountId.isNullOrBlank()) return "guest"
            val digest = MessageDigest.getInstance("SHA-256").digest(("nx:" + accountId).toByteArray())
            return digest.take(8).joinToString("") { "%02x".format(it) }
        }
    }
}
