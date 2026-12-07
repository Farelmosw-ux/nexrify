package id.nexrify.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme

private val MENU_RED = Color(0xFFFF5A5F)

/**
 * Baris menu titik tiga bergaya Nexrify: ikon dalam kotak lembut + label. Dipakai di dalam
 * [NexTransparentDropdownMenu] + [GlassDropdownContainer]. [checked] != null menampilkan tanda centang
 * untuk pengaturan on/off, [value] menampilkan nilai kecil di kanan (mis. batas anggota).
 */
@Composable
fun NexMenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    danger: Boolean = false,
    enabled: Boolean = true,
    checked: Boolean? = null,
    value: String? = null,
    hint: String? = null
) {
    val colors = NexrifyAppTheme.colors
    val tint = if (danger) MENU_RED else colors.textPrimary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(if (danger) MENU_RED.copy(alpha = 0.14f) else colors.textPrimary.copy(alpha = 0.07f)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = tint, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            if (hint != null) Text(hint, color = colors.textMuted, fontSize = 12.sp)
        }
        if (value != null) {
            Spacer(Modifier.width(8.dp))
            Text(value, color = colors.textMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        if (checked != null) {
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(22.dp).clip(RoundedCornerShape(7.dp)).background(if (checked) colors.textPrimary else colors.textPrimary.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) { if (checked) Icon(NexIcons.Check, null, tint = colors.background, modifier = Modifier.size(15.dp)) }
        }
    }
}
