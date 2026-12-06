package id.nexrify.music.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.nexrify.music.data.account.AccountManager
import id.nexrify.music.data.chat.DmImage
import id.nexrify.music.data.chat.DmManager
import id.nexrify.music.data.sticker.Sticker
import id.nexrify.music.data.sticker.StickerStore
import id.nexrify.music.i18n.currentStrings
import id.nexrify.music.ui.components.*
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun tr(id: String, en: String) = if (currentStrings().english) en else id

/** Sticker di gelembung chat: tanpa bubble, ditekan untuk membuka info author. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DmStickerView(img: DmImage, load: suspend (String) -> Bitmap?, onClick: () -> Unit, onLong: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    var bmp by remember(img.id) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(img.id) { mutableStateOf(false) }
    LaunchedEffect(img.id) { val b = load(img.id); bmp = b; failed = b == null }
    Box(Modifier.size(150.dp).combinedClickable(onClick = onClick, onLongClick = onLong), contentAlignment = Alignment.Center) {
        val b = bmp
        when {
            b != null -> Image(b.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.size(150.dp))
            failed -> androidx.compose.material3.Text(currentStrings().dmImageGone, color = colors.textMuted)
            else -> CircularProgressIndicator(color = colors.textMuted, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
        }
    }
}

/** Info sticker yang diterima / dikirim lewat chat. Author asli selalu yang dicatat server. */
@Composable
fun DmStickerSheet(im: DmImage, dms: DmManager, onDismiss: () -> Unit) {
    val st = im.sticker ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { StickerStore.get(ctx) }
    val lib by store.library.collectAsState()
    val me by AccountManager.getInstance().user.collectAsState()
    val bmp by produceState<Bitmap?>(null, im.id) { value = dms.loadImage(im.id) }
    var profile by remember { mutableStateOf(false) }
    var packFor by remember { mutableStateOf<Sticker?>(null) }
    val key = "dm:${st.authorId}:${st.createdAt}"
    val isMineSticker = st.authorId == me?.id
    val existing = lib.stickers.firstOrNull { it.remoteId == key }

    suspend fun ensureSaved(): Sticker? {
        existing?.let { return it }
        val f = dms.imageFile(im.id) ?: return null
        val bytes = withContext(Dispatchers.IO) { f.readBytes() }
        val ext = if (bytes.size > 3 && bytes[0] == 0x89.toByte()) "png" else "webp"
        val src = Sticker("", st.name, st.authorId, st.authorName, st.authorUsername, st.pack, "Custom", st.createdAt, "", key)
        return store.saveForeign(src, bytes, ext)
    }

    val actions = mutableListOf<StickerAction>()
    if (!isMineSticker) {
        if (existing == null) actions += StickerAction(NexIcons.Download, tr("Simpan sticker", "Save sticker")) {
            scope.launch { if (ensureSaved() != null) NexNotifier.success(tr("Sticker disimpan", "Sticker saved")) else NexNotifier.warning(tr("Gagal menyimpan sticker", "Couldn't save the sticker")) }
        }
        val fav = existing != null && existing.id in lib.favorites
        actions += StickerAction(NexIcons.Favorite, if (fav) tr("Hapus dari Favorit", "Remove from Favorites") else tr("Tambah ke Favorit", "Add to Favorites")) {
            scope.launch { ensureSaved()?.let { s -> store.toggleFavorite(s.id) } ?: NexNotifier.warning(tr("Gagal menyimpan sticker", "Couldn't save the sticker")) }
        }
        actions += StickerAction(NexIcons.Group, tr("Tambah ke paket sticker", "Add to sticker pack")) {
            scope.launch { packFor = ensureSaved() ?: run { NexNotifier.warning(tr("Gagal menyimpan sticker", "Couldn't save the sticker")); null } }
        }
    }

    StickerInfoSheet(
        model = bmp, name = st.name, authorName = st.authorName, authorUsername = st.authorUsername, pack = st.pack, createdAt = st.createdAt,
        actions = actions, onProfile = { profile = true }, onDismiss = onDismiss
    )
    if (profile) ChatProfileSheet(
        username = st.authorUsername, isMe = isMineSticker, isMuted = false,
        onMention = {}, onToggleMute = {}, onDismiss = { profile = false }, showActions = false, showMention = false
    )
    packFor?.let { s ->
        val myId = me?.id
        PackPickerDialog(lib.packs.filter { it.ownerId == myId }, s, store, onDismiss = { packFor = null })
    }
}
