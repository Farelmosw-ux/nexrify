package id.nexrify.music.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Ikon gaya Iconsax (linear, garis 1.5, ujung membulat, grid 24).
 * Digambar ulang sebagai vector Compose supaya tidak butuh dependency tambahan.
 * Mau pakai paket resmi Iconsax? Cukup ganti isi object ini, nama propertinya sudah sama dengan yang dipakai di UI.
 */
object NexIcons {

    private fun icon(
        name: String,
        vararg paths: String,
        strokeWidth: Float = 1.5f,
        filled: Boolean = false
    ): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        )
        paths.forEach { d ->
            builder.addPath(
                pathData = addPathNodes(d),
                fill = if (filled) SolidColor(Color.Black) else null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = strokeWidth,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }
        return builder.build()
    }

    private fun circle(cx: Float, cy: Float, r: Float): String =
        "M${cx - r} $cy A$r $r 0 1 0 ${cx + r} $cy A$r $r 0 1 0 ${cx - r} $cy Z"

    private const val HEART =
        "M12 20 C5 15.5 3 12 3 8.8 C3 6.2 5 4.5 7.3 4.5 C9.3 4.5 11 5.6 12 7.2 C13 5.6 14.7 4.5 16.7 4.5 C19 4.5 21 6.2 21 8.8 C21 12 19 15.5 12 20 Z"

    val Mic by lazy {
        icon("Mic", "M12 3 A3 3 0 0 1 15 6 V12 A3 3 0 0 1 9 12 V6 A3 3 0 0 1 12 3 Z", "M5.5 11 C5.5 14.6 8.4 17.5 12 17.5 C15.6 17.5 18.5 14.6 18.5 11", "M12 17.5 V21")
    }
    private const val HANDSET =
        "M6.6 3.5 H9.4 L11 8 L9 9.5 C10 12 12 14 14.5 15 L16 13 L20.5 14.6 V17.4 C20.5 18.5 19.6 19.5 18.4 19.5 C11.6 19.5 4.5 12.4 4.5 5.6 C4.5 4.4 5.5 3.5 6.6 3.5 Z"
    val Phone by lazy { icon("Phone", HANDSET) }
    val PhoneOff by lazy { icon("PhoneOff", HANDSET, "M3.5 3.5 L20.5 20.5") }
    val Pause by lazy { icon("Pause", "M8.5 5.5 V18.5", "M15.5 5.5 V18.5", strokeWidth = 2.6f) }

    val Home by lazy {
        icon(
            "Home",
            "M3 10.5 L12 3 L21 10.5 V19 A2 2 0 0 1 19 21 H5 A2 2 0 0 1 3 19 Z",
            "M9.5 21 V15.5 A1 1 0 0 1 10.5 14.5 H13.5 A1 1 0 0 1 14.5 15.5 V21"
        )
    }
    val ThumbUp by lazy { icon("ThumbUp", "M7 11 V20 H4 A1 1 0 0 1 3 19 V12 A1 1 0 0 1 4 11 Z", "M7 11 L11 3 C12.5 3 13.5 4 13.5 5.5 V9 H19 C20.3 9 21.2 10.2 20.9 11.4 L19.4 18.4 C19.1 19.3 18.3 20 17.4 20 H7") }
    val ThumbUpFilled by lazy { icon("ThumbUpFilled", "M7 11 V20 H4 A1 1 0 0 1 3 19 V12 A1 1 0 0 1 4 11 Z", "M7 11 L11 3 C12.5 3 13.5 4 13.5 5.5 V9 H19 C20.3 9 21.2 10.2 20.9 11.4 L19.4 18.4 C19.1 19.3 18.3 20 17.4 20 H7", filled = true) }
    val ThumbDown by lazy { icon("ThumbDown", "M7 13 V4 H4 A1 1 0 0 0 3 5 V12 A1 1 0 0 0 4 13 Z", "M7 13 L11 21 C12.5 21 13.5 20 13.5 18.5 V15 H19 C20.3 15 21.2 13.8 20.9 12.6 L19.4 5.6 C19.1 4.7 18.3 4 17.4 4 H7") }
    val ThumbDownFilled by lazy { icon("ThumbDownFilled", "M7 13 V4 H4 A1 1 0 0 0 3 5 V12 A1 1 0 0 0 4 13 Z", "M7 13 L11 21 C12.5 21 13.5 20 13.5 18.5 V15 H19 C20.3 15 21.2 13.8 20.9 12.6 L19.4 5.6 C19.1 4.7 18.3 4 17.4 4 H7", filled = true) }
    val TrendingUp by lazy { icon("TrendingUp", "M3 17 L9 11 L13 15 L21 7", "M15 7 H21 V13") }
    val ChevronRight by lazy { icon("ChevronRight", "M9.5 5 L16.5 12 L9.5 19") }
    val Search by lazy { icon("Search", circle(11f, 11f, 8f), "M21 21 L16.8 16.8") }
    val LibraryMusic by lazy {
        icon(
            "LibraryMusic",
            "M5 3 H19 A2 2 0 0 1 21 5 V19 A2 2 0 0 1 19 21 H5 A2 2 0 0 1 3 19 V5 A2 2 0 0 1 5 3 Z",
            "M10 16 V8.5 L16 7 V14.5",
            circle(8.5f, 16f, 1.5f),
            circle(14.5f, 14.5f, 1.5f)
        )
    }
    val QueueMusic by lazy {
        icon(
            "QueueMusic",
            "M3 6 H14", "M3 11 H11", "M3 16 H9",
            "M17.5 16 V4.5 L21 6",
            circle(15.5f, 16f, 2f)
        )
    }
    val Translate by lazy {
        icon(
            "Translate",
            "M3 6 H12", "M7.5 4 V6",
            "M5 6 C5.5 9.5 8 12 11 13.5", "M10 6 C9.5 9.5 7 12 4 13.5",
            "M12.5 20 L16.5 10 L20.5 20", "M14 16.5 H19"
        )
    }
    val Check by lazy { icon("Check", "M4.5 12.5 L9.5 17.5 L19.5 7") }
    val Add by lazy { icon("Add", "M12 5 V19", "M5 12 H19") }
    val Tune by lazy {
        icon(
            "Tune",
            "M4 7 H12", "M16 7 H20", "M12 5 V9", "M16 5 V9",
            "M4 17 H8", "M12 17 H20", "M8 15 V19", "M12 15 V19"
        )
    }
    val History by lazy {
        icon(
            "History",
            "M3.5 12 A8.5 8.5 0 1 0 6 6", "M3.5 4 V8.5 H8", "M12 7.5 V12 L15 14"
        )
    }
    val FavoriteBorder by lazy { icon("FavoriteBorder", HEART) }
    val Favorite by lazy { icon("Favorite", HEART, filled = true) }
    val BarChart by lazy { icon("BarChart", "M5 20 V13", "M12 20 V4", "M19 20 V9", strokeWidth = 2.4f) }
    val AccountCircle by lazy {
        icon(
            "AccountCircle",
            circle(12f, 8f, 3.5f),
            "M4.5 20.5 C5.5 16.5 8.5 15 12 15 C15.5 15 18.5 16.5 19.5 20.5"
        )
    }
    val Shuffle by lazy {
        icon(
            "Shuffle",
            "M3 7 H6 C12 7 12 17 18 17 H21", "M18 14 L21 17 L18 20",
            "M3 17 H6 C8 17 9.2 16 10 14.8", "M14 9.2 C14.8 8 16 7 18 7 H21", "M18 4 L21 7 L18 10"
        )
    }
    val MoreHoriz by lazy {
        icon("MoreHoriz", "M5 12 H5.1", "M12 12 H12.1", "M19 12 H19.1", strokeWidth = 2.6f)
    }
    val PersonAdd by lazy {
        icon("PersonAdd", circle(10f, 8f, 4f), "M2 21 C2 16.5 5.5 14 10 14 C11.5 14 12.8 14.3 14 14.9", "M19 8 V14", "M16 11 H22")
    }
    val MoreVert by lazy {
        icon("MoreVert", "M12 5 V5.1", "M12 12 V12.1", "M12 19 V19.1", strokeWidth = 2.6f)
    }
    val KeyboardArrowDown by lazy { icon("KeyboardArrowDown", "M5 9 L12 16 L19 9") }
    val KeyboardArrowUp by lazy { icon("KeyboardArrowUp", "M5 15 L12 8 L19 15") }
    val Close by lazy { icon("Close", "M6 6 L18 18", "M18 6 L6 18") }
    val Clear by lazy { icon("Clear", "M6 6 L18 18", "M18 6 L6 18") }
    val CloseCircle by lazy { icon("CloseCircle", circle(12f, 12f, 9f), "M9 9 L15 15", "M15 9 L9 15") }
    val VolumeUp by lazy {
        icon(
            "VolumeUp",
            "M3 10 V14 H7 L12 18 V6 L7 10 Z",
            "M15.5 9 C16.8 10.5 16.8 13.5 15.5 15",
            "M18 6.5 C20.7 9.5 20.7 14.5 18 17.5"
        )
    }
    val VolumeDown by lazy {
        icon(
            "VolumeDown",
            "M3 10 V14 H7 L12 18 V6 L7 10 Z",
            "M15.5 9 C16.8 10.5 16.8 13.5 15.5 15"
        )
    }
    val OpenInFull by lazy {
        icon(
            "OpenInFull",
            "M14 4 H20 V10", "M20 4 L13 11",
            "M10 20 H4 V14", "M4 20 L11 13"
        )
    }
    val Equalizer by lazy {
        icon(
            "Equalizer",
            "M4 7 H20", "M4 17 H20",
            circle(9f, 7f, 2.2f), circle(15f, 17f, 2.2f)
        )
    }
    val Trash by lazy {
        icon(
            "Trash",
            "M4 7 H20", "M9 7 V4.5 H15 V7",
            "M6.5 7 L7.5 20 H16.5 L17.5 7", "M10 11 V16", "M14 11 V16"
        )
    }
    val Share by lazy {
        icon(
            "Share",
            circle(18f, 5.5f, 2.5f), circle(6f, 12f, 2.5f), circle(18f, 18.5f, 2.5f),
            "M8.2 10.8 L15.8 6.7", "M8.2 13.2 L15.8 17.3"
        )
    }
    val Settings by lazy {
        icon(
            "Settings",
            "M12 2.8 L19.9 7.4 V16.6 L12 21.2 L4.1 16.6 V7.4 Z",
            circle(12f, 12f, 3f)
        )
    }
    val Palette by lazy {
        icon(
            "Palette",
            "M12 3 C7 3 3 7 3 12 C3 17 7 21 12 21 C13.5 21 14 20 14 19 C14 18 13 17.5 13 16.5 C13 15.5 14 15 15 15 H17 C19.2 15 21 13.2 21 11 C21 6.5 17 3 12 3 Z",
            "M7.5 11 V11.1", "M10 7.5 V7.6", "M14.5 7.5 V7.6",
            strokeWidth = 1.8f
        )
    }
    val Logout by lazy {
        icon("Logout", "M9 4 H5 A2 2 0 0 0 3 6 V18 A2 2 0 0 0 5 20 H9", "M16 8 L20 12 L16 16", "M20 12 H9")
    }
    val Moon by lazy { icon("Moon", "M20 14.2 A8.5 8.5 0 1 1 9.8 4 A6.8 6.8 0 0 0 20 14.2 Z") }
    val Location by lazy {
        icon("Location", "M12 21 C12 21 5 14.8 5 9.5 A7 7 0 0 1 19 9.5 C19 14.8 12 21 12 21 Z", circle(12f, 9.5f, 2.4f))
    }
    val Info by lazy { icon("Info", circle(12f, 12f, 9f), "M12 11 V16", "M12 7.8 V7.9") }
    val Headphones by lazy {
        icon(
            "Headphones",
            "M4 15 V12 A8 8 0 0 1 20 12 V15",
            "M4 14 H6.5 A1 1 0 0 1 7.5 15 V18 A1 1 0 0 1 6.5 19 H5 A1 1 0 0 1 4 18 Z",
            "M20 14 H17.5 A1 1 0 0 0 16.5 15 V18 A1 1 0 0 0 17.5 19 H19 A1 1 0 0 0 20 18 Z"
        )
    }
    val GraphicEq by lazy {
        icon("GraphicEq", "M4 10 V14", "M8 6 V18", "M12 3 V21", "M16 7 V17", "M20 10 V14")
    }
    val DeleteOutline by lazy {
        icon(
            "DeleteOutline",
            "M3 6 H21",
            "M8 6 V4 A1 1 0 0 1 9 3 H15 A1 1 0 0 1 16 4 V6",
            "M5.5 6 L6.5 19.5 A2 2 0 0 0 8.5 21 H15.5 A2 2 0 0 0 17.5 19.5 L18.5 6",
            "M10 11 V17", "M14 11 V17"
        )
    }
    val ChatBubbleOutline by lazy {
        icon("ChatBubbleOutline", "M4 5 A2 2 0 0 1 6 3 H18 A2 2 0 0 1 20 5 V14 A2 2 0 0 1 18 16 H11 L6 20.5 V16 A2 2 0 0 1 4 14 Z")
    }
    val BluetoothAudio by lazy { icon("BluetoothAudio", "M7 7.5 L17 16.5 L12 21 V3 L17 7.5 L7 16.5") }
    val Sync by lazy {
        icon(
            "Sync",
            "M20 11 A8 8 0 0 0 5.5 7.5", "M20 4 V11 H13",
            "M4 13 A8 8 0 0 0 18.5 16.5", "M4 20 V13 H11"
        )
    }
    val Repeat by lazy {
        icon(
            "Repeat",
            "M3 11 V9 A3 3 0 0 1 6 6 H20", "M17 3 L20 6 L17 9",
            "M21 13 V15 A3 3 0 0 1 18 18 H4", "M7 21 L4 18 L7 15"
        )
    }
    val RepeatOne by lazy {
        icon(
            "RepeatOne",
            "M3 11 V9 A3 3 0 0 1 6 6 H20", "M17 3 L20 6 L17 9",
            "M21 13 V15 A3 3 0 0 1 18 18 H4", "M7 21 L4 18 L7 15",
            "M10.5 10.5 L12 9.5 V14.5"
        )
    }
    val Refresh by lazy { icon("Refresh", "M20 12 A8 8 0 1 1 17.6 6.3", "M20 4 V9 H15") }
    val PlayArrow by lazy {
        icon(
            "PlayArrow",
            "M7 4.8 V19.2 C7 20 7.9 20.5 8.6 20.1 L20 13 C20.6 12.6 20.6 11.4 20 11 L8.6 3.9 C7.9 3.5 7 4 7 4.8 Z"
        )
    }
    val NorthWest by lazy { icon("NorthWest", "M17 17 L7 7", "M7 15 V7 H15") }
    val Download by lazy { icon("Download", "M12 3.5 V15", "M7.5 10.8 L12 15.3 L16.5 10.8", "M4.5 20 H19.5") }
    val Mail by lazy {
        icon(
            "Mail",
            "M5 5 H19 A2 2 0 0 1 21 7 V17 A2 2 0 0 1 19 19 H5 A2 2 0 0 1 3 17 V7 A2 2 0 0 1 5 5 Z",
            "M3.5 7.5 L12 13 L20.5 7.5"
        )
    }
    val ArrowBack by lazy { icon("ArrowBack", "M20 12 H4", "M10 6 L4 12 L10 18") }
    val Link by lazy {
        icon(
            "Link",
            "M10 14 A3.5 3.5 0 0 0 15 14 L18.5 10.5 A3.5 3.5 0 0 0 13.5 5.5 L12.5 6.5",
            "M14 10 A3.5 3.5 0 0 0 9 10 L5.5 13.5 A3.5 3.5 0 0 0 10.5 18.5 L11.5 17.5"
        )
    }
    val ImageFrame by lazy {
        icon(
            "ImageFrame",
            "M5 4 H19 A2 2 0 0 1 21 6 V18 A2 2 0 0 1 19 20 H5 A2 2 0 0 1 3 18 V6 A2 2 0 0 1 5 4 Z",
            "M3 16 L8 11 L13 16 L16 13 L21 18",
            circle(8.5f, 8.5f, 1.5f)
        )
    }
    val Timer by lazy {
        icon(
            "Timer",
            circle(12f, 13.5f, 7.5f), "M12 9.5 V13.5 L14.5 15", "M9.5 2.8 H14.5", "M12 2.8 V6"
        )
    }
    val Speed by lazy {
        icon(
            "Speed",
            "M4.2 17.5 A9 9 0 1 1 19.8 17.5", "M12 13.5 L16 8.5", circle(12f, 14f, 1.2f)
        )
    }
    val Send by lazy { icon("Send", "M21 3 L10 14", "M21 3 L14.5 21 L10 14 L3 9.5 Z") }
    val Reply by lazy { icon("Reply", "M9.5 14.5 L4.5 9.5 L9.5 4.5", "M4.5 9.5 H14 A6 6 0 0 1 20 15.5 V19.5") }
    val Edit by lazy { icon("Edit", "M4 20 L8.5 19 L19.5 8 A2.1 2.1 0 0 0 16.5 5 L5.5 16 Z", "M14.5 7 L17.5 10") }
    val Copy by lazy {
        icon(
            "Copy",
            "M10 9 H19 A1 1 0 0 1 20 10 V19 A1 1 0 0 1 19 20 H10 A1 1 0 0 1 9 19 V10 A1 1 0 0 1 10 9 Z",
            "M6 15 H5 A1 1 0 0 1 4 14 V5 A1 1 0 0 1 5 4 H14 A1 1 0 0 1 15 5 V6"
        )
    }
    val Bell by lazy {
        icon("Bell", "M6 9 A6 6 0 0 1 18 9 C18 15 20.5 16.5 20.5 16.5 H3.5 C3.5 16.5 6 15 6 9 Z", "M10 20 A2 2 0 0 0 14 20")
    }
    val BellOff by lazy {
        icon("BellOff", "M6 9 A6 6 0 0 1 18 9 C18 15 20.5 16.5 20.5 16.5 H3.5 C3.5 16.5 6 15 6 9 Z", "M10 20 A2 2 0 0 0 14 20", "M4 4 L20 20")
    }
    val Flag by lazy { icon("Flag", "M5 21 V4", "M5 4 H17 L14.5 8.5 L17 13 H5") }
    val Person by lazy { icon("Person", circle(12f, 8f, 4f), "M4 21 C4 16.5 7.5 14 12 14 C16.5 14 20 16.5 20 21") }
    val Group by lazy {
        icon(
            "Group",
            circle(9f, 8f, 3.5f), "M2.5 20 C2.5 16 5.5 14 9 14 C12.5 14 15.5 16 15.5 20",
            "M16 4.8 A3.2 3.2 0 0 1 16 11.2", "M18 14.3 C20.2 15 21.5 16.8 21.5 20"
        )
    }
    val Tiktok by lazy { icon("Tiktok", "M14 3 V15.2 A3.7 3.7 0 1 1 10.3 11.5 C10.8 11.5 11.2 11.6 11.6 11.7", "M14 3 C14.3 5.8 16.2 7.8 19 8.1") }
    val Youtube by lazy { icon("Youtube", "M3 8.6 C3 6.6 4.6 5 6.6 5 H17.4 C19.4 5 21 6.6 21 8.6 V15.4 C21 17.4 19.4 19 17.4 19 H6.6 C4.6 19 3 17.4 3 15.4 Z", "M10 9.4 L15 12 L10 14.6 Z") }
    val Flame by lazy { icon("Flame", "M12 21 C7.6 21 5 18 5 14.5 C5 11 7.5 9.5 8.5 6 C10.5 7 11.5 8.5 12 10.5 C13.5 9 14 6.5 13.5 3.5 C17 6 19 10 19 14.5 C19 18 16.4 21 12 21 Z") }
    val LinkIcon by lazy { icon("LinkIcon", "M10 14 A4 4 0 0 0 15.7 14 L19 10.7 A4 4 0 0 0 13.3 5 L12 6.3", "M14 10 A4 4 0 0 0 8.3 10 L5 13.3 A4 4 0 0 0 10.7 19 L12 17.7") }
    val Verified by lazy { icon("Verified", "M12 2.8 L14.4 4.6 L17.4 4.4 L18.3 7.3 L20.8 9 L19.8 11.9 L20.8 14.8 L18.3 16.5 L17.4 19.4 L14.4 19.2 L12 21 L9.6 19.2 L6.6 19.4 L5.7 16.5 L3.2 14.8 L4.2 11.9 L3.2 9 L5.7 7.3 L6.6 4.4 L9.6 4.6 Z", "M8.6 12 L11 14.4 L15.6 9.6") }
    val Crown by lazy { icon("Crown", "M3 8 L7.5 12.5 L12 5 L16.5 12.5 L21 8 L19 18 H5 Z", "M5.5 21 H18.5") }
    val Gift by lazy {
        icon(
            "Gift",
            "M4 11 H20 V20 A1 1 0 0 1 19 21 H5 A1 1 0 0 1 4 20 Z", "M3 7.5 H21 V11 H3 Z", "M12 7.5 V21",
            "M12 7.5 C12 7.5 10.5 3.5 8 4 C6 4.4 6.2 7.5 9 7.5", "M12 7.5 C12 7.5 13.5 3.5 16 4 C18 4.4 17.8 7.5 15 7.5"
        )
    }
    val QrCode by lazy {
        icon(
            "QrCode",
            "M4 4 H10 V10 H4 Z", "M14 4 H20 V10 H14 Z", "M4 14 H10 V20 H4 Z",
            "M14 14 H16 V16 H14 Z", "M18 14 H20 V16 H18 Z", "M14 18 H16 V20 H14 Z", "M18 18 H20 V20 H18 Z", "M16 16 H18 V18 H16 Z"
        )
    }
    val Wallet by lazy {
        icon(
            "Wallet",
            "M4 7 A2 2 0 0 1 6 5 H18 V9", "M4 7 V18 A2 2 0 0 0 6 20 H20 A1 1 0 0 0 21 19 V10 A1 1 0 0 0 20 9 H6 A2 2 0 0 1 4 7 Z",
            circle(16.5f, 14.5f, 1.2f)
        )
    }
    val ImagePick by lazy {
        icon("ImagePick", "M4 6 A2 2 0 0 1 6 4 H18 A2 2 0 0 1 20 6 V18 A2 2 0 0 1 18 20 H6 A2 2 0 0 1 4 18 Z", circle(9f, 9f, 1.6f), "M4 17 L9 12 L13 16 L15.5 13.5 L20 18")
    }
    val Pin by lazy { icon("Pin", "M9 4 H15 L14 10 L17.5 13.5 H6.5 L10 10 Z", "M12 13.5 V20") }
    val Shield by lazy {
        icon("Shield", "M12 3 L19.5 6 V12 C19.5 16.5 16 19.8 12 21 C8 19.8 4.5 16.5 4.5 12 V6 Z", "M9 12 L11.2 14.2 L15 10")
    }
    val Lock by lazy { icon("Lock", "M6 11 H18 V20 H6 Z", "M8.5 11 V8 A3.5 3.5 0 0 1 15.5 8 V11") }
    val Bug by lazy {
        icon(
            "Bug", "M9 8 A3 3 0 0 1 15 8", "M8 9 H16 V16 A4 4 0 0 1 8 16 Z", "M4 12 H8", "M16 12 H20",
            "M5 7 L8.5 9.5", "M19 7 L15.5 9.5", "M5 19 L8.7 16.5", "M19 19 L15.3 16.5"
        )
    }
    val Lightbulb by lazy {
        icon(
            "Lightbulb", "M9 18 H15", "M10 21 H14",
            "M12 3 A6 6 0 0 0 8 13.5 C8.8 14.4 9 15.2 9 16 V18 H15 V16 C15 15.2 15.2 14.4 16 13.5 A6 6 0 0 0 12 3 Z"
        )
    }
    val Block by lazy { icon("Block", circle(12f, 12f, 9f), "M5.6 5.6 L18.4 18.4") }
    val Calendar by lazy { icon("Calendar", "M4 6 H20 V20 H4 Z", "M4 10 H20", "M8 3 V7", "M16 3 V7") }
    val Eye by lazy {
        icon("Eye", "M2.5 12 C5 7.5 8.5 5.5 12 5.5 C15.5 5.5 19 7.5 21.5 12 C19 16.5 15.5 18.5 12 18.5 C8.5 18.5 5 16.5 2.5 12 Z", circle(12f, 12f, 3f))
    }
    val EyeOff by lazy {
        icon("EyeOff", "M2.5 12 C5 7.5 8.5 5.5 12 5.5 C15.5 5.5 19 7.5 21.5 12 C19 16.5 15.5 18.5 12 18.5 C8.5 18.5 5 16.5 2.5 12 Z", circle(12f, 12f, 3f), "M4 4 L20 20")
    }
}
