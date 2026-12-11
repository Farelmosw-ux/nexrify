package id.nexrify.music.data.update

import android.content.Context
import id.nexrify.music.data.remote.NexrifyApi
import id.nexrify.music.data.remote.ReleaseInfo
import id.nexrify.music.data.update.AppUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Deteksi rilis baru lewat website Nexrify. Kalau ada versi lebih baru dan pengguna belum menekan "Nanti"
 * dalam 12 jam terakhir, [available] terisi dan dialog update tampil.
 */
class UpdateManager private constructor(private val context: Context) {

    private val prefs = context.getSharedPreferences("nexrify_update", Context.MODE_PRIVATE)

    private val _available = MutableStateFlow<ReleaseInfo?>(null)
    val available: StateFlow<ReleaseInfo?> = _available.asStateFlow()

    fun installedVersion(): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull().orEmpty().ifBlank { "0.0.0" }

    @Suppress("DEPRECATION")
    private fun installedCode(): Long = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    }.getOrDefault(0L)

    /**
     * Nama versi jadi patokan utama. Version code dari panel sering tidak sama dengan build.gradle
     * (mis. panel diisi 2 padahal aplikasi 35), jadi code hanya dipakai sebagai cadangan kalau nama versinya sama.
     */
    fun isNewer(release: ReleaseInfo): Boolean {
        val byName = compareVersions(installedVersion(), release.version)
        if (byName != 0) return byName < 0
        return release.versionCode > installedCode()
    }

    /** Ambil rilis terbaru dari website. */
    suspend fun fetchLatest(): Result<ReleaseInfo?> = runCatching { NexrifyApi.fetchLatestRelease() }

    @Volatile
    private var lastCheckAt = 0L

    /**
     * Dipanggil saat aplikasi dibuka dan setiap kembali ke aplikasi (dibatasi 5 menit sekali),
     * jadi rilis wajib yang baru diterbitkan tetap muncul tanpa harus menutup aplikasi.
     * Diam saja kalau gagal, tidak mengganggu pengguna.
     */
    suspend fun checkOnLaunch(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastCheckAt < CHECK_INTERVAL_MS) return
        val release = fetchLatest().getOrNull() ?: return
        lastCheckAt = now
        val effective = withForce(release)
        if (!isNewer(effective)) {
            _available.value = null
            AppUpdater.cleanup(context)
            return
        }
        if (!effective.mandatory && snoozed(effective)) return
        _available.value = effective
    }

    /**
     * Tampilkan dialog update sekarang (tombol "Cek pembaruan" di Pengaturan), mengabaikan jeda "Nanti" dan batas 5 menit.
     * Mengembalikan rilis terbaru; [available] terisi hanya kalau memang lebih baru dari yang terpasang.
     */
    suspend fun presentLatest(): Result<ReleaseInfo?> {
        val result = fetchLatest()
        val release = result.getOrNull()?.let { withForce(it) }
        if (release != null && isNewer(release)) _available.value = release
        return result.map { release }
    }

    /** Versi minimum dari panel: aplikasi di bawahnya dipaksa update, apa pun status "wajib" rilisnya. */
    private fun withForce(release: ReleaseInfo): ReleaseInfo {
        val forced = release.minVersionCode > 0 && installedCode() < release.minVersionCode
        if (!forced) return release
        // Rilis terbaru harus lebih baru dari yang terpasang, kalau tidak tidak ada yang bisa dipasang.
        return if (release.versionCode > installedCode() || compareVersions(installedVersion(), release.version) < 0) release.copy(mandatory = true) else release
    }

    /** Pengguna menekan "Nanti": dialog tidak muncul lagi untuk versi ini selama 12 jam. */
    fun later(release: ReleaseInfo) {
        prefs.edit()
            .putString(KEY_VERSION, release.version)
            .putLong(KEY_TIME, System.currentTimeMillis())
            .apply()
        _available.value = null
    }

    fun dismissWithoutSnooze() {
        _available.value = null
    }

    private fun snoozed(release: ReleaseInfo): Boolean {
        val v = prefs.getString(KEY_VERSION, null) ?: return false
        if (v != release.version) return false
        return System.currentTimeMillis() - prefs.getLong(KEY_TIME, 0L) < SNOOZE_MS
    }

    companion object {
        private const val KEY_VERSION = "snoozed_version"
        private const val KEY_TIME = "snoozed_at"
        private const val CHECK_INTERVAL_MS = 5L * 60L * 1000L
        private const val SNOOZE_MS = 12L * 60L * 60L * 1000L

        @Volatile
        private var instance: UpdateManager? = null

        fun init(context: Context): UpdateManager =
            instance ?: synchronized(this) {
                instance ?: UpdateManager(context.applicationContext).also { instance = it }
            }

        fun getInstance(): UpdateManager =
            instance ?: throw IllegalStateException("UpdateManager belum di inisialisasi")

        fun compareVersions(current: String, latest: String): Int {
            val a = current.split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
            val b = latest.split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(a.size, b.size)) {
                val left = a.getOrElse(i) { 0 }
                val right = b.getOrElse(i) { 0 }
                if (left != right) return left.compareTo(right)
            }
            return 0
        }
    }
}
