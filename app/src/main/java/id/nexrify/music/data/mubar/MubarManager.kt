package id.nexrify.music.data.mubar

import id.nexrify.music.data.account.AccountManager
import id.nexrify.music.data.chat.ChatApi
import id.nexrify.music.data.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class MubarMember(val uid: String, val username: String, val display: String, val av: String, val role: String = "")

/** Kejadian ruang untuk pemberitahuan: joined, left, host_me. */
data class MubarEvent(val kind: String, val display: String)

/** [qid] hanya terisi untuk lagu di antrean. */
data class MubarTrack(val id: String, val title: String, val artist: String, val thumb: String, val url: String, val durationSec: Int, val qid: String = "")

data class MubarRequest(val id: String, val uid: String, val username: String, val display: String, val track: MubarTrack)

data class MubarRoom(
    /** Id internal ruang (dipakai API). */
    val code: String,
    /** Kode gabung 8 karakter yang dibagikan (kode / tautan / QR). */
    val joinCode: String,
    val name: String,
    val hostUid: String,
    val listed: Boolean,
    val everyoneControls: Boolean,
    val allowRequests: Boolean,
    val members: List<MubarMember>,
    val track: MubarTrack?,
    /** Waktu server (ms) lagu mulai diputar; saat [paused], pakai [posMs]. */
    val startedAt: Long,
    val paused: Boolean,
    val posMs: Long,
    val queue: List<MubarTrack>,
    val requestCount: Int,
    /** Hanya terisi untuk host / pengontrol. */
    val requests: List<MubarRequest>,
    val maxMembers: Int,
    val desc: String = "",
    /** Lagu yang sudah diputar di ruang ini (terbaru dulu). */
    val history: List<MubarTrack> = emptyList()
) {
    /** Posisi lagu sekarang (ms) berdasarkan waktu server [nowMs]. */
    fun positionAt(nowMs: Long): Long = when {
        track == null -> 0L
        paused -> posMs
        else -> (nowMs - startedAt).coerceAtLeast(0L)
    }
}

/** Satu baris di daftar Ruang aktif. */
data class MubarListing(val joinCode: String, val name: String, val hostUsername: String, val hostDisplay: String, val listeners: Int, val thumb: String, val title: String, val mine: Boolean, val desc: String = "", val maxMembers: Int = 50)

data class MubarReply(val seq: Long, val username: String, val text: String, val deleted: Boolean)

data class MubarMsg(
    val seq: Long,
    val uid: String,
    val username: String,
    val display: String,
    val av: String,
    val text: String,
    val ts: Long,
    val deleted: Boolean,
    val reply: MubarReply?,
    /** emoji → daftar uid yang bereaksi */
    val reactions: Map<String, List<String>>,
    /** Pesan sistem: join, left, kick, pick, add, host. Kosong = pesan biasa. */
    val system: String = "",
    val target: String = ""
)

/**
 * Musik Bareng v2: ruang publik / privat, kode gabung, antrean lagu, permintaan lagu, dan chat ruang.
 * Semua keadaan datang dari server lewat polling (2 detik di dalam ruang). Posisi lagu dihitung dari waktu server
 * supaya semua anggota mendengar bagian yang sama.
 */
class MubarManager private constructor() {
    companion object {
        @Volatile private var instance: MubarManager? = null
        fun getInstance(): MubarManager = instance ?: synchronized(this) { instance ?: MubarManager().also { instance = it } }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _room = MutableStateFlow<MubarRoom?>(null)
    val room: StateFlow<MubarRoom?> = _room.asStateFlow()
    private val _messages = MutableStateFlow<List<MubarMsg>>(emptyList())
    val messages: StateFlow<List<MubarMsg>> = _messages.asStateFlow()
    private val _rooms = MutableStateFlow<List<MubarListing>>(emptyList())
    val rooms: StateFlow<List<MubarListing>> = _rooms.asStateFlow()
    private val _roomsLoaded = MutableStateFlow(false)
    val roomsLoaded: StateFlow<Boolean> = _roomsLoaded.asStateFlow()
    private val _roomsError = MutableStateFlow(false)
    /** True kalau daftar Ruang aktif gagal dimuat (jaringan atau server). Daftar lama tidak dihapus. */
    val roomsError: StateFlow<Boolean> = _roomsError.asStateFlow()
    /** true selama layar Musik Bareng terbuka (dipakai pil "Kembali ke Musik Bareng"). */
    private val _sheetOpen = MutableStateFlow(false)
    val sheetOpen: StateFlow<Boolean> = _sheetOpen.asStateFlow()
    private val _openRequest = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    /** Permintaan membuka layar Musik Bareng (dari pemutar penuh, pil, dll.). MainActivity yang menavigasi. */
    val openRequest: SharedFlow<Unit> = _openRequest.asSharedFlow()
    private val _ended = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** Alasan ruang berakhir: host_left, host_gone, timeout, kicked, closed. */
    val ended: SharedFlow<String> = _ended.asSharedFlow()

    private val _events = MutableSharedFlow<MubarEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<MubarEvent> = _events.asSharedFlow()

    @Volatile private var offsetMs = 0L
    private var ev = 0L
    private var foreground = false
    private var pollJob: Job? = null

    fun openSheet() { _openRequest.tryEmit(Unit) }
    fun setScreenOpen(open: Boolean) { _sheetOpen.value = open }

    /** Waktu server saat ini (perkiraan). */
    fun serverNowMs(): Long = System.currentTimeMillis() + offsetMs

    private fun token(): String? = AccountManager.getInstance().token()

    /* ---------------- polling ---------------- */

    fun setForeground(visible: Boolean) {
        foreground = visible
        if (visible) {
            if (pollJob?.isActive == true) return
            pollJob = scope.launch {
                while (true) {
                    if (token() != null) runCatching { refresh() }
                    delay(if (_room.value == null) 15_000L else if (_sheetOpen.value) 1_200L else 3_000L)
                }
            }
        } else {
            pollJob?.cancel()
            pollJob = null
        }
    }

    suspend fun refresh() {
        val t = token() ?: return
        val o = ChatApi.get(t, mapOf("mubar" to "1", "code" to (_room.value?.code ?: ""), "after" to ev.toString()))
        apply(o)
    }

    /** Muat daftar Ruang aktif (dipanggil saat tab Ruang dibuka / ditarik ulang). */
    suspend fun loadRooms() {
        val t = token() ?: return
        try {
            val o = ChatApi.get(t, mapOf("mubar_rooms" to "1"))
            o.optLong("serverNow").takeIf { it > 0 }?.let { offsetMs = it - System.currentTimeMillis() }
            val arr = o.optJSONArray("rooms") ?: JSONArray()
            _rooms.value = buildList {
                for (i in 0 until arr.length()) {
                    val r = arr.optJSONObject(i) ?: continue
                    add(MubarListing(r.optString("joinCode"), r.optString("name"), r.optString("hostUsername"), r.optString("hostDisplay"), r.optInt("listeners"), r.optString("thumb"), r.optString("title"), r.optBoolean("mine"), r.optString("desc"), r.optInt("maxMembers", 50)))
                }
            }.filter { !it.mine }
            _roomsError.value = false
            _roomsLoaded.value = true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Jangan biarkan layar berputar terus: tandai gagal supaya UI menampilkan pesan + tombol coba lagi.
            _roomsError.value = true
        }
    }

    private suspend fun act(body: JSONObject): JSONObject {
        val t = token() ?: throw IllegalStateException("not logged in")
        val o = ChatApi.post(t, body)
        if (o.has("room")) apply(o)
        return o
    }

    private fun apply(o: JSONObject) {
        o.optLong("serverNow").takeIf { it > 0 }?.let { offsetMs = it - System.currentTimeMillis() }
        val rj = o.optJSONObject("room")
        val wasIn = _room.value != null
        if (rj == null) {
            _room.value = null
            _messages.value = emptyList()
            ev = 0
            val why = o.optString("ended")
            if (wasIn || why.isNotEmpty()) {
                if (why.isNotEmpty()) _ended.tryEmit(why)
            }
            return
        }
        val room = parseRoom(rj)
        // Ruang lain (mis. pindah) membersihkan chat lama.
        if (_room.value?.code != room.code) { _messages.value = emptyList(); ev = 0 }
        val prev = _room.value
        if (prev != null && prev.code == room.code) {
            val myUid = AccountManager.getInstance().user.value?.id.orEmpty()
            room.members.filter { m -> m.uid != myUid && prev.members.none { it.uid == m.uid } }
                .forEach { _events.tryEmit(MubarEvent("joined", it.display.ifBlank { it.username })) }
            prev.members.filter { m -> m.uid != myUid && room.members.none { it.uid == m.uid } }
                .forEach { _events.tryEmit(MubarEvent("left", it.display.ifBlank { it.username })) }
            if (prev.hostUid != room.hostUid && room.hostUid == myUid) _events.tryEmit(MubarEvent("host_me", ""))
        }
        _room.value = room
        val incoming = parseMessages(o.optJSONArray("messages"))
        if (incoming.isNotEmpty()) {
            val map = LinkedHashMap<Long, MubarMsg>()
            _messages.value.forEach { map[it.seq] = it }
            // Pesan asli milik sendiri sudah tiba lewat polling: buang pesan sementaranya supaya tidak dobel.
            incoming.filter { it.system.isEmpty() && it.seq < Long.MAX_VALUE / 2 }.forEach { real ->
                val dup = map.values.firstOrNull { it.seq > Long.MAX_VALUE / 2 && it.uid == real.uid && it.text == real.text }
                if (dup != null) map.remove(dup.seq)
            }
            incoming.forEach { map[it.seq] = it }
            _messages.value = map.values.sortedBy { it.seq }.takeLast(300)
        }
        ev = maxOf(ev, o.optLong("ev"))
    }

    private fun parseTrack(o: JSONObject) = MubarTrack(o.optString("id"), o.optString("title"), o.optString("artist"), o.optString("thumb"), o.optString("url"), o.optInt("durationSec"), o.optString("qid"))

    private fun parseRoom(o: JSONObject): MubarRoom {
        val ms = o.optJSONArray("members") ?: JSONArray()
        val members = buildList {
            for (i in 0 until ms.length()) {
                val m = ms.optJSONObject(i) ?: continue
                add(MubarMember(m.optString("uid"), m.optString("username"), m.optString("display"), m.optString("av"), m.optString("role")))
            }
        }
        val qa = o.optJSONArray("queue") ?: JSONArray()
        val queue = buildList { for (i in 0 until qa.length()) qa.optJSONObject(i)?.let { add(parseTrack(it)) } }
        val ra = o.optJSONArray("requests") ?: JSONArray()
        val requests = buildList {
            for (i in 0 until ra.length()) {
                val r = ra.optJSONObject(i) ?: continue
                val tj = r.optJSONObject("track") ?: continue
                add(MubarRequest(r.optString("id"), r.optString("uid"), r.optString("username"), r.optString("display"), parseTrack(tj)))
            }
        }
        val ha = o.optJSONArray("history") ?: JSONArray()
        val histList = buildList { for (i in 0 until ha.length()) ha.optJSONObject(i)?.let { add(parseTrack(it)) } }
        return MubarRoom(
            code = o.optString("code"), joinCode = o.optString("joinCode"), name = o.optString("name"), hostUid = o.optString("hostUid"),
            listed = o.optBoolean("listed", true), everyoneControls = o.optBoolean("everyoneControls"), allowRequests = o.optBoolean("allowRequests", true),
            members = members, track = o.optJSONObject("track")?.let { parseTrack(it) },
            startedAt = o.optLong("startedAt"), paused = o.optBoolean("paused"), posMs = o.optLong("posMs"),
            queue = queue, requestCount = o.optInt("requestCount", requests.size), requests = requests, maxMembers = o.optInt("maxMembers", 50),
            desc = o.optString("desc"), history = histList
        )
    }

    private fun parseMessages(arr: JSONArray?): List<MubarMsg> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) add(parseMsg(arr.optJSONObject(i) ?: continue))
        }
    }

    private fun parseMsg(o: JSONObject): MubarMsg {
        val rj = o.optJSONObject("reply")
        val rx = o.optJSONObject("reactions")
        val reactions = buildMap<String, List<String>> {
            rx?.keys()?.forEach { k ->
                val a = rx.optJSONArray(k) ?: return@forEach
                put(k, List(a.length()) { a.optString(it) })
            }
        }
        return MubarMsg(
            seq = o.optLong("seq"), uid = o.optString("uid"), username = o.optString("username"), display = o.optString("display"),
            av = o.optString("av"), text = o.optString("text"), ts = o.optLong("ts"), deleted = o.optBoolean("deleted"),
            reply = rj?.let { MubarReply(it.optLong("seq"), it.optString("username"), it.optString("text"), it.optBoolean("deleted")) },
            reactions = reactions, system = o.optString("system"), target = o.optString("target")
        )
    }

    /* ---------------- aksi (melempar AccountError dari server) ---------------- */

    private fun trackJson(track: Track) = JSONObject().put("id", track.id).put("title", track.title).put("artist", track.artist)
        .put("thumb", track.thumbnailUrl).put("url", track.url).put("durationSec", track.durationSeconds)

    /** Buat ruang. Kalau [current] ada dan cukup panjang, lagu itu langsung diputar. */
    suspend fun create(name: String, listed: Boolean, everyoneControls: Boolean, allowRequests: Boolean, current: Track?, desc: String = "", maxMembers: Int = 50) {
        val b = JSONObject().put("action", "mb_create").put("name", name).put("desc", desc).put("max", maxMembers).put("listed", listed).put("ctl", everyoneControls).put("req", allowRequests)
        if (current != null && current.durationSeconds >= 20) b.put("track", trackJson(current))
        act(b)
    }

    /** Gabung lewat kode, kode berspasi, atau tautan https://nexrify.biz.id/mubar/KODE. */
    suspend fun join(codeOrLink: String) {
        act(JSONObject().put("action", "mb_join").put("joinCode", codeOrLink))
    }

    /** Keluar. Kalau kamu host, kepemimpinan pindah ke anggota lain (ruang bubar kalau kamu sendirian). */
    suspend fun leave() {
        act(JSONObject().put("action", "mb_leave"))
        clearLocal()
    }

    /** Akhiri ruang untuk semua orang. Hanya host. */
    suspend fun endRoom() {
        val code = _room.value?.code ?: return
        act(JSONObject().put("action", "mb_end").put("code", code))
        clearLocal()
    }

    private fun clearLocal() {
        _room.value = null
        _messages.value = emptyList()
        ev = 0
    }

    suspend fun updateSettings(name: String? = null, listed: Boolean? = null, everyoneControls: Boolean? = null, allowRequests: Boolean? = null, desc: String? = null, maxMembers: Int? = null) {
        val code = _room.value?.code ?: return
        val b = JSONObject().put("action", "mb_settings").put("code", code)
        if (name != null) b.put("name", name)
        if (desc != null) b.put("desc", desc)
        if (maxMembers != null) b.put("max", maxMembers)
        if (listed != null) b.put("listed", listed)
        if (everyoneControls != null) b.put("ctl", everyoneControls)
        if (allowRequests != null) b.put("req", allowRequests)
        act(b)
    }

    suspend fun newCode() { simple("mb_newcode") }
    suspend fun kick(uid: String) { simple("mb_kick") { put("uid", uid) } }

    private suspend fun simple(action: String, extra: (JSONObject.() -> Unit)? = null) {
        val code = _room.value?.code ?: return
        val b = JSONObject().put("action", action).put("code", code)
        extra?.invoke(b)
        act(b)
    }

    suspend fun play() = simple("mb_play")
    suspend fun pause() = simple("mb_pause")
    suspend fun next() = simple("mb_next")
    suspend fun seek(posMs: Long) = simple("mb_seek") { put("posMs", posMs) }

    /** Putar lagu ini sekarang (host / pengontrol). */
    suspend fun pick(track: Track) = simple("mb_pick") { put("track", trackJson(track)) }

    /** Tambah ke antrean "Berikutnya" (host / pengontrol). */
    suspend fun queueAdd(track: Track) = simple("mb_queue_add") { put("track", trackJson(track)) }
    suspend fun queueRemove(qid: String) = simple("mb_queue_remove") { put("qid", qid) }
    suspend fun queuePlay(qid: String) = simple("mb_queue_play") { put("qid", qid) }

    /** Anggota biasa meminta lagu; host / pengontrol yang memutuskan. */
    suspend fun requestSong(track: Track) = simple("mb_req_send") { put("track", trackJson(track)) }

    /** mode: "queue" (ke antrean), "now" (putar sekarang), "reject". */
    suspend fun resolveRequest(id: String, mode: String) = simple("mb_req_resolve") { put("id", id); put("mode", mode) }

    private var tempCounter = 0L

    private fun putMessages(add: List<MubarMsg>, removeSeq: Long? = null) {
        val map = LinkedHashMap<Long, MubarMsg>()
        _messages.value.forEach { if (it.seq != removeSeq) map[it.seq] = it }
        add.forEach { map[it.seq] = it }
        _messages.value = map.values.sortedBy { it.seq }.takeLast(300)
    }

    /**
     * Kirim pesan. Pesan langsung muncul di layar pengirim (sementara, dengan nomor semu) tanpa menunggu server,
     * lalu diganti pesan asli saat server menjawab. Kalau gagal, pesan sementara dibuang dan error dilempar.
     */
    suspend fun send(text: String, replyTo: Long?) {
        val room = _room.value ?: return
        val code = room.code
        val me = AccountManager.getInstance().user.value
        val temp = if (me != null) {
            val rep = replyTo?.let { rs -> _messages.value.firstOrNull { it.seq == rs } }
            MubarMsg(
                seq = Long.MAX_VALUE - (tempCounter++), uid = me.id, username = me.username, display = me.display.ifBlank { me.username },
                av = room.members.firstOrNull { it.uid == me.id }?.av.orEmpty(), text = text, ts = serverNowMs(), deleted = false,
                reply = rep?.let { MubarReply(it.seq, it.username, it.text, it.deleted) }, reactions = emptyMap()
            )
        } else null
        if (temp != null) putMessages(listOf(temp))
        try {
            val o = ChatApi.post(token() ?: throw IllegalStateException("not logged in"), JSONObject().put("action", "mb_send").put("code", code).put("text", text).apply { if (replyTo != null) put("replyTo", replyTo) })
            val real = o.optJSONObject("message")?.let { parseMsg(it) }
            if (temp != null) putMessages(listOfNotNull(real), removeSeq = temp.seq) else if (real != null) putMessages(listOf(real))
        } catch (e: Throwable) {
            if (temp != null) putMessages(emptyList(), removeSeq = temp.seq)
            throw e
        }
    }

    suspend fun react(seq: Long, emoji: String) {
        val code = _room.value?.code ?: return
        act(JSONObject().put("action", "mb_react").put("code", code).put("seq", seq).put("emoji", emoji))
        refreshAfterChange(seq)
    }

    suspend fun delete(seq: Long) {
        val code = _room.value?.code ?: return
        act(JSONObject().put("action", "mb_delete").put("code", code).put("seq", seq))
        refreshAfterChange(seq)
    }

    /** Aksi chat mengubah pesan lama, jadi ambil ulang perubahan terbaru segera. */
    private suspend fun refreshAfterChange(@Suppress("UNUSED_PARAMETER") seq: Long) {
        try { refresh() } catch (e: CancellationException) { throw e } catch (_: Throwable) {}
    }
}
