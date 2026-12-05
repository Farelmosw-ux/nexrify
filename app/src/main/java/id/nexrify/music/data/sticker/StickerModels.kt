package id.nexrify.music.data.sticker

import org.json.JSONArray
import org.json.JSONObject

/**
 * Satu sticker. Identitas pembuat (authorId / authorName / authorUsername) diambil dari akun Nexrify
 * yang membuat sticker saat dibuat, lalu TIDAK PERNAH diubah: menyimpan sticker orang lain tetap
 * membawa pembuat aslinya.
 */
data class Sticker(
    val id: String,
    val name: String,
    val authorId: String,
    val authorName: String,
    val authorUsername: String,
    val pack: String,
    val category: String,
    val createdAt: Long,
    /** Nama berkas di penyimpanan lokal akun ini (relatif ke folder sticker akun). */
    val file: String,
    /** Id sticker di server bila berasal dari komunitas / sudah dipublikasikan. Kosong = hanya lokal. */
    val remoteId: String = ""
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("authorId", authorId).put("authorName", authorName)
        .put("authorUsername", authorUsername).put("pack", pack).put("category", category)
        .put("createdAt", createdAt).put("file", file).put("remoteId", remoteId)

    companion object {
        fun fromJson(o: JSONObject) = Sticker(
            id = o.getString("id"), name = o.optString("name"), authorId = o.optString("authorId"),
            authorName = o.optString("authorName"), authorUsername = o.optString("authorUsername"),
            pack = o.optString("pack"), category = o.optString("category", "Custom"),
            createdAt = o.optLong("createdAt"), file = o.getString("file"), remoteId = o.optString("remoteId")
        )
    }
}

/** Paket sticker milik satu akun ([ownerId]). Hanya pemilik yang boleh mengubah / menghapus. */
data class StickerPack(
    val id: String,
    val name: String,
    val ownerId: String,
    val ownerUsername: String,
    val createdAt: Long,
    val stickerIds: List<String>
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("ownerId", ownerId).put("ownerUsername", ownerUsername)
        .put("createdAt", createdAt).put("stickerIds", JSONArray(stickerIds))

    companion object {
        fun fromJson(o: JSONObject): StickerPack {
            val arr = o.optJSONArray("stickerIds") ?: JSONArray()
            return StickerPack(
                o.getString("id"), o.optString("name"), o.optString("ownerId"), o.optString("ownerUsername"),
                o.optLong("createdAt"), List(arr.length()) { arr.getString(it) }
            )
        }
    }
}

/** Isi pustaka sticker satu akun di perangkat ini. */
data class StickerLibrary(
    val stickers: List<Sticker> = emptyList(),
    val packs: List<StickerPack> = emptyList(),
    val favorites: List<String> = emptyList(),
    val recent: List<String> = emptyList()
)

val STICKER_CATEGORIES = listOf("Popular", "New", "Trending", "Funny", "Anime", "Reaction", "Cute", "Meme", "Custom")
/** Kategori yang boleh dipilih pembuat. Popular / New / Trending dihitung server, bukan dipilih. */
val STICKER_CREATE_CATEGORIES = listOf("Funny", "Anime", "Reaction", "Cute", "Meme", "Custom")
