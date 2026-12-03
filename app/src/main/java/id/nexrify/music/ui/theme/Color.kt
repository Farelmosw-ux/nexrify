package id.nexrify.music.ui.theme

import androidx.compose.ui.graphics.Color

val PureBlack = Color(0xFF000000)
val DarkSurface = Color(0xFF0D0D0D)
val DarkCard = Color(0xFF161616)
val DarkBorder = Color(0xFF262626)
val PureWhite = Color(0xFFFFFFFF)
val MutedText = Color(0xFFA1A1AA)
val SubtleGray = Color(0xFF71717A)
val AccentWhite = Color(0xFFE5E5E5)

// ---- Palet desain baru (NexFloatingNavBar, nexGlassCard) ----
val ObsidianBg = Color(0xFF070709)
val SurfaceDark = Color(0xFF101014)
val SurfaceElevated = Color(0xFF17171E)
val SurfaceHighlight = Color(0xFF22222C)
val NexPurplePrimary = Color(0xFF8B5CF6)
val NexPurpleLight = Color(0xFFA78BFA)
val NexPurpleDeep = Color(0xFF5B21B6)
val NexPurpleGlow = Color(0x338B5CF6)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF64748B)
val GlassBorder = Color(0x1FFFFFFF)
val GlassBorderActive = Color(0x558B5CF6)

// ---- Liquid Glass Material Tokens ----
// Hanya dipakai komponen kaca (Mini Player, Floating Bottom Nav, Bottom Sheet, Capsule, dialog tertentu).
// Terpisah dari warna tema asli Nexrify; tanpa warna aksen supaya kaca mengambil warna dari konten di belakangnya.
object GlassTokens {
    val Surface = Color(0x66141414)          // #66141414 smoky translucent
    val SurfaceFallback = Color(0xB3141414)  // dipakai bila blur tidak tersedia, supaya kontras tetap nyaman
    val Border = Color(0x38FFFFFF)           // #38FFFFFF
    val Primary = Color(0xFFFFFFFF)
    val Secondary = Color(0xFFA1A1AA)
    val DarkBackground = Color(0xFF000000)
    val Reflection = Color(0x14FFFFFF)       // pantulan putih sangat tipis
    val ActiveIndicator = Color(0x2EFFFFFF)  // indikator navigasi aktif: kaca putih translusen
    val Shadow = Color(0xFF000000)

    // Varian untuk kontainer isi bebas (bottom sheet, dialog) saat tema TERANG: isi memakai warna tema asli
    // (teks gelap), jadi kacanya berupa kaca abu translusen dengan border gelap tipis. Mode gelap memakai token di atas.
    val LightSurface = Color(0x80F4F4F5)
    val LightSurfaceFallback = Color(0xE6F4F4F5)
    val LightBorder = Color(0x38000000)
    val LightReflection = Color(0x33FFFFFF)
    /** Permukaan kaca bila blur jendela sistem yang mengaburkan latar (sheet/dialog): sedikit lebih pekat dari [Surface]. */
    val SurfaceOverWindowBlur = Color(0x8C141414)

    /** Radius blur latar nyata (dp). Rentang yang diminta: 26-30. */
    const val BlurRadiusDp = 28
    const val NoiseFactor = 0.02f
}
