package id.nexrify.music.util

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineExceptionHandler
import org.json.JSONObject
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
 *  - Crash fatal juga dikirim ke server Nexrify (/api/site?crash=1) yang meneruskannya ke bot Telegram pengembang.
 *    Dikirim saat crash terjadi (maks beberapa detik), dan diulang saat aplikasi dibuka lagi kalau tadi gagal (mis. tanpa internet).
 */
object CrashReporter {
    private const val FATAL = "last_crash.txt"
    private const val NON_FATAL = "non_fatal.txt"
    /** Penanda: laporan di [FATAL] sudah terkirim ke server. */
    private const val SENT = "last_crash.sent"
    private const val ENDPOINT = "https://nexrify.biz.id/api/site?crash=1"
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
        val text = file.readText().takeIf { it.isNotBlank() } ?: return false
        if (!post(text, timeoutMs)) return false
        // Tandai terkirim hanya kalau isinya belum berganti oleh crash yang lebih baru.
        if (runCatching { file.readText() == text }.getOrDefault(false)) File(dir, SENT).writeText("1")
        return true
    }

    private fun post(report: String, timeoutMs: Int): Boolean {
        val body = JSONObject().put("report", report).toString().toByteArray(Charsets.UTF_8)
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

    /** Handler untuk scope coroutine tingkat aplikasi: catat saja, jangan matikan aplikasi. */
    val handler = CoroutineExceptionHandler { _, error -> logNonFatal(error) }

    fun logNonFatal(error: Throwable) {
        val context = app ?: return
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

    private fun report(context: Context, thread: String, error: Throwable): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString().take(6000)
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
            append(trace)
        }
    }
}
