package id.nexrify.music.capsule

import id.nexrify.music.i18n.currentStrings

import android.widget.Toast

import android.os.SystemClock

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import id.nexrify.music.MainActivity
import id.nexrify.music.R
import id.nexrify.music.data.settings.SettingsManager
import id.nexrify.music.data.settings.ThemeStyle
import id.nexrify.music.service.PlaybackBridge
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.min

/**
 * Panel musik berbentuk kapsul di atas layar (mirip kapsul musik di HP Android modern).
 *
 *  - Ketuk 1x      : buka aplikasi Nexrify
 *  - Tekan lama    : buka panel penuh (judul, artis, seekbar, prev / play / next)
 *  - Geser ke atas, ketuk di luar panel, atau diam beberapa detik : balik jadi kapsul
 *
 * Kapsul ini digambar sendiri oleh Nexrify memakai izin "tampil di atas aplikasi lain" (TYPE_APPLICATION_OVERLAY),
 * jadi jalan di Android 8.0 ke atas, tidak bergantung pada fitur bawaan merek HP tertentu.
 * Hanya muncul saat lagu diputar dan Nexrify sedang tidak dibuka.
 */
class MusicCapsuleController(
    private val context: Context,
    private val player: Player
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private val artworkExecutor = Executors.newSingleThreadExecutor()
    private val density = context.resources.displayMetrics.density

    private var root: FrameLayout? = null
    private var params: WindowManager.LayoutParams? = null
    /** Jendela kapsul berbentuk Dialog overlay: blur latarnya terbatas pada area jendela (bukan seluruh layar). */
    private var dialog: android.app.Dialog? = null
    private var cornerTop = 0f
    private var cornerBottom = 0f
    private var expanded = false
    private var attached = false
    private var destroyed = false
    private var pausedSince = 0L
    private val liveViews = mutableListOf<View>()
    private var attachedAt = 0L
    private lateinit var lockButton: ImageView
    private lateinit var lockBadge: ImageView

    // Views
    private lateinit var background: GradientDrawable
    private lateinit var content: LinearLayout
    private lateinit var artView: ImageView
    private lateinit var waveform: WaveformView
    private lateinit var titleView: TextView
    private lateinit var artistView: TextView
    private lateinit var expandedGroup: LinearLayout
    private lateinit var seekBar: SeekBar
    private lateinit var elapsedView: TextView
    private lateinit var totalView: TextView
    private lateinit var playPauseView: ImageView
    private lateinit var heartView: ImageView
    private lateinit var headerRow: LinearLayout
    private lateinit var textColumn: LinearLayout
    /** Baris lirik di kapsul kecil (tengah) dan di panel penuh (di atas seekbar). */
    private lateinit var lyricCollapsed: TextView
    private lateinit var lyricExpanded: TextView
    private var lyricText: String = ""
    private lateinit var lyricToggle: ImageView
    private var lyricScroller: android.animation.ValueAnimator? = null

    private var draggingSeek = false

    // Posisi kapsul yang digeser pengguna (offset dari posisi bawaan, disimpan supaya tidak balik lagi).
    private val posPrefs = context.getSharedPreferences("nexrify_capsule_pos", Context.MODE_PRIVATE)
    private var savedX = posPrefs.getInt("x", 0)
    private var savedY = posPrefs.getInt("y", Int.MIN_VALUE)
    private var dragging = false
    @Volatile private var artworkKey: String? = null
    private var lastBitmap: Bitmap? = null
    private var placeholderShown = false
    private var loadingKey: String? = null
    private var failedKey: String? = null
    private var failedAt = 0L
    private var lastTitle: String? = null
    private var lastArtist: String? = null
    private val artworkCache = android.util.LruCache<String, Bitmap>(12)

    private val regular: Typeface? = ResourcesCompat.getFont(context, R.font.outfit_regular)
    private val semibold: Typeface? = ResourcesCompat.getFont(context, R.font.outfit_semibold)

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) pausedSince = System.currentTimeMillis()
            refresh()
        }
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = refresh()
        override fun onPlaybackStateChanged(playbackState: Int) = refresh()
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = refresh()
        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) = refresh()
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (destroyed) return
            if (!attached) return
            val view = root
            // Tampilan baru belum menempel ke window selama beberapa frame pertama. Itu normal, jangan dianggap hilang.
            // Baru dianggap hilang kalau sudah lewat batas waktu.
            if (view != null && !view.isAttachedToWindow &&
                SystemClock.uptimeMillis() - attachedAt > STALE_AFTER_MS
            ) {
                refresh()
                return
            }
            updateHeart()
            updateProgress()
            updateLyrics()
            // Musik dijeda atau mati: biarkan refresh menjadwalkan penyembunyian kapsul.
            if (!player.isPlaying && !player.playWhenReady && !expanded && !PlaybackBridge.isLoading.value) {
                refresh()
            }
            handler.postDelayed(this, 250L)
        }
    }

    private val autoCollapse = Runnable { setExpanded(false) }

    // ---------------------------------------------------------------- public

    fun start() {
        player.addListener(playerListener)
        AppVisibility.setListener { handler.post { refresh() } }
        SettingsManager.getInstance().setCapsuleChangeListener { handler.post { refresh() } }
        refresh()
    }

    fun destroy() {
        destroyed = true
        player.removeListener(playerListener)
        AppVisibility.setListener(null)
        SettingsManager.getInstance().setCapsuleChangeListener(null)
        handler.removeCallbacksAndMessages(null)
        detach()
        artworkExecutor.shutdownNow()
    }

    /** Dipanggil ulang kapan pun kondisi berubah (lagu, status putar, aplikasi tampil/tidak, izin, pengaturan). */
    fun refresh() {
        if (destroyed) return
        // Kalau tampilan benar benar dilepas sistem, buang semua sisa tampilan lalu pasang ulang.
        // Sisa tampilan yang tidak dibuang inilah yang dulu membuat kapsul nyangkut dan tidak bisa hilang.
        val current = root
        if (attached && current != null && !current.isAttachedToWindow &&
            SystemClock.uptimeMillis() - attachedAt > STALE_AFTER_MS
        ) {
            removeAllViews()
            root = null
            params = null
            attached = false
            expanded = false
        }
        if (shouldShow()) {
            handler.removeCallbacks(hideRunnable)
            hidePending = false
            attach()
            bind()
        } else if (mustHideNow()) {
            handler.removeCallbacks(hideRunnable)
            hidePending = false
            detach()
        } else if (attached && !hidePending) {
            // Kondisi sementara (misalnya pergantian lagu): tunggu sebentar sebelum menyembunyikan kapsul.
            hidePending = true
            handler.postDelayed(hideRunnable, HIDE_GRACE_MS)
        }
    }

    private var hidePending = false

    private val hideRunnable = Runnable {
        hidePending = false
        if (!destroyed && !shouldShow()) detach()
    }

    // ---------------------------------------------------------------- visibility rules

    /** Alasan yang pasti, bukan sementara: pengaturan mati, izin dicabut, atau Nexrify sedang dibuka. */
    private fun mustHideNow(): Boolean =
        !SettingsManager.getInstance().isCapsuleEnabled() || !canDrawOverlays(context) || AppVisibility.inForeground

    private fun hasSession(): Boolean =
        player.mediaItemCount > 0 || !player.mediaMetadata.title.isNullOrBlank() || lastTitle != null

    /**
     * Kapsul hanya ada selama musik benar benar diputar atau sedang disiapkan (ganti lagu).
     * Begitu musik dijeda atau dimatikan, kapsul menghilang otomatis. Panel penuh yang sedang dibuka
     * tetap tampil sampai menutup sendiri supaya musik bisa dilanjutkan dari situ.
     */
    private fun shouldShow(): Boolean {
        if (mustHideNow()) return false
        if (player.isPlaying || player.playWhenReady) return true
        if (PlaybackBridge.isLoading.value) return true
        return expanded
    }

    // ---------------------------------------------------------------- window

    private fun attach() {
        if (attached) return
        val view = buildView()
        val lp = WindowManager.LayoutParams(
            collapsedWidth(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = savedX
            y = collapsedY()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            title = "NexrifyCapsule"
        }
        try {
            val host = createBlurHost(view, lp)
            if (host != null) dialog = host else windowManager.addView(view, lp)
            liveViews.add(view)
            attachedAt = SystemClock.uptimeMillis()
            root = view
            params = lp
            attached = true
            expanded = false
            applyCapsuleMaterial()
            // View baru selalu kosong. Pasang lagi sampul terakhir, kalau tidak sampul hilang tiap kapsul
            // muncul ulang (misalnya setelah keluar dari aplikasi) karena key sampulnya tidak berubah.
            placeholderShown = false
            // View baru: lirik harus dipasang ulang. Tanpa ini teks lirik dianggap "masih sama" dan kapsul kosong
            // sampai baris berikutnya (penyebab lirik ilang-ilang tiap kapsul muncul lagi).
            lyricText = ""
            lyricEmptySince = 0L
            lyricGen++
            val cached = lastBitmap
            if (cached != null) artView.setImageBitmap(cached) else showPlaceholder()
            updateLock()
            view.alpha = 0f
            view.translationY = -dp(16).toFloat()
            view.animate().alpha(1f).translationY(0f).setDuration(220L).start()
            handler.removeCallbacks(ticker)
            handler.post(ticker)
        } catch (_: Exception) {
            // Izin dicabut atau window ditolak sistem: diam saja, coba lagi di refresh berikutnya.
            try { dialog?.dismiss() } catch (_: Exception) {}
            dialog = null
            root = null
            params = null
            attached = false
        }
    }

    private fun detach() {
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(autoCollapse)
        removeAllViews()
        root = null
        params = null
        attached = false
        expanded = false
    }

    /** Buang semua tampilan kapsul yang pernah dipasang, bukan hanya yang terakhir. */
    private fun removeAllViews() {
        lyricScroller?.cancel()
        lyricScroller = null
        dialog?.let { d -> try { d.dismiss() } catch (_: Exception) {} }
        dialog = null
        val toRemove = liveViews.toList()
        liveViews.clear()
        toRemove.forEach { v ->
            try {
                v.animate().cancel()
                windowManager.removeViewImmediate(v)
            } catch (_: Exception) {
            }
        }
        root?.let { r ->
            if (r !in toRemove) {
                try {
                    windowManager.removeViewImmediate(r)
                } catch (_: Exception) {
                }
            }
        }
    }

    // ---------------------------------------------------------------- view construction

    private fun buildView(): FrameLayout {
        val container = FrameLayout(context)

        background = GradientDrawable().apply {
            setColor(Color.BLACK)
        }
        setCorners(top = dp(COLLAPSED_HEIGHT_DP / 2).toFloat(), bottom = dp(COLLAPSED_HEIGHT_DP / 2).toFloat())
        container.background = background
        container.elevation = dp(6).toFloat()
        applyCapsuleMaterial()

        content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }
        container.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Baris atas: sampul, teks, gelombang
        headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        artView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0xFF1E1E1E.toInt())
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(if (expanded) 12 else 9).toFloat())
                }
            }
            clipToOutline = true
        }
        headerRow.addView(artView, LinearLayout.LayoutParams(dp(COLLAPSED_ART_DP), dp(COLLAPSED_ART_DP)))

        textColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        titleView = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = semibold
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            isSingleLine = true
        }
        artistView = TextView(context).apply {
            setTextColor(0xFFA1A1AA.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = regular
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            isSingleLine = true
        }
        textColumn.addView(titleView)
        textColumn.addView(artistView)
        headerRow.addView(textColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(12)
            marginEnd = dp(8)
        })

        // Lirik di tengah kapsul kecil: ukuran teks menyesuaikan lebar supaya satu baris muat.
        lyricCollapsed = TextView(context).apply {
            setTextColor(0xE6FFFFFF.toInt())
            typeface = semibold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            isSingleLine = true
            ellipsize = null
            setHorizontallyScrolling(true)
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        headerRow.addView(lyricCollapsed, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(10)
            marginEnd = dp(8)
        })

        // Spacer fleksibel supaya gelombang selalu di kanan saat kapsul.
        val spacer = View(context)
        headerRow.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))
        lockBadge = ImageView(context).apply {
            setImageResource(R.drawable.ic_lock_closed)
            setColorFilter(0xB3FFFFFF.toInt())
            visibility = View.GONE
        }
        headerRow.addView(lockBadge, LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(8) })
        waveform = WaveformView(context)
        headerRow.addView(waveform, LinearLayout.LayoutParams(dp(26), dp(18)).apply { marginEnd = dp(9) })
        content.addView(headerRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        this.spacer = spacer

        // Bagian panel penuh
        expandedGroup = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(11), dp(10), dp(11), dp(8))
        }
        seekBar = SeekBar(context).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0xFF3F3F46.toInt())
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            setPadding(dp(8), 0, dp(8), 0)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val dur = player.duration
                        if (dur > 0 && dur != C.TIME_UNSET) {
                            elapsedView.text = formatTime(dur * progress / 1000L)
                        }
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar) {
                    draggingSeek = true
                    handler.removeCallbacks(autoCollapse)
                }
                override fun onStopTrackingTouch(sb: SeekBar) {
                    draggingSeek = false
                    val dur = player.duration
                    if (dur > 0 && dur != C.TIME_UNSET) player.seekTo(dur * sb.progress / 1000L)
                    scheduleAutoCollapse()
                }
            })
        }
        lyricExpanded = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = semibold
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        expandedGroup.addView(lyricExpanded, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(8); marginEnd = dp(8); bottomMargin = dp(4)
        })
        expandedGroup.addView(seekBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28)))

        val timeRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        elapsedView = timeLabel("0:00")
        totalView = timeLabel("--:--")
        timeRow.addView(elapsedView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        timeRow.addView(totalView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        expandedGroup.addView(timeRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(8); marginEnd = dp(8)
        })

        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        heartView = controlButton(R.drawable.ic_heart_outline) {
            PlaybackBridge.onToggleFavorite?.invoke()
            handler.postDelayed({ updateHeart() }, 150L)
            scheduleAutoCollapse()
        }
        lockButton = controlButton(R.drawable.ic_lock_open) {
            val settings = SettingsManager.getInstance()
            val nowLocked = !settings.isCapsuleLocked()
            settings.setCapsuleLocked(nowLocked)
            updateLock()
            val strings = currentStrings()
            Toast.makeText(context, if (nowLocked) strings.capsuleLockedOn else strings.capsuleLockedOff, Toast.LENGTH_SHORT).show()
            scheduleAutoCollapse()
        }
        val hideButton = controlButton(R.drawable.ic_capsule_off) {
            // Sembunyikan kapsul walau lagu masih diputar. Nyalakan lagi lewat tombol kapsul di kontrol media atau Pengaturan.
            Toast.makeText(context, currentStrings().capsuleHiddenToast, Toast.LENGTH_LONG).show()
            SettingsManager.getInstance().setCapsuleEnabled(false)
        }
        val prev = controlButton(R.drawable.ic_nexrify_rewind) { player.seekToPrevious(); scheduleAutoCollapse() }
        playPauseView = controlButton(R.drawable.ic_nexrify_pause) {
            if (player.isPlaying) player.pause() else player.play()
            scheduleAutoCollapse()
        }
        val next = controlButton(R.drawable.ic_nexrify_fast_forward) { player.seekToNext(); scheduleAutoCollapse() }
        controls.addView(heartView, LinearLayout.LayoutParams(dp(44), dp(48)))
        controls.addView(lockButton, LinearLayout.LayoutParams(dp(44), dp(48)))
        controls.addView(prev, LinearLayout.LayoutParams(dp(56), dp(48)))
        controls.addView(playPauseView, LinearLayout.LayoutParams(dp(64), dp(48)))
        controls.addView(next, LinearLayout.LayoutParams(dp(56), dp(48)))
        // Tombol lirik juga berfungsi sebagai penyeimbang kanan supaya tombol putar tetap di tengah.
        lyricToggle = controlButton(R.drawable.ic_capsule_lyrics) {
            val settings = SettingsManager.getInstance()
            val on = !settings.isCapsuleLyrics()
            settings.setCapsuleLyrics(on)
            updateLyricToggle()
            updateLyrics()
            val strings = currentStrings()
            Toast.makeText(context, if (on) strings.capsuleLyricsOn else strings.capsuleLyricsOff, Toast.LENGTH_SHORT).show()
            scheduleAutoCollapse()
        }
        controls.addView(lyricToggle, LinearLayout.LayoutParams(dp(44), dp(48)))
        controls.addView(hideButton, LinearLayout.LayoutParams(dp(44), dp(48)))
        expandedGroup.addView(controls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        content.addView(expandedGroup, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Gestur
        val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                // Panel terbuka: satu ketukan di area kosong langsung menutupnya (tidak membuka aplikasi / tidak terhalang kunci).
                if (expanded) {
                    setExpanded(false)
                    return true
                }
                if (SettingsManager.getInstance().isCapsuleLocked()) {
                    // Terkunci: ketukan tidak membuka aplikasi (misalnya tidak sengaja kepencet saat main game).
                    Toast.makeText(context, currentStrings().capsuleLockedTap, Toast.LENGTH_SHORT).show()
                } else {
                    openApp()
                }
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                container.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                if (!expanded) setExpanded(true)
            }

            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (e1 != null && expanded && e1.y - e2.y > dp(24) && abs(vy) > abs(vx)) {
                    setExpanded(false)
                    return true
                }
                return false
            }
        })
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
        container.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_OUTSIDE -> {
                    if (expanded) setExpanded(false)
                    return@setOnTouchListener false
                }
                MotionEvent.ACTION_DOWN -> {
                    val lp = params
                    downRawX = event.rawX; downRawY = event.rawY
                    startX = lp?.x ?: 0; startY = lp?.y ?: 0
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val lp = params
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && lp != null && (abs(dx) > slop || abs(dy) > slop)) {
                        dragging = true
                        // Batalkan tap / tekan lama yang sedang berjalan, ini geseran.
                        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                        detector.onTouchEvent(cancel)
                        cancel.recycle()
                        handler.removeCallbacks(autoCollapse)
                    }
                    if (dragging && lp != null) {
                        moveTo(lp, startX + dx.toInt(), startY + dy.toInt())
                        return@setOnTouchListener true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        dragging = false
                        if (!expanded) {
                            params?.let { savedX = it.x; savedY = it.y }
                            posPrefs.edit().putInt("x", savedX).putInt("y", savedY).apply()
                        } else {
                            scheduleAutoCollapse()
                        }
                        return@setOnTouchListener true
                    }
                }
            }
            detector.onTouchEvent(event)
        }
        container.isClickable = true
        return container
    }

    private var spacer: View? = null

    private fun timeLabel(text: String) = TextView(context).apply {
        this.text = text
        setTextColor(0xFFA1A1AA.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        typeface = regular
    }

    private fun controlButton(iconRes: Int, onClick: () -> Unit) = ImageView(context).apply {
        setImageResource(iconRes)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        setColorFilter(Color.WHITE)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        isClickable = true
        isFocusable = false
        setOnClickListener { onClick() }
    }

    // ---------------------------------------------------------------- state binding

    private fun bind() {
        val view = root ?: return
        val md = player.mediaMetadata
        val itemMd = player.currentMediaItem?.mediaMetadata

        // Simpan judul dan artis terakhir: saat pergantian lagu metadata bisa kosong sesaat.
        val title = md.title?.toString()?.takeIf { it.isNotBlank() }
            ?: itemMd?.title?.toString()?.takeIf { it.isNotBlank() }
        val artist = md.artist?.toString()?.takeIf { it.isNotBlank() }
            ?: itemMd?.artist?.toString()?.takeIf { it.isNotBlank() }
        if (title != null) {
            lastTitle = title
            lastArtist = artist.orEmpty()
        }
        titleView.text = lastTitle ?: "Nexrify"
        artistView.text = lastArtist.orEmpty()

        waveform.setActive(player.isPlaying || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING))
        playPauseView.setImageResource(
            if (player.isPlaying || player.playWhenReady) R.drawable.ic_nexrify_pause else R.drawable.ic_nexrify_play
        )
        bindArtwork(md, itemMd)
        updateHeart()
        updateLock()
        updateLyricToggle()
        updateProgress()
        updateLyrics()
        view.requestLayout()
    }

    /**
     * Sampul tidak boleh hilang: gambar lama dipertahankan sampai gambar baru benar benar siap,
     * hasil unduhan disimpan di cache memori, unduhan gagal dicoba ulang, dan ada placeholder kalau memang belum ada.
     */
    private fun bindArtwork(md: MediaMetadata, itemMd: MediaMetadata?) {
        val data = md.artworkData ?: itemMd?.artworkData
        val url = (md.artworkUri ?: itemMd?.artworkUri)?.toString().orEmpty()

        if (data != null) {
            val key = "bytes:${data.size}:${data.contentHashCode()}"
            if (key == artworkKey) return
            artworkKey = key
            decodeSampled(data)?.let { showArtwork(it) }
            return
        }
        if (url.isBlank()) {
            // Metadata belum lengkap (biasanya sesaat saat ganti lagu): biarkan sampul sebelumnya tetap tampil.
            if (lastBitmap == null) showPlaceholder()
            return
        }
        if (url == artworkKey && lastBitmap != null) return

        artworkCache.get(url)?.let {
            artworkKey = url
            showArtwork(it)
            return
        }
        val now = System.currentTimeMillis()
        if (url == failedKey && now - failedAt < RETRY_BACKOFF_MS) {
            if (lastBitmap == null) showPlaceholder()
            return
        }
        if (url == loadingKey) return
        loadingKey = url
        if (lastBitmap == null) showPlaceholder()

        artworkExecutor.execute {
            var bitmap: Bitmap? = null
            var attempt = 0
            while (bitmap == null && attempt < 3 && !destroyed) {
                var conn: HttpURLConnection? = null
                try {
                    if (url.startsWith("file:") || url.startsWith("/")) {
                        // Sampul lagu offline tersimpan di file lokal.
                        val path = android.net.Uri.parse(url).path ?: url
                        bitmap = decodeSampled(java.io.File(path).readBytes())
                    } else {
                        conn = (URL(url).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 8_000
                            readTimeout = 8_000
                            instanceFollowRedirects = true
                        }
                        val bytes = conn.inputStream.use { it.readBytes() }
                        bitmap = decodeSampled(bytes)
                    }
                } catch (_: Exception) {
                } finally {
                    conn?.disconnect()
                }
                if (bitmap == null) {
                    attempt++
                    try {
                        Thread.sleep(700L * attempt)
                    } catch (_: InterruptedException) {
                        return@execute
                    }
                }
            }
            handler.post {
                if (destroyed) return@post
                loadingKey = null
                if (bitmap != null) {
                    artworkCache.put(url, bitmap)
                    // Hanya tampilkan kalau masih lagu yang sama; kalau sudah ganti, bind berikutnya yang memuat.
                    val currentUrl = (player.mediaMetadata.artworkUri ?: player.currentMediaItem?.mediaMetadata?.artworkUri)?.toString().orEmpty()
                    if (currentUrl == url || currentUrl.isBlank()) {
                        artworkKey = url
                        showArtwork(bitmap)
                    }
                } else {
                    failedKey = url
                    failedAt = System.currentTimeMillis()
                }
            }
        }
    }

    private fun showArtwork(bitmap: Bitmap) {
        lastBitmap = bitmap
        if (placeholderShown) {
            artView.clearColorFilter()
            artView.scaleType = ImageView.ScaleType.CENTER_CROP
            placeholderShown = false
        }
        artView.setImageBitmap(bitmap)
    }

    private fun showPlaceholder() {
        artView.setImageResource(R.drawable.ic_notification)
        artView.setColorFilter(0xFF8A8A92.toInt())
        artView.scaleType = ImageView.ScaleType.CENTER_INSIDE
        placeholderShown = true
    }

    private fun decodeSampled(bytes: ByteArray): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxSide / sample > 384) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun updateLock() {
        if (!attached) return
        val locked = SettingsManager.getInstance().isCapsuleLocked()
        lockButton.setImageResource(if (locked) R.drawable.ic_lock_closed else R.drawable.ic_lock_open)
        lockBadge.visibility = if (locked && !expanded) View.VISIBLE else View.GONE
    }

    private fun updateHeart() {
        if (!attached) return
        heartView.setImageResource(
            if (PlaybackBridge.isFavorite.value) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline
        )
    }

    // ---------------------------------------------------------------- lirik

    /** Penanda lagu untuk lirik yang sedang tampil, dan kapan lirik terakhir kali "kosong" (untuk masa tenggang). */
    private var lyricTrackKey: String? = null
    private var lyricEmptySince = 0L
    private var lyricGen = 0

    /**
     * Baris lirik yang sedang dinyanyikan (hanya lirik tersinkron milik lagu yang sedang diputar).
     *
     * Lirik sengaja tidak langsung dihapus saat datanya sesaat kosong. Di ViewModel lirik dimuat ulang beberapa kali
     * (dikosongkan, diisi, diterjemahkan, dicari ulang dengan durasi asli) dan jeda antar-baris bisa kosong sebentar;
     * kalau tiap kekosongan langsung dianggap "tidak ada lirik", kapsul berkedip: lirik hilang lalu muncul lagi.
     */
    private fun updateLyrics() {
        if (!attached) return
        val settings = SettingsManager.getInstance()
        val trackKey = player.currentMediaItem?.mediaId
        val trackChanged = trackKey != lyricTrackKey
        lyricTrackKey = trackKey

        val data = PlaybackBridge.lyrics.value
        var text: String? = null
        if (settings.isCapsuleLyrics() && data != null && data.isSynced && data.lines.isNotEmpty() && lyricsMatchCurrentTrack(data)) {
            val idx = data.getCurrentLineIndex(player.currentPosition + LYRIC_LEAD_MS)
            if (idx >= 0) {
                val raw = data.lines[idx].text.trim()
                text = if (raw.isEmpty()) "\u266A" else raw
            }
        }

        if (text != null) {
            lyricEmptySince = 0L
            if (text == lyricText) {
                // Teks sama tetapi tampilannya kosong (view dibuat ulang / animasi terpotong): pasang ulang.
                val v = if (expanded) lyricExpanded else lyricCollapsed
                if (v.visibility != View.VISIBLE || v.text.isNullOrEmpty()) applyLyric(text)
                return
            }
            lyricText = text
            applyLyric(text)
            return
        }

        // Tidak ada baris untuk ditampilkan.
        if (lyricText.isEmpty()) return
        val now = SystemClock.uptimeMillis()
        if (lyricEmptySince == 0L) lyricEmptySince = now
        val immediate = trackChanged || !settings.isCapsuleLyrics()
        if (immediate || now - lyricEmptySince >= LYRIC_EMPTY_GRACE_MS) {
            lyricEmptySince = 0L
            lyricText = ""
            applyLyric("")
        }
    }

    private fun normTitle(t: String): String =
        t.lowercase().replace(Regex("[\\(\\[].*?[\\)\\]]"), " ").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun lyricsMatchCurrentTrack(data: id.nexrify.music.data.lyrics.LyricsData): Boolean {
        val id = player.currentMediaItem?.mediaId
        if (!id.isNullOrEmpty() && id == data.trackId) return true
        val a = normTitle(lastTitle ?: player.mediaMetadata.title?.toString().orEmpty())
        val b = normTitle(data.title)
        if (a.isEmpty() || b.isEmpty()) return false
        return a == b || a.contains(b) || b.contains(a)
    }

    /** Tampilkan baris lirik dengan animasi: baris lama naik memudar, baris baru naik masuk dari bawah. */
    private fun applyLyric(text: String) {
        val active = if (expanded) lyricExpanded else lyricCollapsed
        val other = if (expanded) lyricCollapsed else lyricExpanded
        val gen = ++lyricGen
        lyricScroller?.cancel()
        lyricScroller = null
        lyricCollapsed.scrollTo(0, 0)
        other.animate().cancel()
        other.visibility = View.GONE
        other.text = ""

        val lift = dp(7).toFloat()
        val decel = android.view.animation.DecelerateInterpolator(1.6f)
        active.animate().cancel()
        when {
            text.isEmpty() -> {
                active.animate().alpha(0f).translationY(-lift).setDuration(140L).withEndAction {
                    if (gen == lyricGen && lyricText.isEmpty()) {
                        active.visibility = View.GONE
                        active.text = ""
                        updateLyricSpacer()
                        root?.requestLayout()
                    }
                }.start()
            }
            active.visibility != View.VISIBLE || active.text.isNullOrEmpty() -> {
                active.text = text
                active.visibility = View.VISIBLE
                active.alpha = 0f
                active.translationY = lift
                updateLyricSpacer()
                root?.requestLayout()
                active.animate().alpha(1f).translationY(0f).setDuration(280L).setInterpolator(decel).start()
                startLyricScroll(active)
            }
            else -> {
                active.animate().alpha(0f).translationY(-lift).setDuration(110L).withEndAction {
                    // Dibatalkan oleh pergantian baris yang lebih baru: biarkan animasi baru yang bekerja.
                    if (gen != lyricGen) return@withEndAction
                    active.text = lyricText.ifEmpty { text }
                    active.translationY = lift
                    active.animate().alpha(1f).translationY(0f).setDuration(240L).setInterpolator(decel).start()
                    startLyricScroll(active)
                }.start()
            }
        }
        updateLyricSpacer()
    }

    private fun updateLyricToggle() {
        if (!attached) return
        lyricToggle.alpha = if (SettingsManager.getInstance().isCapsuleLyrics()) 1f else 0.38f
    }

    /**
     * Lirik terlalu panjang untuk kapsul kecil: teks bergulir dari kanan ke kiri (kecepatan tetap) sampai ujung kalimat,
     * jadi seluruh baris terbaca. Lirik yang muat tetap diam di tengah. Panel penuh memakai 2 baris, tidak bergulir.
     */
    private fun startLyricScroll(v: TextView) {
        if (v !== lyricCollapsed) return
        lyricScroller?.cancel()
        lyricScroller = null
        v.scrollTo(0, 0)
        v.postDelayed({
            if (!attached || expanded || v.text.isNullOrEmpty()) return@postDelayed
            val avail = v.width - v.paddingLeft - v.paddingRight
            val textWidth = v.paint.measureText(v.text.toString())
            val overflow = (textWidth - avail).toInt()
            if (avail <= 0 || overflow <= dp(4)) {
                v.gravity = Gravity.CENTER
                return@postDelayed
            }
            v.gravity = Gravity.CENTER_VERTICAL or Gravity.START
            v.scrollTo(0, 0)
            val scrollMs = (overflow * 1000L / dp(46)).coerceIn(900L, 9000L)
            lyricScroller = android.animation.ValueAnimator.ofInt(0, overflow + dp(6)).apply {
                startDelay = 450L
                duration = scrollMs
                interpolator = android.view.animation.LinearInterpolator()
                addUpdateListener { v.scrollTo(it.animatedValue as Int, 0) }
                start()
            }
        }, 90L)
    }

    /** Saat lirik tampil di kapsul kecil, ruang tengah dipakai lirik; kalau tidak, spacer mendorong gelombang ke kanan. */
    private fun updateLyricSpacer() {
        val sp = spacer ?: return
        val lp = sp.layoutParams as? LinearLayout.LayoutParams ?: return
        val lyricShown = !expanded && lyricCollapsed.visibility == View.VISIBLE
        val want = if (lyricShown) 0f else 1f
        if (lp.weight != want) {
            lp.weight = want
            sp.layoutParams = lp
        }
    }

    private fun updateProgress() {
        if (!attached || !expanded || draggingSeek) return
        val dur = player.duration
        val pos = player.currentPosition.coerceAtLeast(0L)
        if (dur > 0 && dur != C.TIME_UNSET) {
            seekBar.isEnabled = true
            seekBar.progress = ((pos * 1000L) / dur).toInt().coerceIn(0, 1000)
            totalView.text = formatTime(dur)
        } else {
            seekBar.isEnabled = false
            seekBar.progress = 0
            totalView.text = "--:--"
        }
        elapsedView.text = formatTime(pos)
    }

    // ---------------------------------------------------------------- expand / collapse

    private fun setExpanded(value: Boolean) {
        val view = root ?: return
        val lp = params ?: return
        if (expanded == value) return
        expanded = value
        applyCapsuleMaterial()
        handler.removeCallbacks(autoCollapse)

        val metrics = context.resources.displayMetrics
        if (value) {
            lp.width = metrics.widthPixels - dp(EXPANDED_SIDE_MARGIN_DP * 2)
            lp.x = 0
            lp.y = 0
            setCorners(top = 0f, bottom = dp(EXPANDED_RADIUS_DP).toFloat())
            content.setPadding(dp(14), statusBarHeight().coerceAtLeast(dp(24)), dp(14), dp(6))
            artView.layoutParams = LinearLayout.LayoutParams(dp(EXPANDED_ART_DP), dp(EXPANDED_ART_DP))
            textColumn.visibility = View.VISIBLE
            spacer?.visibility = View.GONE
            expandedGroup.visibility = View.VISIBLE
            expandedGroup.alpha = 0f
            expandedGroup.translationY = -dp(8).toFloat()
            expandedGroup.animate().alpha(1f).translationY(0f).setDuration(200L).start()
            scheduleAutoCollapse()
        } else {
            lp.width = collapsedWidth()
            lp.x = savedX
            lp.y = collapsedY()
            setCorners(top = dp(COLLAPSED_HEIGHT_DP / 2).toFloat(), bottom = dp(COLLAPSED_HEIGHT_DP / 2).toFloat())
            content.setPadding(dp(5), dp(5), dp(5), dp(5))
            artView.layoutParams = LinearLayout.LayoutParams(dp(COLLAPSED_ART_DP), dp(COLLAPSED_ART_DP))
            textColumn.visibility = View.GONE
            spacer?.visibility = View.VISIBLE
            expandedGroup.visibility = View.GONE
        }
        artView.invalidateOutline()
        lyricText = "" // paksa lirik dipasang ulang di tampilan yang aktif (kecil / panel penuh)
        try {
            applyLayout(view, lp)
        } catch (_: Exception) {
        }
        bind()
        if (!value) refresh()
    }

    private fun scheduleAutoCollapse() {
        handler.removeCallbacks(autoCollapse)
        handler.postDelayed(autoCollapse, AUTO_COLLAPSE_MS)
    }

    // ---------------------------------------------------------------- helpers

    private fun openApp() {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
        }
        if (expanded) setExpanded(false)
    }

    /**
     * Batas atas kapsul kecil: tepat di bawah status bar. Jendela overlay digambar DI BAWAH status bar, jadi kapsul yang
     * ditaruh di y = 0 tertutup status bar dan tidak kelihatan sama sekali (ini penyebab kapsul "tidak muncul").
     */
    private fun minCollapsedY(): Int = statusBarHeight().coerceAtLeast(dp(24))

    private fun collapsedY(): Int {
        val min = minCollapsedY()
        if (savedY == Int.MIN_VALUE) return min + dp(COLLAPSED_TOP_MARGIN_DP)
        return savedY.coerceIn(min, (context.resources.displayMetrics.heightPixels - dp(COLLAPSED_HEIGHT_DP)).coerceAtLeast(min))
    }

    /** Geser jendela, tetap di dalam layar supaya selalu bisa diraih lagi. Panel penuh hanya bisa digeser vertikal. */
    private fun moveTo(lp: WindowManager.LayoutParams, x: Int, y: Int) {
        val view = root ?: return
        val m = context.resources.displayMetrics
        val w = if (lp.width > 0) lp.width else view.width
        val h = view.height.takeIf { it > 0 } ?: dp(COLLAPSED_HEIGHT_DP)
        val maxX = ((m.widthPixels - w) / 2).coerceAtLeast(0)
        lp.x = if (expanded) 0 else x.coerceIn(-maxX, maxX)
        val minY = if (expanded) 0 else minCollapsedY()
        lp.y = y.coerceIn(minY, (m.heightPixels - h).coerceAtLeast(minY))
        try { applyLayout(view, lp) } catch (_: Exception) {}
    }

    private fun collapsedWidth(): Int {
        val screenW = context.resources.displayMetrics.widthPixels
        return min((screenW * 0.62f).toInt(), dp(COLLAPSED_MAX_WIDTH_DP))
    }

    private fun statusBarHeight(): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else 0
    }

    private fun setCorners(top: Float, bottom: Float) {
        cornerTop = top
        cornerBottom = bottom
        background.cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
        dialog?.window?.decorView?.invalidateOutline()
    }

    /** True bila tema Liquid Glass aktif: kapsul memakai material kaca smoky, bukan hitam solid. */
    private fun glassActive(): Boolean = try {
        SettingsManager.getInstance().themeStyle.value == ThemeStyle.LIQUID_GLASS
    } catch (_: Exception) {
        false
    }

    /**
     * Material kapsul. Gaya Normal: hitam solid (tampilan asli). Liquid Glass: permukaan smoky #66141414 dengan
     * border putih tipis #38FFFFFF; blur latar nyata (28dp) lewat blur-behind jendela pada Android 12+.
     * Tanpa dukungan blur, permukaan dibuat lebih pekat supaya teks tetap terbaca.
     */
    private fun applyCapsuleMaterial() {
        val glass = glassActive()
        if (!glass) {
            background.setColor(Color.BLACK)
            background.setStroke(0, Color.TRANSPARENT)
            updateWindowBlur(false)
            return
        }
        // Blur memakai Window.setBackgroundBlurRadius pada jendela Dialog kapsul, jadi hanya area kapsul yang buram.
        // (FLAG_BLUR_BEHIND memburamkan seluruh layar, jangan dipakai.) Tanpa host Dialog / tanpa dukungan blur,
        // latar dibuat lebih pekat supaya teks tetap terbaca.
        val blurOk = dialog != null && windowBlurAvailable()
        // Blur belum tentu tergambar di semua HP, jadi latar dibuat cukup pekat supaya teks tidak tembus dari wallpaper.
        background.setColor(if (blurOk) 0xE8141414.toInt() else 0xF0141414.toInt())
        background.setStroke(dp(1).coerceAtLeast(1), 0x38FFFFFF)
        updateWindowBlur(blurOk)
    }

    private fun windowBlurAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return try {
            windowManager.isCrossWindowBlurEnabled
        } catch (_: Exception) {
            false
        }
    }

    private fun updateWindowBlur(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        try {
            dialog?.window?.setBackgroundBlurRadius(if (enabled) dp(28) else 0)
        } catch (_: Exception) {
        }
    }

    /** Terapkan perubahan posisi/ukuran jendela, baik lewat Dialog maupun WindowManager langsung. */
    private fun applyLayout(view: View, lp: WindowManager.LayoutParams) {
        val d = dialog
        if (d != null) {
            d.window?.attributes = lp
            d.window?.decorView?.invalidateOutline()
        } else {
            windowManager.updateViewLayout(view, lp)
        }
    }

    /**
     * Pasang kapsul di jendela Dialog bertipe overlay supaya bisa memakai Window.setBackgroundBlurRadius,
     * yang memburamkan latar hanya di area jendela kapsul. Mengembalikan null kalau tidak didukung / gagal,
     * lalu pemanggil memakai WindowManager biasa tanpa blur.
     */
    private fun createBlurHost(view: FrameLayout, lp: WindowManager.LayoutParams): android.app.Dialog? {
        if (!USE_CAPSULE_BLUR || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !windowBlurAvailable()) return null
        var d: android.app.Dialog? = null
        return try {
            val themed = android.view.ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
            val dlg = CapsuleDialog(themed) { if (expanded) setExpanded(false) }
            d = dlg
            dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            dlg.setCancelable(false)
            dlg.setCanceledOnTouchOutside(false)
            dlg.setContentView(
                view,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            val w = dlg.window ?: throw IllegalStateException("Dialog tanpa window")
            w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            w.attributes = lp
            val decor = w.decorView
            decor.setPadding(0, 0, 0, 0)
            decor.elevation = 0f
            // Potong blur dan isi mengikuti bentuk kapsul (pil / panel penuh dengan sudut bawah membulat).
            decor.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, outline: android.graphics.Outline) {
                    val t = cornerTop
                    val b = cornerBottom
                    val path = android.graphics.Path()
                    path.addRoundRect(
                        0f, 0f, v.width.toFloat(), v.height.toFloat(),
                        floatArrayOf(t, t, t, t, b, b, b, b),
                        android.graphics.Path.Direction.CW
                    )
                    outline.setPath(path)
                }
            }
            decor.clipToOutline = true
            w.setBackgroundBlurRadius(dp(28))
            dlg.show()
            dlg
        } catch (_: Exception) {
            try { d?.dismiss() } catch (_: Exception) {}
            (view.parent as? ViewGroup)?.removeView(view)
            null
        }
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private fun formatTime(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
    }

    companion object {
        /** Blur latar kapsul lewat jendela Dialog (hanya area kapsul). Matikan untuk kembali ke latar pekat tanpa blur. */
        /** Lirik ditampilkan sedikit lebih awal supaya terasa tepat waktu. */
        private const val LYRIC_LEAD_MS = 150L
        private const val LYRIC_EMPTY_GRACE_MS = 2_500L
        private const val USE_CAPSULE_BLUR = true
        private const val COLLAPSED_HEIGHT_DP = 38
        private const val COLLAPSED_ART_DP = 28
        private const val COLLAPSED_TOP_MARGIN_DP = 6
        private const val COLLAPSED_MAX_WIDTH_DP = 260
        private const val EXPANDED_SIDE_MARGIN_DP = 0
        private const val EXPANDED_RADIUS_DP = 34
        private const val EXPANDED_ART_DP = 58
        private const val AUTO_COLLAPSE_MS = 7_000L
        private const val PAUSED_HIDE_MS = 60_000L
        private const val HIDE_GRACE_MS = 2_000L
        private const val STALE_AFTER_MS = 2_500L
        private const val RETRY_BACKOFF_MS = 8_000L

        fun canDrawOverlays(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
    }
}

/** Dialog overlay tanpa dim; ketukan di luar kapsul dilaporkan supaya panel yang terbuka bisa menutup. */
private class CapsuleDialog(
    context: Context,
    private val onOutside: () -> Unit
) : android.app.Dialog(context) {
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_OUTSIDE) onOutside()
        return false
    }
}
