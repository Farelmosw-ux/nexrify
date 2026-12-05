package id.nexrify.music.data.sticker

import android.content.Context
import id.nexrify.music.data.account.AccountManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Pustaka sticker di perangkat, dipisah per akun Nexrify (folder files/stickers/<userId>).
 * Aturan kepemilikan ditegakkan di sini: hanya pembuat asli yang boleh menghapus sticker aslinya,
 * hanya pemilik pack yang boleh mengubah pack, dan identitas pembuat tidak pernah diubah.
 */
class StickerStore private constructor(private val appContext: Context) {

    private val lock = Any()
    private var loadedFor: String? = null
    private val _library = MutableStateFlow(StickerLibrary())
    val library: StateFlow<StickerLibrary> = _library.asStateFlow()

    private fun userId(): String? = AccountManager.getInstance().userId()
    private fun dir(uid: String) = File(appContext.filesDir, "stickers/$uid").apply { mkdirs() }
    private fun index(uid: String) = File(dir(uid), "index.json")

    fun fileOf(s: Sticker): File? = userId()?.let { File(dir(it), s.file) }

    /** Muat pustaka akun yang sedang masuk. Aman dipanggil berulang. */
    suspend fun ensureLoaded() = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val uid = userId() ?: run { _library.value = StickerLibrary(); loadedFor = null; return@synchronized }
            if (loadedFor == uid) return@synchronized
            _library.value = readIndex(uid)
            loadedFor = uid
        }
    }

    private fun readIndex(uid: String): StickerLibrary {
        val f = index(uid)
        if (!f.exists()) return StickerLibrary()
        return runCatching {
            val o = JSONObject(f.readText())
            fun strs(k: String): List<String> { val a = o.optJSONArray(k) ?: JSONArray(); return List(a.length()) { a.getString(it) } }
            val st = o.optJSONArray("stickers") ?: JSONArray()
            val pk = o.optJSONArray("packs") ?: JSONArray()
            StickerLibrary(
                stickers = List(st.length()) { Sticker.fromJson(st.getJSONObject(it)) }.filter { File(dir(uid), it.file).exists() },
                packs = List(pk.length()) { StickerPack.fromJson(pk.getJSONObject(it)) },
                favorites = strs("favorites"), recent = strs("recent")
            )
        }.getOrDefault(StickerLibrary())
    }

    private fun commit(uid: String, lib: StickerLibrary) {
        val o = JSONObject()
            .put("stickers", JSONArray().also { a -> lib.stickers.forEach { a.put(it.toJson()) } })
            .put("packs", JSONArray().also { a -> lib.packs.forEach { a.put(it.toJson()) } })
            .put("favorites", JSONArray(lib.favorites)).put("recent", JSONArray(lib.recent))
        val tmp = File(dir(uid), "index.json.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(index(uid)).also { if (!it) { index(uid).delete(); tmp.renameTo(index(uid)) } }
        _library.value = lib
    }

    private inline fun <T> mutate(block: (String, StickerLibrary) -> Pair<StickerLibrary, T>): T = synchronized(lock) {
        val uid = userId() ?: throw IllegalStateException("not_logged_in")
        if (loadedFor != uid) { _library.value = readIndex(uid); loadedFor = uid }
        val (lib, result) = block(uid, _library.value)
        commit(uid, lib)
        result
    }

    /** Simpan sticker baru buatan akun ini. Pembuat diambil dari akun yang sedang masuk, bukan dari parameter. */
    suspend fun addCreated(png: ByteArray, ext: String, name: String, pack: String, category: String): Sticker = withContext(Dispatchers.IO) {
        val u = AccountManager.getInstance().user.value ?: throw IllegalStateException("not_logged_in")
        mutate { uid, lib ->
            val id = UUID.randomUUID().toString()
            val fname = "$id.$ext"
            File(dir(uid), fname).writeBytes(png)
            val s = Sticker(id, name, u.id, u.display.ifBlank { u.username }, u.username, pack, category, System.currentTimeMillis(), fname)
            lib.copy(stickers = listOf(s) + lib.stickers) to s
        }
    }

    /** Ambil sticker milik orang lain. Pembuat asli ([src]) dipertahankan apa adanya. */
    suspend fun saveForeign(src: Sticker, bytes: ByteArray, ext: String): Sticker = withContext(Dispatchers.IO) {
        mutate { uid, lib ->
            lib.stickers.firstOrNull { it.remoteId.isNotBlank() && it.remoteId == src.remoteId }?.let { return@mutate lib to it }
            val id = UUID.randomUUID().toString()
            val fname = "$id.$ext"
            File(dir(uid), fname).writeBytes(bytes)
            val s = src.copy(id = id, file = fname)
            lib.copy(stickers = listOf(s) + lib.stickers) to s
        }
    }

    fun isMine(s: Sticker) = s.authorId.isNotBlank() && s.authorId == userId()

    /** Hapus dari pustaka. Sticker buatan sendiri dihapus total; sticker orang lain hanya dilepas dari simpanan akun ini. */
    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        mutate { uid, lib ->
            val s = lib.stickers.firstOrNull { it.id == id } ?: return@mutate lib to Unit
            File(dir(uid), s.file).delete()
            lib.copy(
                stickers = lib.stickers.filterNot { it.id == id },
                packs = lib.packs.map { p -> if (p.ownerId == uid) p.copy(stickerIds = p.stickerIds - id) else p },
                favorites = lib.favorites - id, recent = lib.recent - id
            ) to Unit
        }
    }

    /** Tandai sticker buatan sendiri sudah dipublikasikan ke komunitas (id dari server). */
    suspend fun markPublished(id: String, remoteId: String) = withContext(Dispatchers.IO) {
        mutate { uid, lib ->
            lib.copy(stickers = lib.stickers.map { if (it.id == id && it.authorId == uid) it.copy(remoteId = remoteId) else it }) to Unit
        }
    }

    suspend fun toggleFavorite(id: String) = withContext(Dispatchers.IO) {
        mutate { _, lib -> lib.copy(favorites = if (id in lib.favorites) lib.favorites - id else listOf(id) + lib.favorites) to Unit }
    }

    suspend fun markUsed(id: String) = withContext(Dispatchers.IO) {
        mutate { _, lib -> lib.copy(recent = (listOf(id) + lib.recent.filterNot { it == id }).take(40)) to Unit }
    }

    suspend fun createPack(name: String): StickerPack = withContext(Dispatchers.IO) {
        val u = AccountManager.getInstance().user.value ?: throw IllegalStateException("not_logged_in")
        mutate { _, lib ->
            val p = StickerPack(UUID.randomUUID().toString(), name.trim().take(40), u.id, u.username, System.currentTimeMillis(), emptyList())
            lib.copy(packs = listOf(p) + lib.packs) to p
        }
    }

    /** Tambah sticker ke pack. Ditolak (false) bila pack bukan milik akun ini. */
    suspend fun addToPack(packId: String, stickerId: String): Boolean = withContext(Dispatchers.IO) {
        mutate { uid, lib ->
            val p = lib.packs.firstOrNull { it.id == packId && it.ownerId == uid } ?: return@mutate lib to false
            if (lib.stickers.none { it.id == stickerId }) return@mutate lib to false
            lib.copy(packs = lib.packs.map { if (it.id == packId && stickerId !in it.stickerIds) it.copy(stickerIds = it.stickerIds + stickerId) else it }) to true
        }
    }

    suspend fun removeFromPack(packId: String, stickerId: String): Boolean = withContext(Dispatchers.IO) {
        mutate { uid, lib ->
            if (lib.packs.none { it.id == packId && it.ownerId == uid }) return@mutate lib to false
            lib.copy(packs = lib.packs.map { if (it.id == packId) it.copy(stickerIds = it.stickerIds - stickerId) else it }) to true
        }
    }

    suspend fun deletePack(packId: String): Boolean = withContext(Dispatchers.IO) {
        mutate { uid, lib ->
            if (lib.packs.none { it.id == packId && it.ownerId == uid }) return@mutate lib to false
            lib.copy(packs = lib.packs.filterNot { it.id == packId }) to true
        }
    }

    companion object {
        @Volatile private var inst: StickerStore? = null
        fun get(ctx: Context): StickerStore = inst ?: synchronized(this) { inst ?: StickerStore(ctx.applicationContext).also { inst = it } }
    }
}
