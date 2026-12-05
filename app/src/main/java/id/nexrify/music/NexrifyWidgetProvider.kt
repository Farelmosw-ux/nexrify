package id.nexrify.music

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import id.nexrify.music.data.streak.FlameState
import id.nexrify.music.data.streak.StreakManager
import id.nexrify.music.i18n.currentStrings
import id.nexrify.music.service.PlaybackBridge
import id.nexrify.music.service.PlaybackService

/**
 * Widget layar utama Nexrify dengan tiga ukuran:
 *  - Ringkas 4x1  ([NexrifyWidgetProvider])
 *  - Kotak   2x2  ([NexrifyWidgetSquareProvider])
 *  - Besar   4x2  ([NexrifyWidgetLargeProvider])
 *
 * Semua tombol memakai PendingIntent eksplisit (bukan media key), jadi tetap bisa diklik walau aplikasi
 * sedang tidak terbuka:
 *  - Jeda / Berikutnya / Sebelumnya / Suka -> broadcast ke receiver ini (proses pemutar sedang hidup).
 *  - Putar -> [WidgetActionActivity] (tembus pandang, langsung menutup sendiri). Activity boleh dimulai dari
 *    klik widget, dan kalau pemutar sudah mati ia membuka aplikasi untuk melanjutkan lagu terakhir.
 */
open class NexrifyWidgetProvider : AppWidgetProvider() {

    internal open val kind: Int get() = KIND_COMPACT

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        safeUpdate(context, manager, ids, kind)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) {
        safeUpdate(context, manager, intArrayOf(id), kind)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetConfig.delete(context, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_PAUSE -> {
                val p = PlaybackService.playerRef
                if (p != null && p.isPlaying) p.pause()
                else openAppToPlay(context)
                refresh(context)
            }
            ACTION_PREV -> context.sendBroadcast(Intent(PlaybackService.ACTION_PREV).setPackage(context.packageName))
            ACTION_NEXT -> context.sendBroadcast(Intent(PlaybackService.ACTION_NEXT).setPackage(context.packageName))
            ACTION_LIKE -> PlaybackBridge.onToggleFavorite?.invoke()
        }
    }

    companion object {
        const val KIND_COMPACT = 0
        const val KIND_SQUARE = 1
        const val KIND_LARGE = 2

        private const val PREFS = "nexrify_widget"
        internal const val ACTION_PAUSE = "id.nexrify.music.WIDGET_PAUSE"
        private const val ACTION_PREV = "id.nexrify.music.WIDGET_PREV"
        private const val ACTION_NEXT = "id.nexrify.music.WIDGET_NEXT"
        private const val ACTION_LIKE = "id.nexrify.music.WIDGET_LIKE"

        @Volatile private var cachedArtwork: Bitmap? = null
        @Volatile private var cachedArtworkTitle: String? = null
        @Volatile private var cachedArtColor: Int = 0xFF3A4256.toInt()
        @Volatile private var posMs: Long = 0L
        @Volatile private var durMs: Long = 0L
        private val DEFAULT_ART_COLOR: Int = 0xFF3A4256.toInt()

        private val providers = listOf(
            NexrifyWidgetProvider::class.java to KIND_COMPACT,
            NexrifyWidgetSquareProvider::class.java to KIND_SQUARE,
            NexrifyWidgetLargeProvider::class.java to KIND_LARGE
        )

        fun save(context: Context, title: String, artist: String, playing: Boolean) {
            if (title != cachedArtworkTitle) {
                cachedArtwork = null
                cachedArtworkTitle = title
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("title", title)
                .putString("artist", artist)
                .putBoolean("playing", playing)
                .apply()
        }

        fun saveLiked(context: Context, liked: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("liked", liked).apply()
        }

        /** Kembalikan widget ke keadaan kosong (dipakai saat keluar akun). */
        fun reset(context: Context) {
            cachedArtwork = null
            cachedArtworkTitle = null
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
            refresh(context)
        }

        // RemoteViews dibatasi sekitar 6,9 MB memori bitmap total. Sampul dikecilkan dulu supaya aman.
        private const val MAX_ART_SIDE = 320

        private fun shrink(src: Bitmap): Bitmap {
            return try {
                val soft = if (src.config == Bitmap.Config.HARDWARE) {
                    src.copy(Bitmap.Config.ARGB_8888, false) ?: return src
                } else src
                val longest = maxOf(soft.width, soft.height)
                if (longest <= MAX_ART_SIDE) soft
                else {
                    val scale = MAX_ART_SIDE.toFloat() / longest
                    Bitmap.createScaledBitmap(
                        soft,
                        (soft.width * scale).toInt().coerceAtLeast(1),
                        (soft.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                }
            } catch (_: Throwable) {
                src
            }
        }

        fun updateArtwork(context: Context, bitmap: Bitmap) {
            cachedArtwork = shrink(bitmap)
            cachedArtColor = dominantColor(cachedArtwork!!)
            refresh(context)
        }

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            for ((cls, kind) in providers) {
                val ids = manager.getAppWidgetIds(ComponentName(context, cls))
                if (ids.isNotEmpty()) safeUpdate(context, manager, ids, kind)
            }
        }

        /** Perbarui widget. Kalau sistem menolak (memori bitmap terlalu besar), ulangi tanpa sampul, jangan sampai crash. */
        private fun safeUpdate(context: Context, manager: AppWidgetManager, ids: IntArray, kind: Int) {
            for (id in ids) {
                try {
                    manager.updateAppWidget(id, buildViews(context, manager, id, kind))
                } catch (_: IllegalArgumentException) {
                    cachedArtwork = null
                    try { manager.updateAppWidget(id, buildViews(context, manager, id, kind)) } catch (_: Throwable) {}
                } catch (_: Throwable) {
                }
            }
        }

        // ------------------------------------------------------------------ gambar

        private fun roundedArt(art: Bitmap, sidePx: Int, radiusPx: Float): Bitmap {
            val out = Bitmap.createBitmap(sidePx, sidePx, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val path = Path().apply { addRoundRect(RectF(0f, 0f, sidePx.toFloat(), sidePx.toFloat()), radiusPx, radiusPx, Path.Direction.CW) }
            c.clipPath(path)
            drawCenterCrop(c, art, sidePx.toFloat(), sidePx.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            return out
        }

        private fun drawCenterCrop(c: Canvas, art: Bitmap, w: Float, h: Float, paint: Paint) {
            val s = maxOf(w / art.width, h / art.height)
            val dw = art.width * s
            val dh = art.height * s
            val l = (w - dw) / 2f
            val t = (h - dh) / 2f
            c.drawBitmap(art, null, RectF(l, t, l + dw, t + dh), paint)
        }

        /** Blur ringan: kecilkan sampul lalu rata-ratakan piksel dua kali. Murah, cukup halus untuk latar kaca. */
        private fun softBlur(art: Bitmap, side: Int): Bitmap {
            val w = side.coerceAtLeast(6)
            val h = (side * art.height.toFloat() / art.width).toInt().coerceAtLeast(6)
            val small = Bitmap.createScaledBitmap(art, w, h, true)
            val px = IntArray(w * h)
            small.getPixels(px, 0, w, 0, 0, w, h)
            val r = 2
            repeat(2) {
                val tmp = IntArray(px.size)
                for (y in 0 until h) for (x in 0 until w) {
                    var a = 0; var rr = 0; var g = 0; var b = 0; var n = 0
                    for (k in -r..r) {
                        val xx = (x + k).coerceIn(0, w - 1)
                        val p = px[y * w + xx]
                        a += p ushr 24; rr += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255; n++
                    }
                    tmp[y * w + x] = ((a / n) shl 24) or ((rr / n) shl 16) or ((g / n) shl 8) or (b / n)
                }
                for (y in 0 until h) for (x in 0 until w) {
                    var a = 0; var rr = 0; var g = 0; var b = 0; var n = 0
                    for (k in -r..r) {
                        val yy = (y + k).coerceIn(0, h - 1)
                        val p = tmp[yy * w + x]
                        a += p ushr 24; rr += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255; n++
                    }
                    px[y * w + x] = ((a / n) shl 24) or ((rr / n) shl 16) or ((g / n) shl 8) or (b / n)
                }
            }
            small.setPixels(px, 0, w, 0, 0, w, h)
            return small
        }

        /** Warna dominan sampul (rata-rata berbobot kejenuhan). */
        private fun dominantColor(art: Bitmap): Int {
            return try {
                val s = Bitmap.createScaledBitmap(art, 16, 16, true)
                var r = 0.0; var g = 0.0; var b = 0.0; var wSum = 0.0
                val hsv = FloatArray(3)
                for (y in 0 until 16) for (x in 0 until 16) {
                    val p = s.getPixel(x, y)
                    Color.colorToHSV(p, hsv)
                    val w = 0.15 + hsv[1] * hsv[2]
                    r += Color.red(p) * w; g += Color.green(p) * w; b += Color.blue(p) * w; wSum += w
                }
                Color.rgb((r / wSum).toInt(), (g / wSum).toInt(), (b / wSum).toInt())
            } catch (_: Throwable) { DEFAULT_ART_COLOR }
        }

        private fun withAlpha(color: Int, a: Float): Int =
            (color and 0x00FFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)

        private fun luminance(c: Int): Float =
            (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f

        private class Ink(val main: Int, val soft: Int, val lightBg: Boolean, val accent: Int)

        private fun resolveInk(cfg: WidgetConfig, hasArt: Boolean): Ink {
            val artColor = cachedArtColor
            val lightBg = cfg.style == WidgetConfig.STYLE_LIGHT ||
                (cfg.style == WidgetConfig.STYLE_ART && luminance(artColor) > 0.62f)
            val main = if (lightBg) Color.parseColor("#FF0B0D12") else Color.WHITE
            val soft = withAlpha(main, 0.72f)
            val accent = if (cfg.accent != WidgetConfig.ACCENT_FROM_ART) cfg.accent
            else if (!hasArt) (if (lightBg) main else Color.parseColor("#FFA5F3FC"))
            else {
                val hsv = FloatArray(3)
                Color.colorToHSV(artColor, hsv)
                if (lightBg) { hsv[2] = hsv[2].coerceAtMost(0.5f) } else { hsv[2] = hsv[2].coerceAtLeast(0.92f); hsv[1] = hsv[1].coerceAtMost(0.55f) }
                Color.HSVToColor(hsv)
            }
            return Ink(main, soft, lightBg, accent)
        }

        /**
         * Latar widget digambar sendiri (RemoteViews tidak bisa memotong sudut membulat): kaca dengan sampul
         * diburamkan, kaca bening, gelap, terang, atau warna sampul. Kilau, ketebalan, lengkung, dan blur
         * mengikuti pengaturan widget.
         */
        private fun backdrop(context: Context, art: Bitmap?, cfg: WidgetConfig, wDp: Int, hDp: Int): Bitmap {
            val d = context.resources.displayMetrics.density
            var w = (wDp * d)
            var h = (hDp * d)
            val longest = maxOf(w, h)
            val k = if (longest > 640f) 640f / longest else 1f
            w *= k; h *= k
            val wi = w.toInt().coerceAtLeast(64)
            val hi = h.toInt().coerceAtLeast(64)
            val radius = (cfg.corner / 100f * 36f) * d * k
            val thick = cfg.thickness / 100f
            val shine = cfg.shine / 100f
            val blur = cfg.artBlur / 100f

            val out = Bitmap.createBitmap(wi, hi, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val rect = RectF(0f, 0f, wi.toFloat(), hi.toFloat())
            c.clipPath(Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) })
            val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            val side = (72f * (1f - blur * 0.9f)).toInt()
            fun drawBlurred(alpha: Float) {
                if (art == null) return
                val p = Paint(smooth).apply { this.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt() }
                drawCenterCrop(c, softBlur(art, side), wi.toFloat(), hi.toFloat(), p)
            }

            when (cfg.style) {
                WidgetConfig.STYLE_CLEAR -> {
                    drawBlurred(0.30f + 0.30f * thick)
                    c.drawColor(withAlpha(Color.WHITE, 0.05f + 0.10f * thick))
                    c.drawColor(withAlpha(Color.BLACK, 0.12f))
                }
                WidgetConfig.STYLE_DARK -> {
                    c.drawColor(withAlpha(Color.parseColor("#0C1017"), 0.72f + 0.26f * thick))
                    drawBlurred(0.28f * blur)
                }
                WidgetConfig.STYLE_LIGHT -> {
                    c.drawColor(withAlpha(Color.parseColor("#F7F8FB"), 0.70f + 0.28f * thick))
                    drawBlurred(0.18f * blur)
                }
                WidgetConfig.STYLE_ART -> {
                    c.drawColor(withAlpha(cachedArtColor, 0.78f + 0.20f * thick))
                    drawBlurred(0.35f * blur + 0.1f)
                }
                else -> { // kaca
                    if (art == null) c.drawColor(withAlpha(Color.parseColor("#0C1017"), 0.80f))
                    drawBlurred(0.55f + 0.35f * thick)
                    c.drawColor(withAlpha(Color.parseColor("#0A0D12"), 0.15f + 0.25f * thick))
                }
            }
            if (art == null && cfg.style != WidgetConfig.STYLE_LIGHT && cfg.style != WidgetConfig.STYLE_ART) {
                c.drawRect(rect, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        wi * 0.85f, hi * 0.1f, maxOf(wi, hi) * 0.9f,
                        intArrayOf(Color.parseColor("#4DA5F3FC"), Color.parseColor("#00A5F3FC")), null, Shader.TileMode.CLAMP
                    )
                })
            }
            // Kilau kaca: pantulan putih miring dari pojok kiri atas.
            c.drawRect(rect, Paint().apply {
                shader = LinearGradient(
                    0f, 0f, wi * 0.8f, hi * 0.9f,
                    intArrayOf(withAlpha(Color.WHITE, 0.06f + 0.30f * shine), withAlpha(Color.WHITE, 0f)),
                    floatArrayOf(0f, 0.6f), Shader.TileMode.CLAMP
                )
            })
            // Garis tepi: terang di atas, redup di bawah. Ketebalan kaca ikut menebalkan garis.
            val bw = (0.8f + 1.4f * thick) * d * k
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = bw
                shader = LinearGradient(
                    0f, 0f, 0f, hi.toFloat(),
                    withAlpha(Color.WHITE, 0.22f + 0.55f * shine), withAlpha(Color.WHITE, 0.08f + 0.12f * shine),
                    Shader.TileMode.CLAMP
                )
            }
            c.drawRoundRect(RectF(bw / 2, bw / 2, wi - bw / 2, hi - bw / 2), radius, radius, stroke)
            return out
        }

        private fun sizeDp(manager: AppWidgetManager, id: Int, defW: Int, defH: Int): Pair<Int, Int> {
            val o = manager.getAppWidgetOptions(id)
            val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, defW).takeIf { it > 0 } ?: defW
            val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, defH).takeIf { it > 0 } ?: defH
            return w to h
        }

        private fun fmt(ms: Long): String {
            val s = (ms.coerceAtLeast(0) / 1000).toInt()
            return "%d:%02d".format(s / 60, s % 60)
        }

        private fun progressBitmap(context: Context, wDp: Int, frac: Float, ink: Ink): Bitmap {
            val d = context.resources.displayMetrics.density
            val wpx = (wDp * d).toInt().coerceIn(120, 480)
            val hpx = (6 * d).toInt().coerceAtLeast(6)
            val bmp = Bitmap.createBitmap(wpx, hpx, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val r = hpx / 2f
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = withAlpha(ink.main, 0.28f)
            c.drawRoundRect(RectF(0f, 0f, wpx.toFloat(), hpx.toFloat()), r, r, p)
            val fill = (wpx * frac.coerceIn(0f, 1f)).coerceAtLeast(if (frac > 0f) hpx.toFloat() else 0f)
            if (fill > 0f) {
                p.color = ink.accent
                c.drawRoundRect(RectF(0f, 0f, fill, hpx.toFloat()), r, r, p)
            }
            return bmp
        }

        private fun layoutFor(kind: Int) = when (kind) {
            KIND_SQUARE -> R.layout.widget_square
            KIND_LARGE -> R.layout.widget_large
            else -> R.layout.widget_player
        }

        private fun kindOf(manager: AppWidgetManager, id: Int): Int {
            val cn = manager.getAppWidgetInfo(id)?.provider?.className.orEmpty()
            return when {
                cn.endsWith("NexrifyWidgetSquareProvider") -> KIND_SQUARE
                cn.endsWith("NexrifyWidgetLargeProvider") -> KIND_LARGE
                else -> KIND_COMPACT
            }
        }

        /** Dipanggil tiap detik dari pemutar (thread utama): memperbarui bilah progres saja, tanpa menggambar ulang latar. */
        fun updateProgress(context: Context, posMs: Long, durMs: Long) {
            this.posMs = posMs
            this.durMs = durMs
            try {
                val manager = AppWidgetManager.getInstance(context)
                for ((cls, kind) in providers) {
                    if (kind == KIND_COMPACT) continue
                    for (id in manager.getAppWidgetIds(ComponentName(context, cls))) {
                        val cfg = WidgetConfig.load(context, id)
                        if (!cfg.showProgress) continue
                        val (w, _) = sizeDp(manager, id, if (kind == KIND_SQUARE) 146 else 300, 146)
                        val ink = resolveInk(cfg, cachedArtwork != null)
                        val v = RemoteViews(context.packageName, layoutFor(kind))
                        val barW = if (kind == KIND_LARGE) w - 28 - 98 - 14 - 80 else w - 24 - 80
                        v.setImageViewBitmap(R.id.widget_progress, progressBitmap(context, barW, if (durMs > 0) posMs.toFloat() / durMs else 0f, ink))
                        v.setTextViewText(R.id.widget_time_cur, fmt(posMs))
                        v.setTextViewText(R.id.widget_time_total, fmt(durMs))
                        manager.partiallyUpdateAppWidget(id, v)
                    }
                }
            } catch (_: Throwable) {
            }
        }

        // ------------------------------------------------------------------ tampilan

        /** Tampilan pratinjau untuk halaman pengaturan (tanpa aksi klik, dengan contoh lagu bila belum ada). */
        fun buildPreview(context: Context, kind: Int, cfg: WidgetConfig, wDp: Int, hDp: Int): RemoteViews =
            buildViews(context, kind, cfg, wDp, hDp, preview = true)

        fun previewBaseColor(): Int = cachedArtColor

        fun kindForWidget(context: Context, id: Int): Int = kindOf(AppWidgetManager.getInstance(context), id)

        private fun buildViews(context: Context, manager: AppWidgetManager, id: Int, kind: Int): RemoteViews {
            val (w, h) = when (kind) {
                KIND_SQUARE -> sizeDp(manager, id, 146, 146)
                KIND_LARGE -> sizeDp(manager, id, 300, 146)
                else -> sizeDp(manager, id, 300, 70)
            }
            return buildViews(context, kind, WidgetConfig.load(context, id), w, h, preview = false)
        }

        private fun buildViews(context: Context, kind: Int, cfg: WidgetConfig, wDp: Int, hDp: Int, preview: Boolean): RemoteViews {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            var title = prefs.getString("title", "").orEmpty()
            var artist = prefs.getString("artist", "").orEmpty()
            val playing = prefs.getBoolean("playing", false) && PlaybackService.alive
            val liked = prefs.getBoolean("liked", false)
            val d = context.resources.displayMetrics.density
            val art = cachedArtwork
            var idle = title.isBlank()
            var pos = posMs
            var dur = durMs
            if (preview && idle) { title = "Judul lagu"; artist = "Nama artis"; idle = false; pos = 48_000; dur = 286_000 }

            val views = RemoteViews(context.packageName, layoutFor(kind))
            val ink = resolveInk(cfg, art != null)
            val scale = when (cfg.textSize) { WidgetConfig.TEXT_SMALL -> 0.88f; WidgetConfig.TEXT_LARGE -> 1.14f; else -> 1f }
            val (titleSp, artistSp) = when (kind) { KIND_LARGE -> 17f to 12f; KIND_SQUARE -> 14f to 12f; else -> 14f to 11f }

            views.setTextViewText(R.id.widget_title, if (idle) "Nexrify" else title)
            views.setTextViewText(R.id.widget_artist, if (idle) currentStrings().noSongPlaying else artist)
            views.setTextColor(R.id.widget_title, ink.main)
            views.setTextColor(R.id.widget_artist, ink.soft)
            views.setTextViewTextSize(R.id.widget_title, android.util.TypedValue.COMPLEX_UNIT_SP, titleSp * scale)
            views.setTextViewTextSize(R.id.widget_artist, android.util.TypedValue.COMPLEX_UNIT_SP, artistSp * scale)

            // Tombol putar: bulat (lingkaran penuh) atau polos (hanya ikon).
            views.setImageViewResource(R.id.widget_play, if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
            if (cfg.playRound) {
                views.setInt(R.id.widget_play, "setBackgroundResource", if (ink.lightBg) R.drawable.widget_play_bg_dark else R.drawable.widget_play_bg)
                views.setInt(R.id.widget_play, "setColorFilter", if (ink.lightBg) Color.WHITE else Color.parseColor("#FF0B0D12"))
            } else {
                views.setInt(R.id.widget_play, "setBackgroundResource", 0)
                views.setInt(R.id.widget_play, "setColorFilter", ink.main)
            }
            views.setInt(R.id.widget_prev, "setColorFilter", ink.main)
            views.setInt(R.id.widget_next, "setColorFilter", ink.main)
            views.setImageViewResource(R.id.widget_like, if (liked) R.drawable.ic_widget_heart_on else R.drawable.ic_heart_outline)
            views.setInt(R.id.widget_like, "setColorFilter", if (liked) 0 else ink.main)

            // Api streak: abu (belum mendengarkan hari ini), merah menyala, biru menyala (30 hari ke atas).
            val streak = StreakManager.snapshot(context)
            val (flameRes, flameInk) = when (streak.state) {
                FlameState.BLUE -> R.drawable.ic_flame_blue to Color.parseColor("#FF6FC3FF")
                FlameState.RED -> R.drawable.ic_flame_red to Color.parseColor("#FFFF7A59")
                else -> R.drawable.ic_flame_gray to (if (ink.lightBg) Color.parseColor("#FF6B7280") else Color.parseColor("#FFB9BFCA"))
            }
            views.setImageViewResource(R.id.widget_streak_icon, flameRes)
            views.setTextViewText(R.id.widget_streak_text, streak.count.toString())
            views.setTextColor(R.id.widget_streak_text, flameInk)

            // Tampil / sembunyi sesuai pengaturan.
            views.setViewVisibility(R.id.widget_streak_box, if (cfg.showStreak) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_like, if (cfg.showLike) View.VISIBLE else View.GONE)
            val pn = if (cfg.showPrevNext) View.VISIBLE else View.GONE
            views.setViewVisibility(R.id.widget_prev, pn)
            views.setViewVisibility(R.id.widget_next, pn)
            views.setViewVisibility(R.id.widget_artwork, if (cfg.showArt) View.VISIBLE else View.GONE)

            val artSidePx = (when (kind) { KIND_LARGE -> 98; KIND_SQUARE -> 58; else -> 50 } * d).toInt()
            if (cfg.showArt) {
                val radius = when (cfg.artShape) {
                    WidgetConfig.SHAPE_CIRCLE -> artSidePx / 2f
                    WidgetConfig.SHAPE_SQUARE -> artSidePx * 0.06f
                    else -> artSidePx * 0.22f
                }
                setArt(views, art, artSidePx, radius)
            }

            if (kind != KIND_COMPACT) {
                views.setViewVisibility(R.id.widget_progress_row, if (cfg.showProgress) View.VISIBLE else View.GONE)
                val tv = if (cfg.showTime) View.VISIBLE else View.GONE
                views.setViewVisibility(R.id.widget_time_cur, tv)
                views.setViewVisibility(R.id.widget_time_total, tv)
                views.setTextColor(R.id.widget_time_cur, ink.main)
                views.setTextColor(R.id.widget_time_total, ink.main)
                views.setTextViewText(R.id.widget_time_cur, fmt(pos))
                views.setTextViewText(R.id.widget_time_total, fmt(dur))
                val barW = if (kind == KIND_LARGE) wDp - 28 - (if (cfg.showArt) 98 + 14 else 0) - (if (cfg.showTime) 80 else 0)
                else wDp - 24 - (if (cfg.showTime) 80 else 0)
                views.setImageViewBitmap(R.id.widget_progress, progressBitmap(context, barW, if (dur > 0) pos.toFloat() / dur else 0f, ink))
            }

            views.setImageViewBitmap(R.id.widget_backdrop, backdrop(context, art, cfg, wDp, hDp))

            if (!preview) {
                views.setOnClickPendingIntent(R.id.widget_like, broadcast(context, ACTION_LIKE, 5))
                views.setOnClickPendingIntent(R.id.widget_prev, broadcast(context, ACTION_PREV, 1))
                views.setOnClickPendingIntent(R.id.widget_next, broadcast(context, ACTION_NEXT, 3))
                // Jeda lewat broadcast (proses pemutar hidup). Putar lewat activity tembus pandang supaya selalu bisa jalan.
                views.setOnClickPendingIntent(
                    R.id.widget_play,
                    if (playing) broadcast(context, ACTION_PAUSE, 2) else playActivity(context)
                )
                val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
                if (launch != null) {
                    val open = PendingIntent.getActivity(
                        context, 4, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                    views.setOnClickPendingIntent(R.id.widget_root, open)
                }
            }
            return views
        }

        private fun setArt(views: RemoteViews, art: Bitmap?, sidePx: Int, radiusPx: Float) {
            if (art != null) views.setImageViewBitmap(R.id.widget_artwork, roundedArt(art, sidePx.coerceIn(48, 480), radiusPx))
            else views.setImageViewResource(R.id.widget_artwork, R.mipmap.ic_launcher)
        }

        private fun broadcast(context: Context, action: String, code: Int): PendingIntent {
            val intent = Intent(context, NexrifyWidgetProvider::class.java).setAction(action)
            return PendingIntent.getBroadcast(
                context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        private fun playActivity(context: Context): PendingIntent {
            val intent = Intent(context, WidgetActionActivity::class.java)
                .setAction(WidgetActionActivity.ACTION_PLAY)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            return PendingIntent.getActivity(
                context, 6, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        /** Pemutar sudah mati: buka aplikasi dan lanjutkan lagu terakhir. */
        internal fun openAppToPlay(context: Context) {
            PlaybackBridge.widgetPlay.value = true
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { context.startActivity(launch) } catch (_: Throwable) {}
        }
    }
}

/** Widget kotak 2x2. */
class NexrifyWidgetSquareProvider : NexrifyWidgetProvider() {
    override val kind: Int get() = KIND_SQUARE
}

/** Widget besar 4x2. */
class NexrifyWidgetLargeProvider : NexrifyWidgetProvider() {
    override val kind: Int get() = KIND_LARGE
}
