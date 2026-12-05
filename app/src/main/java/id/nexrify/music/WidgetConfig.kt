package id.nexrify.music

import android.content.Context
import android.graphics.Color

/**
 * Pengaturan tampilan satu widget (disimpan per ID widget), mengikuti halaman "Pengaturan widget".
 */
data class WidgetConfig(
    val style: Int = STYLE_GLASS,
    /** 0 = ambil dari sampul, selain itu warna ARGB. */
    val accent: Int = ACCENT_FROM_ART,
    val shine: Int = 70,
    val thickness: Int = 60,
    val corner: Int = 66,
    val artBlur: Int = 40,
    val artShape: Int = SHAPE_ROUNDED,
    val textSize: Int = TEXT_MEDIUM,
    val playRound: Boolean = true,
    val showArt: Boolean = true,
    val showProgress: Boolean = true,
    val showTime: Boolean = true,
    val showLike: Boolean = true,
    val showPrevNext: Boolean = true,
    val showStreak: Boolean = true
) {
    companion object {
        const val STYLE_GLASS = 0
        const val STYLE_CLEAR = 1
        const val STYLE_DARK = 2
        const val STYLE_LIGHT = 3
        const val STYLE_ART = 4

        const val ACCENT_FROM_ART = 0

        const val SHAPE_ROUNDED = 0
        const val SHAPE_CIRCLE = 1
        const val SHAPE_SQUARE = 2

        const val TEXT_SMALL = 0
        const val TEXT_MEDIUM = 1
        const val TEXT_LARGE = 2

        val ACCENT_PRESETS = intArrayOf(
            Color.parseColor("#FF7C4DFF"), Color.parseColor("#FF2979FF"), Color.parseColor("#FF00BFA5"),
            Color.parseColor("#FF2ECC71"), Color.parseColor("#FFFFB300"), Color.parseColor("#FFFF7043"),
            Color.parseColor("#FFFF4081"), Color.parseColor("#FFE53935")
        )

        private const val PREFS = "nexrify_widget_cfg"

        fun load(context: Context, id: Int): WidgetConfig {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val d = WidgetConfig()
            fun k(n: String) = "w${id}_$n"
            return WidgetConfig(
                style = p.getInt(k("style"), d.style),
                accent = p.getInt(k("accent"), d.accent),
                shine = p.getInt(k("shine"), d.shine),
                thickness = p.getInt(k("thick"), d.thickness),
                corner = p.getInt(k("corner"), d.corner),
                artBlur = p.getInt(k("blur"), d.artBlur),
                artShape = p.getInt(k("shape"), d.artShape),
                textSize = p.getInt(k("text"), d.textSize),
                playRound = p.getBoolean(k("round"), d.playRound),
                showArt = p.getBoolean(k("art"), d.showArt),
                showProgress = p.getBoolean(k("prog"), d.showProgress),
                showTime = p.getBoolean(k("time"), d.showTime),
                showLike = p.getBoolean(k("like"), d.showLike),
                showPrevNext = p.getBoolean(k("pn"), d.showPrevNext),
                showStreak = p.getBoolean(k("streak"), d.showStreak)
            )
        }

        fun save(context: Context, id: Int, c: WidgetConfig) {
            fun k(n: String) = "w${id}_$n"
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(k("style"), c.style).putInt(k("accent"), c.accent)
                .putInt(k("shine"), c.shine).putInt(k("thick"), c.thickness)
                .putInt(k("corner"), c.corner).putInt(k("blur"), c.artBlur)
                .putInt(k("shape"), c.artShape).putInt(k("text"), c.textSize)
                .putBoolean(k("round"), c.playRound).putBoolean(k("art"), c.showArt)
                .putBoolean(k("prog"), c.showProgress).putBoolean(k("time"), c.showTime)
                .putBoolean(k("like"), c.showLike).putBoolean(k("pn"), c.showPrevNext)
                .putBoolean(k("streak"), c.showStreak)
                .apply()
        }

        fun delete(context: Context, ids: IntArray) {
            val e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            val prefix = ids.map { "w${it}_" }
            val all = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.keys
            all.filter { key -> prefix.any { key.startsWith(it) } }.forEach { e.remove(it) }
            e.apply()
        }
    }
}
