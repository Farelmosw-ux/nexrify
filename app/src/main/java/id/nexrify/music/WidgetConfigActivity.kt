package id.nexrify.music

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color as AColor
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.addCallback
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat

/**
 * Halaman "Pengaturan widget": dibuka saat widget baru dipasang dan saat ikon pensil (atur ulang) ditekan.
 * Pengaturan disimpan per widget dan pratinjau langsung memakai RemoteViews yang sama dengan widget asli.
 */
class WidgetConfigActivity : ComponentActivity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)
        widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AColor.TRANSPARENT
        window.navigationBarColor = AColor.TRANSPARENT
        val kind = NexrifyWidgetProvider.kindForWidget(this, widgetId)
        val initial = WidgetConfig.load(this, widgetId)
        onBackPressedDispatcher.addCallback(this) { done() }
        setContent {
            var cfg by remember { mutableStateOf(initial) }
            ConfigScreen(kind, cfg, onChange = { cfg = it; WidgetConfig.save(this, widgetId, it) }, onDone = { done() })
        }
    }

    private fun done() {
        NexrifyWidgetProvider.refresh(applicationContext)
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }
}

private val BgColor = Color(0xFF0B0D12)
private val ChipBg = Color(0xFF1C1F26)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConfigScreen(kind: Int, cfg: WidgetConfig, onChange: (WidgetConfig) -> Unit, onDone: () -> Unit) {
    Box(Modifier.fillMaxSize().background(BgColor).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text("Pengaturan widget", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 20.dp, bottom = 16.dp))
            Preview(kind, cfg)
            Text("Untuk mengubah ukuran, tekan lama widget lalu seret tepinya.", color = Color(0xFF9CA3AF), fontSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp, bottom = 14.dp))

            Label("Gaya")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Kaca", "Kaca bening", "Gelap", "Terang", "Warna sampul").forEachIndexed { i, t ->
                    Chip(t, cfg.style == i) { onChange(cfg.copy(style = i)) }
                }
            }

            Label("Warna aksen")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1.9f)) { Chip("Dari sampul", cfg.accent == WidgetConfig.ACCENT_FROM_ART) { onChange(cfg.copy(accent = WidgetConfig.ACCENT_FROM_ART)) } }
                WidgetConfig.ACCENT_PRESETS.forEach { col ->
                    Box(
                        Modifier.weight(1f).height(40.dp).clip(CircleShape).background(Color(col))
                            .then(if (cfg.accent == col) Modifier.border(3.dp, Color.White, CircleShape) else Modifier)
                            .clickable { onChange(cfg.copy(accent = col)) }
                    )
                }
            }

            Pct("Kilau kaca", cfg.shine) { onChange(cfg.copy(shine = it)) }
            Pct("Ketebalan kaca", cfg.thickness) { onChange(cfg.copy(thickness = it)) }
            Pct("Lengkung sudut", cfg.corner) { onChange(cfg.copy(corner = it)) }
            Pct("Blur sampul", cfg.artBlur) { onChange(cfg.copy(artBlur = it)) }

            Label("Bentuk sampul")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Membulat", "Lingkaran", "Kotak").forEachIndexed { i, t -> Chip(t, cfg.artShape == i) { onChange(cfg.copy(artShape = i)) } }
            }
            Label("Ukuran teks")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Kecil", "Sedang", "Besar").forEachIndexed { i, t -> Chip(t, cfg.textSize == i) { onChange(cfg.copy(textSize = i)) } }
            }
            Label("Tombol putar")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Bulat", cfg.playRound) { onChange(cfg.copy(playRound = true)) }
                Chip("Polos", !cfg.playRound) { onChange(cfg.copy(playRound = false)) }
            }

            Spacer12()
            Toggle("Tampilkan sampul", cfg.showArt) { onChange(cfg.copy(showArt = it)) }
            Toggle("Tampilkan bilah progres", cfg.showProgress) { onChange(cfg.copy(showProgress = it)) }
            Toggle("Tampilkan waktu", cfg.showTime) { onChange(cfg.copy(showTime = it)) }
            Toggle("Tampilkan tombol suka", cfg.showLike) { onChange(cfg.copy(showLike = it)) }
            Toggle("Tampilkan tombol sebelumnya dan berikutnya", cfg.showPrevNext) { onChange(cfg.copy(showPrevNext = it)) }
            Toggle("Tampilkan streak", cfg.showStreak) { onChange(cfg.copy(showStreak = it)) }
            Box(Modifier.height(92.dp))
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, BgColor)))
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Box(
                Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(27.dp)).background(Color(0xFFF1F5F9)).clickable(onClick = onDone),
                contentAlignment = Alignment.Center
            ) { Text("Selesai", color = Color(0xFF0B0D12), fontSize = 15.sp, fontWeight = FontWeight.Medium) }
        }
    }
}

@Composable private fun Spacer12() = Box(Modifier.height(12.dp))

@Composable
private fun Label(text: String) =
    Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 14.dp, bottom = 10.dp))

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(if (selected) Color(0xFFF1F5F9) else ChipBg)
            .clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = if (selected) Color(0xFF0B0D12) else Color(0xFFE2E8F0), fontSize = 15.sp) }
}

@Composable
private fun Pct(label: String, value: Int, onChange: (Int) -> Unit) {
    Text("$label: $value%", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 14.dp))
    Slider(
        value = value.toFloat(), onValueChange = { onChange(it.toInt()) }, valueRange = 0f..100f,
        colors = SliderDefaults.colors(
            thumbColor = Color(0xFFF1F5F9), activeTrackColor = Color(0xFFF1F5F9), inactiveTrackColor = Color(0xFF2A2E37)
        )
    )
}

@Composable
private fun Toggle(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = Color(0xFFE2E8F0), fontSize = 16.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Color(0xFFF1F5F9), checkedThumbColor = Color(0xFF0B0D12), checkedBorderColor = Color(0xFFF1F5F9),
                uncheckedTrackColor = Color(0xFF2A2E37), uncheckedThumbColor = Color(0xFF9CA3AF), uncheckedBorderColor = Color(0xFF2A2E37)
            )
        )
    }
}

@Composable
private fun Preview(kind: Int, cfg: WidgetConfig) {
    val ctx = LocalContext.current
    val (w, h) = when (kind) {
        NexrifyWidgetProvider.KIND_SQUARE -> 156 to 156
        NexrifyWidgetProvider.KIND_LARGE -> 300 to 150
        else -> 300 to 72
    }
    val base = Color(NexrifyWidgetProvider.previewBaseColor())
    Box(
        Modifier.fillMaxWidth().height((h + 44).dp).clip(RoundedCornerShape(32.dp))
            .background(Brush.horizontalGradient(listOf(base.copy(alpha = 0.85f), Color(0xFFF2D98A)))),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            modifier = Modifier.size(w.dp, h.dp),
            factory = { c -> FrameLayout(c) },
            update = { frame ->
                frame.removeAllViews()
                try {
                    val v = NexrifyWidgetProvider.buildPreview(ctx, kind, cfg, w, h).apply(ctx, frame)
                    frame.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                } catch (_: Throwable) {
                }
            }
        )
    }
}
