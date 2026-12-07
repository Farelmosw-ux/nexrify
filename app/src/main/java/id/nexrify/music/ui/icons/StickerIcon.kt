package id.nexrify.music.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Ikon sticker: kotak dengan sudut terlipat dan wajah tersenyum. */
val StickerIcon: ImageVector by lazy {
    ImageVector.Builder("Sticker", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(6f, 3f); horizontalLineTo(18f)
            arcTo(3f, 3f, 0f, false, true, 21f, 6f)
            verticalLineTo(13f); lineTo(13f, 21f); horizontalLineTo(6f)
            arcTo(3f, 3f, 0f, false, true, 3f, 18f)
            verticalLineTo(6f)
            arcTo(3f, 3f, 0f, false, true, 6f, 3f)
            close()
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(21f, 13f); horizontalLineTo(16f)
            arcTo(3f, 3f, 0f, false, false, 13f, 16f)
            verticalLineTo(21f)
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round) {
            moveTo(9f, 9.5f); lineTo(9.01f, 9.5f)
            moveTo(15f, 9.5f); lineTo(15.01f, 9.5f)
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
            moveTo(8.5f, 13.5f); quadTo(10f, 15.5f, 11.5f, 13.5f)
        }
    }.build()
}

/** Ikon maju cepat / berikutnya (dua segitiga). */
val FastForwardIcon: ImageVector by lazy {
    ImageVector.Builder("FastForward", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(4f, 18f); lineTo(12.5f, 12f); lineTo(4f, 6f); close()
            moveTo(13f, 6f); verticalLineTo(18f); lineTo(21.5f, 12f); close()
        }
    }.build()
}
