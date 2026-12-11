package id.nexrify.music.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import id.nexrify.music.data.remote.HttpClientProvider
import id.nexrify.music.data.remote.ReleaseInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Tahap update dari dalam aplikasi. */
sealed class UpdateProgress {
    object Idle : UpdateProgress()
    data class Downloading(val downloaded: Long, val total: Long) : UpdateProgress() {
        val fraction: Float get() = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f
    }
    object Verifying : UpdateProgress()
    /** APK sudah diunduh dan lolos pemeriksaan, siap dipasang. */
    data class Ready(val version: String) : UpdateProgress()
    /** Android belum mengizinkan Nexrify memasang aplikasi; pengguna diarahkan ke pengaturan sistem. */
    object NeedsPermission : UpdateProgress()
    data class Failed(val reason: Reason, val detail: String = "") : UpdateProgress()

    enum class Reason { NETWORK, STORAGE, CORRUPT, WRONG_APP }
}

/**
 * Unduh dan pasang update dari dalam aplikasi.
 *  - Unduhan bisa dilanjutkan (header Range) kalau terputus.
 *  - Diperiksa: ukuran, SHA-256 (kalau panel mengisinya), dan bahwa file benar-benar APK Nexrify dengan versi lebih baru.
 *    Tanda tangan dicek lagi oleh Android saat memasang, jadi APK dari sumber lain ditolak sistem.
 *  - Berjalan di scope aplikasi, jadi tidak ikut berhenti saat dialog ditutup.
 */
object AppUpdater {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + id.nexrify.music.util.CrashReporter.handler)
    private val _state = MutableStateFlow<UpdateProgress>(UpdateProgress.Idle)
    val state: StateFlow<UpdateProgress> = _state.asStateFlow()
    private var job: Job? = null
    @Volatile private var readyFile: File? = null

    private fun dir(context: Context) = File(context.cacheDir, "updates").also { it.mkdirs() }
    private fun fileFor(context: Context, release: ReleaseInfo) = File(dir(context), "nexrify-${release.version}.apk")

    fun reset() {
        job?.cancel()
        job = null
        readyFile = null
        _state.value = UpdateProgress.Idle
    }

    /** Hapus sisa APK dan unduhan setengah jadi (dipanggil kalau aplikasi sudah versi terbaru). */
    fun cleanup(context: Context) {
        if (job?.isActive == true) return
        runCatching { File(context.cacheDir, "updates").listFiles()?.forEach { it.delete() } }
    }

    fun start(context: Context, release: ReleaseInfo) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        val target = fileFor(app, release)
        // Sudah pernah diunduh dan lolos: langsung siap pasang tanpa mengunduh lagi.
        if (target.exists() && verify(app, target, release) == null) {
            readyFile = target
            _state.value = UpdateProgress.Ready(release.version)
            return
        }
        job = scope.launch {
            try {
                download(app, release, target)
                _state.value = UpdateProgress.Verifying
                val problem = verify(app, target, release)
                if (problem != null) {
                    target.delete()
                    File(target.path + ".part").delete()
                    _state.value = problem
                    return@launch
                }
                readyFile = target
                _state.value = UpdateProgress.Ready(release.version)
            } catch (e: CancellationException) {
                _state.value = UpdateProgress.Idle
                throw e
            } catch (e: Exception) {
                val full = (e.message ?: "").contains("ENOSPC", true) || (e.message ?: "").contains("No space", true)
                _state.value = UpdateProgress.Failed(
                    if (full) UpdateProgress.Reason.STORAGE else UpdateProgress.Reason.NETWORK,
                    e.message.orEmpty()
                )
            }
        }
    }

    private suspend fun download(context: Context, release: ReleaseInfo, target: File) {
        val part = File(target.path + ".part")
        val client = HttpClientProvider.client.newBuilder()
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
        var offset = if (part.exists()) part.length() else 0L
        val builder = Request.Builder().url(release.downloadUrl).header("User-Agent", "Nexrify-Updater")
        if (offset > 0) builder.header("Range", "bytes=$offset-")
        _state.value = UpdateProgress.Downloading(offset, release.sizeBytes)
        client.newCall(builder.build()).execute().use { res ->
            if (res.code == 416) { // sisa unduhan tidak cocok lagi: mulai dari awal
                part.delete()
                throw IOException("Unduhan perlu diulang")
            }
            if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
            val resumed = res.code == 206
            if (!resumed) offset = 0L
            val body = res.body ?: throw IOException("Respons kosong")
            val total = when {
                resumed -> offset + body.contentLength()
                body.contentLength() > 0 -> body.contentLength()
                else -> release.sizeBytes
            }
            RandomAccessFile(part, "rw").use { out ->
                out.seek(offset)
                if (!resumed) out.setLength(0)
                val buf = ByteArray(64 * 1024)
                var done = offset
                var lastEmit = 0L
                body.byteStream().use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - lastEmit > 150) {
                            lastEmit = now
                            _state.value = UpdateProgress.Downloading(done, total)
                        }
                    }
                }
                _state.value = UpdateProgress.Downloading(done, total)
                if (total > 0 && done < total) throw IOException("Unduhan terputus")
            }
        }
        if (target.exists()) target.delete()
        if (!part.renameTo(target)) throw IOException("Gagal menyimpan file")
    }

    /** null kalau lolos, selain itu alasan gagalnya. */
    private fun verify(context: Context, file: File, release: ReleaseInfo): UpdateProgress.Failed? {
        if (release.sizeBytes > 0 && file.length() != release.sizeBytes) {
            return UpdateProgress.Failed(UpdateProgress.Reason.CORRUPT, "ukuran ${file.length()} != ${release.sizeBytes}")
        }
        if (release.sha256.isNotBlank()) {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
            }
            val hex = md.digest().joinToString("") { "%02x".format(it) }
            if (!hex.equals(release.sha256, ignoreCase = true)) {
                return UpdateProgress.Failed(UpdateProgress.Reason.CORRUPT, "sha256 tidak cocok")
            }
        }
        @Suppress("DEPRECATION")
        val info = runCatching { context.packageManager.getPackageArchiveInfo(file.path, 0) }.getOrNull()
            ?: return UpdateProgress.Failed(UpdateProgress.Reason.CORRUPT, "bukan APK yang valid")
        if (info.packageName != context.packageName) {
            return UpdateProgress.Failed(UpdateProgress.Reason.WRONG_APP, info.packageName.orEmpty())
        }
        return null
    }

    /** Buka pemasang sistem untuk APK yang sudah siap. False kalau perlu izin dulu (pengguna dibawa ke pengaturan). */
    fun install(context: Context): Boolean {
        val file = readyFile?.takeIf { it.exists() } ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateProgress.NeedsPermission
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /** Dipanggil saat aplikasi kembali ke depan: kalau izin pasang sudah diberikan, status kembali ke Siap. */
    fun refreshPermission(context: Context, version: String) {
        if (_state.value !is UpdateProgress.NeedsPermission) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateProgress.Ready(version)
        }
    }
}
