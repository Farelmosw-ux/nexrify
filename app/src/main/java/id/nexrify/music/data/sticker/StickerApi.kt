package id.nexrify.music.data.sticker

import id.nexrify.music.data.remote.HttpClientProvider
import id.nexrify.music.data.remote.NexrifyLinks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import okio.BufferedSink
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** [code] = "unavailable" berarti server nexrify.biz.id belum menyediakan endpoint sticker (lihat STICKER_BACKEND.md). */
class StickerError(val code: String, message: String = code) : Exception(message)

data class RemoteSticker(val sticker: Sticker, val thumbUrl: String, val url: String, val saves: Int)
data class StickerPage(val items: List<RemoteSticker>, val next: String)

/**
 * Klien komunitas sticker di https://nexrify.biz.id/api/stickers. Tidak ada data tiruan: kalau server
 * belum punya endpoint ini, semua panggilan gagal dengan [StickerError]("unavailable") dan UI menampilkannya apa adanya.
 * Pembuat sticker TIDAK dikirim klien; server mengambilnya dari token akun.
 */
object StickerApi {
    private val client by lazy { HttpClientProvider.client.newBuilder().callTimeout(60, TimeUnit.SECONDS).build() }
    private val PATH = NexrifyLinks.SITE + "/api/stickers"

    private fun req(url: String, token: String?): Request.Builder =
        Request.Builder().url(url).header("Accept", "application/json").header("User-Agent", "Nexrify-Android")
            .apply { if (!token.isNullOrBlank()) header("Authorization", "Bearer $token") }

    private fun run(r: Request): JSONObject {
        try {
            client.newCall(r).execute().use { res ->
                val text = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                if (json == null) throw StickerError(if (res.code in 400..499 || res.code in 200..299) "unavailable" else "server", "HTTP ${res.code}")
                if (!json.optBoolean("ok", false)) throw StickerError(json.optString("code", "server"), json.optString("error", "HTTP ${res.code}"))
                return json
            }
        } catch (e: StickerError) { throw e }
        catch (e: IOException) { throw StickerError("network", e.message ?: "network") }
    }

    private fun parse(o: JSONObject, base: String = NexrifyLinks.SITE): RemoteSticker {
        fun abs(u: String) = if (u.startsWith("http")) u else base + u
        val url = abs(o.optString("url"))
        val s = Sticker(
            id = o.getString("id"), name = o.optString("name"), authorId = o.optString("authorId"),
            authorName = o.optString("authorName"), authorUsername = o.optString("authorUsername"),
            pack = o.optString("pack"), category = o.optString("category", "Custom"),
            createdAt = o.optLong("createdAt"), file = "", remoteId = o.getString("id")
        )
        return RemoteSticker(s, abs(o.optString("thumbUrl", o.optString("url"))), url, o.optInt("saves"))
    }

    /** Daftar komunitas, berhalaman. [category] salah satu [STICKER_CATEGORIES]; [cursor] dari halaman sebelumnya. */
    suspend fun list(token: String?, category: String, query: String, cursor: String): StickerPage = withContext(Dispatchers.IO) {
        val u = okhttp3.HttpUrl.Builder().scheme("https").host(NexrifyLinks.SITE.removePrefix("https://")).addPathSegments("api/stickers")
            .addQueryParameter("category", category).addQueryParameter("limit", "24")
            .apply { if (query.isNotBlank()) addQueryParameter("q", query.trim()); if (cursor.isNotBlank()) addQueryParameter("cursor", cursor) }
            .build()
        val j = run(req(u.toString(), token).get().build())
        val arr = j.optJSONArray("items")
        StickerPage(List(arr?.length() ?: 0) { parse(arr!!.getJSONObject(it)) }, j.optString("next"))
    }

    suspend fun download(url: String): ByteArray = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(url).header("User-Agent", "Nexrify-Android").build()).execute().use { res ->
                if (!res.isSuccessful) throw StickerError("server", "HTTP ${res.code}")
                val b = res.body?.bytes() ?: throw StickerError("server")
                if (b.size > StickerRenderer.MAX_BYTES * 2) throw StickerError("too_large")
                b
            }
        } catch (e: StickerError) { throw e } catch (e: IOException) { throw StickerError("network", e.message ?: "network") }
    }

    /** Unggah sticker (JSON + base64). [onProgress] memberi 0f..1f dari byte yang benar-benar terkirim. */
    suspend fun publish(token: String, s: Sticker, bytes: ByteArray, ext: String, onProgress: (Float) -> Unit): RemoteSticker = withContext(Dispatchers.IO) {
        val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        val json = JSONObject().put("action", "publish").put("name", s.name).put("pack", s.pack).put("category", s.category)
            .put("image", b64).put("w", 512).put("h", 512).toString()
        val body = ProgressBody(json.toRequestBody("application/json; charset=utf-8".toMediaType()), onProgress)
        parse(run(req(PATH, token).post(body).build()).getJSONObject("sticker"))
    }

    /** Catat bahwa sticker komunitas disimpan (menaikkan Popular). Gagal diam-diam karena hanya statistik. */
    suspend fun markSaved(token: String?, remoteId: String) = withContext(Dispatchers.IO) {
        if (token.isNullOrBlank()) return@withContext
        runCatching {
            val b = JSONObject().put("action", "save").put("id", remoteId).toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            run(req(PATH, token).post(b).build())
        }
        Unit
    }

    suspend fun report(token: String, remoteId: String, reason: String) = withContext(Dispatchers.IO) {
        val b = JSONObject().put("action", "report").put("id", remoteId).put("reason", reason.take(200)).toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        run(req(PATH, token).post(b).build()); Unit
    }

    private class ProgressBody(private val inner: RequestBody, private val cb: (Float) -> Unit) : RequestBody() {
        override fun contentType() = inner.contentType()
        override fun contentLength() = inner.contentLength()
        override fun writeTo(sink: BufferedSink) {
            val total = contentLength().toFloat().coerceAtLeast(1f)
            val buf = Buffer(); inner.writeTo(buf)
            var sent = 0L
            while (!buf.exhausted()) {
                val n = buf.read(sink.buffer, 8192L)
                if (n <= 0) break
                sink.emitCompleteSegments(); sent += n
                cb((sent / total).coerceIn(0f, 1f))
            }
        }
    }
}
