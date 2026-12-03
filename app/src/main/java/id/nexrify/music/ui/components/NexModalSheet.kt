package id.nexrify.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import id.nexrify.music.ui.theme.NexrifyAppTheme

/** Pegangan sheet standar: kapsul tipis translusen. */
@Composable
fun NexSheetHandle() {
    val colors = NexrifyAppTheme.colors
    Box(
        modifier = Modifier
            .padding(vertical = 10.dp)
            .width(38.dp)
            .height(4.dp)
            .clip(CircleShape)
            .background(colors.textPrimary.copy(alpha = 0.28f))
    )
}

/**
 * Bottom sheet Nexrify berbahan kaca smoky (Liquid Glass); gaya Normal tetap datar. Parameter sama dengan ModalBottomSheet bawaan supaya semua sheet lama
 * tinggal ganti nama. [containerColor] sengaja diabaikan: semua sheet memakai satu material kaca yang seragam.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NexModalSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    @Suppress("UNUSED_PARAMETER") containerColor: Color = Color.Unspecified,
    dragHandle: (@Composable () -> Unit)? = { NexSheetHandle() },
    content: @Composable ColumnScope.() -> Unit
) {
    val topShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = topShape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        dragHandle = null
    ) {
        // Blur jendela sistem mengaburkan halaman di belakang sheet (kaca nyata); no-op bila tidak didukung.
        GlassWindowBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .nexGlass(topShape, GlassLevel.Thick, material = true, windowBlur = true, fixedDarkContent = false)
        ) {
            if (dragHandle != null) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { dragHandle() }
            }
            content()
        }
    }
}
