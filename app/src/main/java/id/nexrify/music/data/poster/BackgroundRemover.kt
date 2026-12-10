package id.nexrify.music.data.poster

import android.graphics.Bitmap
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min

/**
 * Potong latar foto. Utama: ML Kit Subject Segmentation (orang, hewan, benda, karakter;
 * modelnya diunduh Google Play services). Cadangan: Selfie Segmentation (offline, khusus orang).
 * Tepi masker dihaluskan dengan guided filter pada resolusi asli foto.
 */
object BackgroundRemover {
    @Volatile var lastUsedFallback = false
        private set

    private val subject by lazy {
        SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build())
    }
    private val selfie by lazy {
        Segmentation.getClient(
            SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                .enableRawSizeMask()
                .build()
        )
    }

    private class Mask(val v: FloatArray, val w: Int, val h: Int)

    private suspend fun <T> Task<T>.awaitOrNull(): T? = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { if (cont.isActive) cont.resume(it) }
        addOnFailureListener { if (cont.isActive) cont.resume(null) }
    }

    private fun scaled(src: Bitmap, long: Int): Bitmap {
        val f = min(1f, long.toFloat() / max(src.width, src.height))
        return if (f >= 1f) src else Bitmap.createScaledBitmap(src, max(1, (src.width * f).toInt()), max(1, (src.height * f).toInt()), true)
    }

    suspend fun cut(src: Bitmap): Bitmap? = withContext(Dispatchers.Default) {
        val input = scaled(src, 1024)
        var mask = runCatching { subject.process(InputImage.fromBitmap(input, 0)) }.getOrNull()
            ?.awaitOrNull()?.foregroundConfidenceMask?.let { buf ->
                buf.rewind()
                Mask(FloatArray(input.width * input.height).also { buf.get(it) }, input.width, input.height)
            }
        lastUsedFallback = mask == null
        if (mask == null) {
            mask = selfie.process(InputImage.fromBitmap(input, 0)).awaitOrNull()?.let { m ->
                val buf = m.buffer.also { it.rewind() }
                Mask(FloatArray(m.width * m.height).also { buf.asFloatBuffer().get(it) }, m.width, m.height)
            }
        }
        val m = mask ?: return@withContext null
        if (m.v.count { it > 0.5f } < m.v.size / 200) return@withContext null
        ensureActive()
        refine(src, m)
    }

    private fun lum(c: Int) = (0.299f * (c shr 16 and 255) + 0.587f * (c shr 8 and 255) + 0.114f * (c and 255)) / 255f

    private fun sample(a: FloatArray, w: Int, h: Int, x: Float, y: Float): Float {
        val fx = x.coerceIn(0f, w - 1f)
        val fy = y.coerceIn(0f, h - 1f)
        val x0 = fx.toInt()
        val y0 = fy.toInt()
        val x1 = min(x0 + 1, w - 1)
        val y1 = min(y0 + 1, h - 1)
        val tx = fx - x0
        val top = a[y0 * w + x0] * (1 - tx) + a[y0 * w + x1] * tx
        val bot = a[y1 * w + x0] * (1 - tx) + a[y1 * w + x1] * tx
        return top + (bot - top) * (fy - y0)
    }

    /** Rata-rata kotak radius r (dua lintasan, jendela geser). */
    private fun box(a: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(a.size)
        val out = FloatArray(a.size)
        fun pass(s: FloatArray, d: FloatArray, lines: Int, len: Int, lineStep: Int, step: Int) {
            for (l in 0 until lines) {
                val base = l * lineStep
                var sum = 0f
                var n = 0
                for (i in 0..min(r, len - 1)) { sum += s[base + i * step]; n++ }
                for (i in 0 until len) {
                    d[base + i * step] = sum / n
                    if (i + r + 1 < len) { sum += s[base + (i + r + 1) * step]; n++ }
                    if (i - r >= 0) { sum -= s[base + (i - r) * step]; n-- }
                }
            }
        }
        pass(a, tmp, h, w, w, 1)
        pass(tmp, out, w, h, 1, w)
        return out
    }

    /** Fast guided filter: koefisien dihitung di resolusi kecil, diterapkan di resolusi penuh. */
    private fun refine(src: Bitmap, m: Mask): Bitmap {
        val small = scaled(src, 768)
        val sw = small.width
        val sh = small.height
        val sp = IntArray(sw * sh).also { small.getPixels(it, 0, sw, 0, 0, sw, sh) }
        val g = FloatArray(sw * sh) { lum(sp[it]) }
        val p = FloatArray(sw * sh) {
            sample(m.v, m.w, m.h, (it % sw + .5f) * m.w / sw - .5f, (it / sw + .5f) * m.h / sh - .5f)
        }
        val r = max(2, max(sw, sh) / 128)
        val mg = box(g, sw, sh, r)
        val mp = box(p, sw, sh, r)
        val gg = box(FloatArray(g.size) { g[it] * g[it] }, sw, sh, r)
        val gp = box(FloatArray(g.size) { g[it] * p[it] }, sw, sh, r)
        val a = FloatArray(g.size) { (gp[it] - mg[it] * mp[it]) / (gg[it] - mg[it] * mg[it] + 0.001f) }
        val b = FloatArray(g.size) { mp[it] - a[it] * mg[it] }
        val ma = box(a, sw, sh, r)
        val mb = box(b, sw, sh, r)

        val w = src.width
        val h = src.height
        val px = IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
        for (y in 0 until h) {
            val ly = (y + .5f) * sh / h - .5f
            for (x in 0 until w) {
                val lx = (x + .5f) * sw / w - .5f
                val i = y * w + x
                val q = sample(ma, sw, sh, lx, ly) * lum(px[i]) + sample(mb, sw, sh, lx, ly)
                val t = ((q - 0.2f) / 0.6f).coerceIn(0f, 1f)
                val alpha = (t * t * (3f - 2f * t) * (px[i] ushr 24)).toInt()
                px[i] = (px[i] and 0x00FFFFFF) or (alpha shl 24)
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}
