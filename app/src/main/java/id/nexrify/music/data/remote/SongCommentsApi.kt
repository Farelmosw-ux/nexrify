package id.nexrify.music.data.remote

import id.nexrify.music.data.account.AccountError
import id.nexrify.music.data.account.AccountManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

data class SongCommentNotif(val type: String, val song: String, val commentId: String, val from: String, val text: String, val ts: Long)
data class SongComment(
    val id: String, val uid: String, val username: String, val display: String, val text: String, val ts: Long,
    val parentId: String, val likes: Int, val liked: Boolean, val edited: Boolean,
    /** Jumlah per emoji reaksi (urutan mengikuti server). */
    val reactions: Map<String, Int> = emptyMap(),
    /** Reaksi milik saya, kosong bila belum bereaksi. */
    val mine: String = ""
)

/** Reaksi yang didukung (harus sama dengan REACTIONS di api/song-comments.js). */
val SONG_COMMENT_REACTIONS = listOf("\u2764\uFE0F", "\uD83D\uDE02", "\uD83D\uDD25", "\uD83D\uDC4F", "\uD83D\uDE2E", "\uD83D\uDE22", "\uD83D\uDC4D")

object SongCommentsApi {
    private val client by lazy { HttpClientProvider.client }
    private val media = "application/json; charset=utf-8".toMediaType()
    private fun token() = AccountManager.getInstance().token() ?: throw AccountError("auth", "Silakan masuk untuk berkomentar")
    private suspend fun call(request: Request): JSONObject = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { r ->
            val j = runCatching { JSONObject(r.body?.string().orEmpty()) }.getOrNull() ?: throw AccountError("server", "Respons server tidak valid")
            if (!r.isSuccessful || !j.optBoolean("ok")) throw AccountError(j.optString("code", "server"), j.optString("error", "Permintaan gagal"))
            j
        }
    }
    suspend fun notifications(since: Long = 0L): Pair<Long, List<SongCommentNotif>> {
        val url = (NexrifyLinks.SITE + "/api/song-comments").toHttpUrl().newBuilder().addQueryParameter("notifications", "1").addQueryParameter("since", since.toString()).build()
        val j = call(Request.Builder().url(url).get().header("Authorization", "Bearer ${token()}").build())
        val a = j.optJSONArray("items")
        val items = buildList { if (a != null) for (i in 0 until a.length()) a.optJSONObject(i)?.let { add(SongCommentNotif(it.optString("type"), it.optString("song"), it.optString("commentId"), it.optString("from"), it.optString("text"), it.optLong("ts"))) } }
        return j.optLong("now", System.currentTimeMillis()) to items
    }
    suspend fun list(song: String): List<SongComment> {
        val url = (NexrifyLinks.SITE + "/api/song-comments").toHttpUrl().newBuilder().addQueryParameter("song", song).build()
        val j = call(Request.Builder().url(url).get().header("Authorization", "Bearer ${token()}").build())
        val a = j.optJSONArray("comments") ?: return emptyList()
        return buildList { for (i in 0 until a.length()) a.optJSONObject(i)?.let { add(parse(it)) } }
    }
    suspend fun send(song: String, text: String, parentId: String = "", requestId: String = UUID.randomUUID().toString()): SongComment {
        val b = JSONObject().put("action", "send").put("song", song).put("text", text).put("parentId", parentId).put("requestId", requestId)
        return parse(call(post(b)).getJSONObject("comment"))
    }
    suspend fun like(song: String, id: String): Pair<Boolean, Int> {
        val j = call(post(JSONObject().put("action", "like").put("song", song).put("id", id)))
        return j.optBoolean("liked") to j.optInt("likes")
    }
    /** Beri / ganti / batalkan reaksi (emoji sama dua kali = batal). Server lama tanpa reaksi: hati dipetakan ke suka. */
    suspend fun react(song: String, id: String, emoji: String): Triple<Map<String, Int>, String, Int> {
        val j = try {
            call(post(JSONObject().put("action", "react").put("song", song).put("id", id).put("emoji", emoji)))
        } catch (e: AccountError) {
            if (e.code == "action" && emoji == SONG_COMMENT_REACTIONS.first()) {
                val l = like(song, id)
                return Triple(if (l.first) mapOf(emoji to l.second) else emptyMap(), if (l.first) emoji else "", l.second)
            }
            throw e
        }
        return Triple(parseReactions(j.optJSONObject("reactions")), j.optString("mine"), j.optInt("likes"))
    }
    suspend fun edit(song: String, id: String, text: String): SongComment =
        parse(call(post(JSONObject().put("action", "edit").put("song", song).put("id", id).put("text", text))).getJSONObject("comment"))
    suspend fun delete(song: String, id: String) { call(post(JSONObject().put("action", "delete").put("song", song).put("id", id))) }
    private fun post(b: JSONObject) = Request.Builder().url(NexrifyLinks.SITE + "/api/song-comments").post(b.toString().toRequestBody(media)).header("Authorization", "Bearer ${token()}").build()
    private fun parse(o: JSONObject) = SongComment(o.optString("id"), o.optString("uid"), o.optString("username"), o.optString("display"), o.optString("text"), o.optLong("ts"), o.optString("parentId"), o.optInt("likes"), o.optBoolean("liked"), o.optBoolean("edited"), parseReactions(o.optJSONObject("reactions")), o.optString("mine"))
    private fun parseReactions(o: JSONObject?): Map<String, Int> {
        if (o == null) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        val keys = o.keys()
        while (keys.hasNext()) { val k = keys.next(); val n = o.optInt(k); if (n > 0) out[k] = n }
        return out.entries.sortedByDescending { it.value }.associate { it.key to it.value }
    }
}
