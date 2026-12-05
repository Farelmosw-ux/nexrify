package id.nexrify.music.data.sticker

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

/** Pengaturan tampilan sticker yang dipilih pengguna di editor. */
data class StickerEdit(
    /** Pembesaran di atas ukuran "pas di dalam bingkai" (1 = seluruh gambar terlihat). */
    val zoom: Float = 1f,
    /** Geser gambar, dalam pecahan lebar bingkai (-1..1). */
    val panX: Float = 0f,
    val panY: Float = 0f,
    val text: String = "",
    val textColor: Int = Color.WHITE,
    /** Tinggi huruf sebagai pecahan sisi bingkai. */
    val textSize: Float = 0.14f,
    /** Posisi vertikal teks: 0 = atas, 1 = bawah. */
    val textY: Float = 0.82f
)

/**
 * Menggambar sticker 512x512 (format resmi sticker WhatsApp-style) dari foto + pengaturan.
 * Watermark resmi "Nexrify" SELALU digambar di sini, di sudut kanan bawah dengan ukuran sebanding
 * sisi bingkai, sehingga preview dan berkas yang disimpan identik.
 */
object StickerRenderer {
    const val SIZE = 512
    const val WATERMARK = "Nexrify"
    /** Batas ukuran berkas sticker yang dibuat aplikasi. */
    const val MAX_BYTES = 400 * 1024

    fun render(src: Bitmap, e: StickerEdit, size: Int = SIZE, drawWatermark: Boolean = true): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val fit = min(size.toFloat() / src.width, size.toFloat() / src.height) * e.zoom.coerceIn(0.3f, 5f)
        val w = src.width * fit
        val h = src.height * fit
        val left = (size - w) / 2f + e.panX * size
        val top = (size - h) / 2f + e.panY * size
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(src, null, android.graphics.RectF(left, top, left + w, top + h), p)

        if (e.text.isNotBlank()) drawText(c, e.text.trim(), e, size)
        if (drawWatermark) drawWatermark(c, size)
        return out
    }

    private fun drawText(c: Canvas, text: String, e: StickerEdit, size: Int) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = e.textColor; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER; textSize = size * e.textSize.coerceIn(0.05f, 0.3f)
        }
        // Kecilkan otomatis supaya teks tidak keluar dari bingkai.
        val maxW = size * 0.9f
        val tw = fill.measureText(text)
        if (tw > maxW) fill.textSize = fill.textSize * maxW / tw
        val stroke = Paint(fill).apply {
            style = Paint.Style.STROKE; strokeWidth = fill.textSize * 0.16f; strokeJoin = Paint.Join.ROUND
            color = if (Color.luminance(e.textColor) > 0.5f) Color.BLACK else Color.WHITE
        }
        val y = (size * e.textY.coerceIn(0.1f, 0.95f))
        c.drawText(text, size / 2f, y, stroke)
        c.drawText(text, size / 2f, y, fill)
    }

    private fun drawWatermark(c: Canvas, size: Int) {
        val ts = size * 0.052f
        val margin = size * 0.025f
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 255, 255, 255); textSize = ts
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.RIGHT
        }
        val stroke = Paint(fill).apply {
            style = Paint.Style.STROKE; strokeWidth = ts * 0.2f; strokeJoin = Paint.Join.ROUND; color = Color.argb(200, 0, 0, 0)
        }
        val x = size - margin
        val y = size - margin - fill.descent()
        c.drawText(WATERMARK, x, y, stroke)
        c.drawText(WATERMARK, x, y, fill)
    }

    /** Kompres ke berkas sticker. PNG dulu; bila melebihi [MAX_BYTES] pakai WebP berkualitas tinggi (transparansi tetap). */
    fun encode(bmp: Bitmap): Pair<ByteArray, String> {
        val png = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        if (png.size <= MAX_BYTES) return png to "png"
        var q = 92
        while (q >= 50) {
            @Suppress("DEPRECATION")
            val fmt = if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
            val b = ByteArrayOutputStream().also { bmp.compress(fmt, q, it) }.toByteArray()
            if (b.size <= MAX_BYTES || q <= 50) return b to "webp"
            q -= 14
        }
        return png to "png"
    }

    /** Bitmap dari foto besar diperkecil dulu agar editor ringan. */
    fun limit(src: Bitmap, maxSide: Int = 1024): Bitmap {
        val m = max(src.width, src.height)
        if (m <= maxSide) return src
        val f = maxSide.toFloat() / m
        return Bitmap.createScaledBitmap(src, (src.width * f).toInt().coerceAtLeast(1), (src.height * f).toInt().coerceAtLeast(1), true)
    }
}
