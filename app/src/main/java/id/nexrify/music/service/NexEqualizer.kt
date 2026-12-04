package id.nexrify.music.service

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Ekualiser + bass boost sungguhan yang dipasang pada sesi audio ExoPlayer (android.media.audiofx).
 * Pengaturan disimpan di SharedPreferences dan dipasang lagi otomatis tiap sesi audio berubah / layanan dibuat ulang.
 * Bila perangkat tidak mendukung, state.available = false dan semua fungsi diam-diam tidak berefek.
 */
object NexEqualizer {
    private const val TAG = "NexEqualizer"
    private const val PREFS = "nex_equalizer"

    data class Band(val centerHz: Int, val level: Int)

    data class State(
        val available: Boolean = false,
        val enabled: Boolean = false,
        val bands: List<Band> = emptyList(),
        /** Rentang level per band, satuan milibel (1 dB = 100). */
        val minLevel: Int = -1500,
        val maxLevel: Int = 1500,
        val presets: List<String> = emptyList(),
        /** Indeks preset aktif; -1 = kustom. */
        val preset: Int = -1,
        val bassSupported: Boolean = false,
        /** Kekuatan bass 0..1000. */
        val bass: Int = 0
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var eq: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var appContext: Context? = null

    private fun prefs() = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Dipanggil layanan pemutar saat sesi audio tersedia / berganti. */
    @Synchronized
    fun attach(context: Context, sessionId: Int) {
        appContext = context.applicationContext
        releaseEffects()
        if (sessionId == 0 || sessionId == -1) {
            _state.value = State()
            return
        }
        try {
            val p = prefs()
            val e = Equalizer(0, sessionId)
            val bands = e.numberOfBands.toInt()
            val range = e.bandLevelRange
            val presets = (0 until e.numberOfPresets.toInt()).map { e.getPresetName(it.toShort()) }
            val savedLevels = p?.getString("levels", null)?.split(",")?.mapNotNull { it.toIntOrNull() }
            var preset = p?.getInt("preset", -1) ?: -1
            if (savedLevels != null && savedLevels.size == bands) {
                savedLevels.forEachIndexed { i, l ->
                    e.setBandLevel(i.toShort(), l.coerceIn(range[0].toInt(), range[1].toInt()).toShort())
                }
            } else if (preset in presets.indices) {
                e.usePreset(preset.toShort())
            } else {
                preset = -1
            }
            val enabled = p?.getBoolean("enabled", false) ?: false
            e.enabled = enabled
            eq = e

            var bassSupported = false
            var bass = 0
            runCatching {
                val b = BassBoost(0, sessionId)
                if (b.strengthSupported) {
                    bassSupported = true
                    bass = (p?.getInt("bass", 0) ?: 0).coerceIn(0, 1000)
                    b.setStrength(bass.toShort())
                    b.enabled = enabled && bass > 0
                    bassBoost = b
                } else {
                    b.release()
                }
            }

            _state.value = State(
                available = true,
                enabled = enabled,
                bands = readBands(e),
                minLevel = range[0].toInt(),
                maxLevel = range[1].toInt(),
                presets = presets,
                preset = preset,
                bassSupported = bassSupported,
                bass = bass
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Ekualiser tidak tersedia: ${t.message}")
            releaseEffects()
            _state.value = State()
        }
    }

    @Synchronized
    fun release() {
        releaseEffects()
        _state.value = State()
    }

    private fun releaseEffects() {
        runCatching { eq?.release() }
        runCatching { bassBoost?.release() }
        eq = null
        bassBoost = null
    }

    private fun readBands(e: Equalizer): List<Band> =
        (0 until e.numberOfBands.toInt()).map { i ->
            Band(e.getCenterFreq(i.toShort()) / 1000, e.getBandLevel(i.toShort()).toInt())
        }

    private fun save() {
        val s = _state.value
        prefs()?.edit()
            ?.putBoolean("enabled", s.enabled)
            ?.putInt("preset", s.preset)
            ?.putString("levels", s.bands.joinToString(",") { it.level.toString() })
            ?.putInt("bass", s.bass)
            ?.apply()
    }

    @Synchronized
    fun setEnabled(on: Boolean) {
        val e = eq ?: return
        runCatching {
            e.enabled = on
            bassBoost?.enabled = on && _state.value.bass > 0
        }
        _state.value = _state.value.copy(enabled = on)
        save()
    }

    /** Pilih preset bawaan perangkat (otomatis menyalakan ekualiser). */
    @Synchronized
    fun setPreset(index: Int) {
        val e = eq ?: return
        if (index !in _state.value.presets.indices) return
        runCatching {
            e.usePreset(index.toShort())
            e.enabled = true
        }
        _state.value = _state.value.copy(enabled = true, preset = index, bands = readBands(e))
        save()
    }

    /** Ubah satu band (milibel). Preset berubah menjadi kustom. */
    @Synchronized
    fun setBand(index: Int, level: Int) {
        val e = eq ?: return
        val s = _state.value
        if (index !in s.bands.indices) return
        val clamped = level.coerceIn(s.minLevel, s.maxLevel)
        runCatching { e.setBandLevel(index.toShort(), clamped.toShort()) }
        val newBands = s.bands.toMutableList().also { it[index] = it[index].copy(level = clamped) }
        _state.value = s.copy(bands = newBands, preset = -1)
        save()
    }

    @Synchronized
    fun setBass(strength: Int) {
        val b = bassBoost ?: return
        val v = strength.coerceIn(0, 1000)
        runCatching {
            b.setStrength(v.toShort())
            b.enabled = _state.value.enabled && v > 0
        }
        _state.value = _state.value.copy(bass = v)
        save()
    }

    /** Semua band kembali ke 0 dB dan bass 0. */
    @Synchronized
    fun reset() {
        val e = eq ?: return
        val s = _state.value
        runCatching { for (i in s.bands.indices) e.setBandLevel(i.toShort(), 0) }
        runCatching { bassBoost?.let { it.setStrength(0); it.enabled = false } }
        _state.value = s.copy(bands = s.bands.map { it.copy(level = 0) }, preset = -1, bass = 0)
        save()
    }
}
