package id.nexrify.music.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import id.nexrify.music.data.model.Track
import id.nexrify.music.data.poster.PosterRenderer
import id.nexrify.music.data.poster.PosterState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class PosterRequest(
    val st: PosterState, val tracks: List<Track>, val covers: List<Bitmap?>,
    val photo: Bitmap?, val cutout: Bitmap?, val selectedId: String? = null,
    val brand: Boolean = true, val isPlaying: Boolean = true
) {
    fun render(w: Int, part: PosterRenderer.Part = PosterRenderer.Part.ALL, moving: Int = -1): Bitmap =
        PosterRenderer.render(st, tracks, covers, photo, cutout, w, selectedId = selectedId,
            showBrandFooter = brand, isPlaying = isPlaying, part = part, moving = moving)
}

private class Layers(val below: ImageBitmap, val card: ImageBitmap, val above: ImageBitmap)

/** Status geser kartu. Posisi jari hanya dibaca saat menggambar, jadi tidak ada render ulang selama digeser. */
class PosterDrag {
    var id by mutableStateOf<String?>(null)
        private set
    var delta by mutableStateOf(Offset.Zero)
    var released by mutableStateOf(false)
        private set
    var generation by mutableStateOf(0)
        private set

    fun begin(cardId: String) { id = cardId; delta = Offset.Zero; released = false; generation++ }

    /** Lepas jari: kembalikan posisi akhir kartu untuk disimpan ke state. */
    fun end(st: PosterState): PosterState {
        val cur = id ?: return st
        released = true
        val o = st.offsets[cur] ?: (0f to 0f)
        return st.copy(offsets = st.offsets + (cur to (o.first + delta.x to o.second + delta.y)))
    }

    fun clear() { id = null; released = false }
}

@Composable
fun PosterPreview(request: PosterRequest, drag: PosterDrag, width: Int, hdWidth: Int?, modifier: Modifier) {
    val latest by rememberUpdatedState(request)
    var frame by remember { mutableStateOf<Pair<PosterRequest, ImageBitmap>?>(null) }
    var hd by remember { mutableStateOf<Pair<PosterRequest, ImageBitmap>?>(null) }
    var layers by remember { mutableStateOf<Layers?>(null) }

    // Nomor urut render. Hasil render yang lebih lama tidak boleh menimpa frame yang lebih baru.
    // seq[0] = nomor render terakhir yang dimulai, seq[1] = nomor render yang sedang tampil (hanya diakses di thread utama).
    val seq = remember { IntArray(2) }

    // Satu render dalam satu waktu; permintaan yang menumpuk dilewati, hanya yang terbaru digambar.
    LaunchedEffect(width) {
        snapshotFlow { latest }.conflate().collect { r ->
            val n = ++seq[0]
            val img = withContext(Dispatchers.Default) { r.render(width).asImageBitmap() }
            if (n > seq[1]) { seq[1] = n; frame = r to img }
        }
    }
    // Jalur cepat untuk tombol Suka (love): begitu status like berubah, langsung digambar tanpa menunggu
    // render yang sedang berjalan selesai (dulu love di poster telat sekitar 0,3-0,6 dtk dari love di player).
    LaunchedEffect(width) {
        snapshotFlow { latest.st.likedIds to latest.tracks.map { it.id } }
            .distinctUntilChanged()
            .drop(1)
            .collectLatest {
                val r = latest
                val n = ++seq[0]
                val img = withContext(Dispatchers.Default) { r.render(width).asImageBitmap() }
                if (n > seq[1]) { seq[1] = n; frame = r to img }
            }
    }
    // Setelah diam sebentar, ganti dengan versi tajam (HD).
    if (hdWidth != null) LaunchedEffect(request, drag.id) {
        if (drag.id != null) return@LaunchedEffect
        delay(300)
        hd = request to withContext(Dispatchers.Default) { request.render(hdWidth).asImageBitmap() }
    }
    LaunchedEffect(drag.generation) {
        layers = null
        val r = latest
        val i = r.tracks.indexOfFirst { it.id == drag.id }
        if (i >= 0) layers = withContext(Dispatchers.Default) {
            Layers(
                r.render(width, PosterRenderer.Part.BELOW, i).asImageBitmap(),
                r.render(width, PosterRenderer.Part.CARD, i).asImageBitmap(),
                r.render(width, PosterRenderer.Part.ABOVE, i).asImageBitmap()
            )
        }
    }
    // Lapisan geser dilepas setelah frame dengan posisi baru siap, supaya kartu tidak melompat.
    val f = frame
    SideEffect {
        if (drag.released && f != null && f.first.st.offsets == request.st.offsets) drag.clear()
    }

    Canvas(modifier.clipToBounds()) {
        val sc = maxOf(size.width / PosterRenderer.BW, size.height / PosterRenderer.BH)
        val ox = (size.width - PosterRenderer.BW * sc) / 2f
        val oy = (size.height - PosterRenderer.BH * sc) / 2f
        fun DrawScope.put(img: ImageBitmap, x: Float, y: Float, pad: Float = 0f) = drawImage(
            img,
            dstOffset = IntOffset((ox + (x - pad) * sc).roundToInt(), (oy + (y - pad) * sc).roundToInt()),
            dstSize = IntSize(((PosterRenderer.BW + 2 * pad) * sc).roundToInt(), ((PosterRenderer.BH + 2 * pad) * sc).roundToInt()),
            filterQuality = FilterQuality.Medium
        )
        val l = layers
        if (drag.id != null && l != null) {
            put(l.below, 0f, 0f)
            put(l.card, drag.delta.x, drag.delta.y, PosterRenderer.PAD)
            put(l.above, 0f, 0f)
        } else {
            val sharp = hd?.takeIf { it.first == request }?.second
            (sharp ?: frame?.second)?.let { put(it, 0f, 0f) }
        }
    }
}
