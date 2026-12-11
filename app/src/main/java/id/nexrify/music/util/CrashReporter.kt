package id.nexrify.music.util

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineExceptionHandler
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date

/**
 * Pelapor crash sederhana tanpa layanan luar.
 *  - Crash yang mematikan aplikasi disimpan ke berkas, lalu ditampilkan di dialog pada pembukaan berikutnya
 *    supaya pengguna bisa menyalin atau membagikan laporannya ke pengembang.
 *  - Kesalahan di coroutine latar belakang dicatat (tidak mematikan aplikasi) lewat [handler].
 *  - Laporan otomatis (crash fatal dan kejadian seperti lagu gagal diputar, import atau unduhan gagal) dikirim ke server
 *    Nexrify (/api/site?crash=1). Server mengelompokkan error yang sama dan menampilkannya di panel; Telegram pengembang
 *    hanya dikabari untuk error baru. Pengguna bisa mematikannya di Pengaturan. Isi laporan: versi aplikasi, model HP,
 *    versi Android, ID instalasi acak (bukan akun), dan jejak error. Tidak ada nama pengguna, email, atau isi chat.
 *    Dikirim saat crash terjadi (maks beberapa detik), dan diulang saat aplikasi dibuka lagi kalau tadi gagal (mis. tanpa internet).
 */
object CrashReporter {
    private const val FATAL = "last_crash.txt"
    private const val NON_FATAL = "non_fatal.txt"
    /** Penanda: laporan di [FATAL] sudah terkirim ke server. */
    private const val SENT = "last_crash.sent"
    private const val ENDPOINT = "https://nexrify.biz.id/api/site?crash=1"
    private const val PREFS = "nexrify_errors"
    private const val KEY_AUTO = "auto_reports"
    private const val KEY_INSTALL = "install_id"
    /** Batas per sesi aplikasi supaya satu masalah berulang tidak membanjiri server. */
    private const val MAX_EVENTS_PER_SESSION = 8
    private val eventCount = AtomicInteger(0)
    private val seenEvents = java.util.Collections.synchronizedSet(HashSet<String>())
    @Volatile private var app: Context? = null

    /**
     * Dipasang sedini mungkin: dari Application.attachBaseContext, sebelum ContentProvider (mis. Firebase) dibuat,
     * supaya crash saat startup pun tertangkap.
     */
    fun install(context: Context) {
        val appContext = context.applicationContext ?: context
        app = appContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                File(appContext.filesDir, SENT).delete()
                File(appContext.filesDir, FATAL).writeText(report(appContext, thread.name, error))
            }
            // Jaringan tidak boleh dipakai di thread utama, jadi kirim lewat thread lain dan tunggu paling lama 5 detik.
            runCatching {
                val t = Thread { runCatching { sendPending(appContext, 3500) } }
                t.start()
                t.join(5000)
            }
            previous?.uncaughtException(thread, error)
        }
        // Laporan dari crash sebelumnya yang belum terkirim: coba lagi di latar belakang.
        runCatching {
            Thread({ runCatching { sendPending(appContext, 8000) } }, "crash-upload").apply { isDaemon = true }.start()
        }
    }

    /** Kirim laporan crash terakhir bila ada dan belum terkirim. True kalau server menerimanya. */
    private fun sendPending(context: Context, timeoutMs: Int): Boolean {
        val dir = context.filesDir
        val file = File(dir, FATAL)
        if (!file.exists() || File(dir, SENT).exists()) return false
        // Pengguna mematikan laporan otomatis: laporan tetap bisa dibagikan manual lewat dialog, tapi tidak dikirim.
        if (!autoReportsEnabled(context)) return false
        val text = file.readText().takeIf { it.isNotBlank() } ?: return false
        if (!post(context, "crash", text, timeoutMs)) return false
        // Tandai terkirim hanya kalau isinya belum berganti oleh crash yang lebih baru.
        if (runCatching { file.readText() == text }.getOrDefault(false)) File(dir, SENT).writeText("1")
        return true
    }

    private fun post(context: Context, kind: String, report: String, timeoutMs: Int, ctx: Map<String, String> = emptyMap()): Boolean {
        val (versionName, versionCode) = versionOf(context)
        val json = JSONObject()
            .put("report", report)
            .put("kind", kind)
            .put("version", versionName)
            .put("versionCode", versionCode)
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            .put("android", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            .put("installId", installId(context))
        if (ctx.isNotEmpty()) json.put("ctx", JSONObject(ctx))
        val body = json.toString().toByteArray(Charsets.UTF_8)
        val c = URL(ENDPOINT).openConnection() as HttpURLConnection
        return try {
            c.requestMethod = "POST"
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
            c.responseCode in 200..299
        } finally {
            c.disconnect()
        }
    }

    // ------------------------------------------------------------------ pengaturan & identitas anonim

    fun autoReportsEnabled(context: Context): Boolean =
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_AUTO, true) }.getOrDefault(true)

    fun setAutoReports(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_AUTO, on).apply()
    }

    /** ID acak per instalasi, hanya untuk menghitung berapa perangkat yang kena error yang sama. Bukan akun. */
    private fun installId(context: Context): String {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.getString(KEY_INSTALL, null) ?: UUID.randomUUID().toString().replace("-", "").take(24)
            .also { p.edit().putString(KEY_INSTALL, it).apply() }
    }

    private fun versionOf(context: Context): Pair<String, Long> = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        (info.versionName ?: "") to code
    }.getOrDefault("" to 0L)

    /**
     * Laporkan kejadian bukan-crash: [kind] salah satu "playback", "import", "download", "other".
     * [message] harus stabil (tanpa nilai yang berubah-ubah) supaya server bisa mengelompokkan; rinciannya taruh di [ctx].
     * Aman dipanggil dari thread mana pun; gagal kirim diabaikan.
     */
    fun reportEvent(kind: String, message: String, error: Throwable? = null, ctx: Map<String, String> = emptyMap()) {
        val context = app ?: return
        if (!autoReportsEnabled(context)) return
        val key = kind + "|" + message + "|" + (error?.javaClass?.name ?: "")
        if (!seenEvents.add(key)) return
        if (eventCount.incrementAndGet() > MAX_EVENTS_PER_SESSION) return
        val text = buildString {
            append(report(context, Thread.currentThread().name, error, message))
        }
        runCatching {
            Thread({ runCatching { post(context, kind, text, 6000, ctx.mapValues { it.value.take(120) }) } }, "event-upload")
                .apply { isDaemon = true }.start()
        }
    }

    /** Handler untuk scope coroutine tingkat aplikasi: catat saja, jangan matikan aplikasi. */
    val handler = CoroutineExceptionHandler { _, error -> logNonFatal(error) }

    fun logNonFatal(error: Throwable) {
        val context = app ?: return
        if (error !is java.util.concurrent.CancellationException) reportEvent("other", "Kesalahan di latar belakang", error)
        runCatching {
            val file = File(context.filesDir, NON_FATAL)
            val old = if (file.exists() && file.length() < 20_000) file.readText() else ""
            file.writeText(old + report(context, Thread.currentThread().name, error) + "\n----\n")
        }
    }

    fun pending(context: Context): String? =
        runCatching { File(context.filesDir, FATAL).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() } }.getOrNull()

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FATAL).delete() }
        runCatching { File(context.filesDir, SENT).delete() }
    }

    private fun report(context: Context, thread: String, error: Throwable?, message: String? = null): String {
        val trace = error?.let { e -> StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString().take(6000) }.orEmpty()
        val version = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            @Suppress("DEPRECATION")
            val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
            "${info.versionName} ($code)"
        }.getOrNull()
        return buildString {
            appendLine("Nexrify $version")
            appendLine("Perangkat: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Thread: $thread")
            appendLine("Waktu: ${Date()}")
            appendLine()
            if (message != null) appendLine(message)
            append(trace)
        }
    }
}
