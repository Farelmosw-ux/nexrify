package id.nexrify.music.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import id.nexrify.music.ui.theme.NexrifyAppTheme

/**
 * Pengganti AlertDialog bawaan berbahan kaca tebal. Parameter sama dengan AlertDialog supaya semua dialog lama
 * tinggal ganti nama. [containerColor] diabaikan: semua dialog memakai satu material kaca yang seragam.
 */
@Composable
fun NexAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") containerColor: Color = Color.Unspecified
) {
    val colors = NexrifyAppTheme.colors
    Dialog(onDismissRequest = onDismissRequest) {
        GlassWindowBlur()
        Column(
            modifier = modifier
                .fillMaxWidth()
                .nexGlass(RoundedCornerShape(30.dp), GlassLevel.Thick, floating = true, material = true, windowBlur = true, fixedDarkContent = false)
                .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 14.dp)
        ) {
            if (title != null) {
                CompositionLocalProvider(LocalContentColor provides colors.textPrimary) {
                    ProvideTextStyle(MaterialTheme.typography.titleLarge) { title() }
                }
                Spacer(Modifier.height(10.dp))
            }
            if (text != null) {
                CompositionLocalProvider(LocalContentColor provides colors.textSecondary) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() }
                }
                Spacer(Modifier.height(10.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (dismissButton != null) dismissButton()
                confirmButton()
            }
        }
    }
}
