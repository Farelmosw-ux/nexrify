package id.nexrify.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.nexrify.music.i18n.S
import id.nexrify.music.service.NexEqualizer
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import kotlin.math.roundToInt

/**
 * Ekualiser: saklar, preset bawaan perangkat, slider tiap band frekuensi, dan penguat bass.
 * Efeknya nyata (android.media.audiofx pada sesi audio pemutar) dan tersimpan.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerSheet(onDismiss: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val st by NexEqualizer.state.collectAsState()

    NexModalSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    S.eqTitle,
                    style = Typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (st.available) {
                    Text(
                        S.eqReset,
                        style = Typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textMuted,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { NexEqualizer.reset() }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Switch(
                        checked = st.enabled,
                        onCheckedChange = { NexEqualizer.setEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.background,
                            checkedTrackColor = colors.textPrimary
                        )
                    )
                }
            }

            if (!st.available) {
                Spacer(Modifier.height(16.dp))
                Text(S.eqUnavailable, style = Typography.bodyMedium, color = colors.textMuted)
                return@Column
            }

            // Preset
            Spacer(Modifier.height(14.dp))
            Text(S.eqPresets, style = Typography.labelMedium, color = colors.textMuted)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                st.presets.forEachIndexed { i, name ->
                    EqChip(name, selected = st.preset == i) { NexEqualizer.setPreset(i) }
                }
                if (st.preset == -1) EqChip(S.eqCustom, selected = true) { }
            }

            // Band frekuensi
            Spacer(Modifier.height(10.dp))
            Column(Modifier.alpha(if (st.enabled) 1f else 0.45f)) {
                st.bands.forEachIndexed { i, band ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            formatHz(band.centerHz),
                            style = Typography.labelMedium.copy(fontSize = 12.sp),
                            color = colors.textMuted,
                            modifier = Modifier.width(56.dp)
                        )
                        Slider(
                            value = band.level.toFloat(),
                            onValueChange = { NexEqualizer.setBand(i, it.roundToInt()) },
                            valueRange = st.minLevel.toFloat()..st.maxLevel.toFloat(),
                            enabled = st.enabled,
                            colors = sliderColors(),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            formatDb(band.level),
                            style = Typography.labelMedium.copy(fontSize = 12.sp),
                            color = colors.textPrimary,
                            modifier = Modifier.width(52.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.End
                        )
                    }
                }

                if (st.bassSupported) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            S.eqBass,
                            style = Typography.labelMedium.copy(fontSize = 12.sp),
                            color = colors.textMuted,
                            modifier = Modifier.width(56.dp)
                        )
                        Slider(
                            value = st.bass.toFloat(),
                            onValueChange = { NexEqualizer.setBass(it.roundToInt()) },
                            valueRange = 0f..1000f,
                            enabled = st.enabled,
                            colors = sliderColors(),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${st.bass / 10}%",
                            style = Typography.labelMedium.copy(fontSize = 12.sp),
                            color = colors.textPrimary,
                            modifier = Modifier.width(52.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.End
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun sliderColors() = NexrifyAppTheme.colors.let { c ->
    SliderDefaults.colors(
        thumbColor = c.textPrimary,
        activeTrackColor = c.textPrimary,
        inactiveTrackColor = c.textPrimary.copy(alpha = 0.2f)
    )
}

@Composable
private fun EqChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val shape = RoundedCornerShape(50)
    Text(
        text = text,
        style = Typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
        color = if (selected) colors.background else colors.textPrimary,
        modifier = Modifier
            .clip(shape)
            .background(if (selected) colors.textPrimary else colors.textPrimary.copy(alpha = 0.08f))
            .border(1.dp, colors.textPrimary.copy(alpha = if (selected) 0f else 0.14f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

private fun formatHz(hz: Int): String =
    if (hz >= 1000) {
        val k = hz / 1000f
        (if (k == k.toInt().toFloat()) "${k.toInt()} kHz" else "${(k * 10).roundToInt() / 10f} kHz")
    } else "$hz Hz"

private fun formatDb(millibel: Int): String {
    val db = millibel / 100f
    val r = (db * 10).roundToInt() / 10f
    return (if (r > 0) "+" else "") + (if (r == r.toInt().toFloat()) r.toInt().toString() else r.toString()) + " dB"
}
