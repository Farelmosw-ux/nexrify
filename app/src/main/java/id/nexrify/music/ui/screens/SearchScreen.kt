package id.nexrify.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.nexrify.music.i18n.S
import id.nexrify.music.ui.components.GlassLevel
import id.nexrify.music.ui.components.glassTouchLight
import id.nexrify.music.ui.components.nexGlass
import androidx.compose.ui.graphics.Color
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography

/** Kategori jelajah. Nilainya juga dipakai sebagai kata kunci pencarian. */
val BrowseCategories = listOf(
    "Hits Global",
    "Lo-Fi & Santai",
    "Anime & J-Pop",
    "Fokus Mendalam",
    "Hip-Hop & R&B",
    "Akustik & Folk",
    "Rock & Alternatif",
    "Elektronik & EDM"
)

/**
 * Tab Cari: kotak pencarian yang membuka halaman pencarian sendiri, lalu kategori untuk dijelajahi.
 * Pencarian, riwayat, dan hasilnya ada di [SearchPageScreen].
 */
@Composable
fun SearchScreen(
    onOpenSearchPage: (initialQuery: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NexrifyAppTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 16.dp, start = 16.dp, end = 16.dp)
    ) {
        Text(
            text = S.searchTitle,
            style = Typography.headlineLarge,
            color = colors.textPrimary
        )

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (NexrifyAppTheme.isGlass) 56.dp else 54.dp)
                .nexGlass(RoundedCornerShape(if (NexrifyAppTheme.isGlass) 28.dp else 14.dp), GlassLevel.Regular)
                .glassTouchLight()
                .clickable { onOpenSearchPage("") }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = NexIcons.Search,
                contentDescription = null,
                tint = colors.textMuted,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = S.searchHint,
                color = colors.textMuted,
                style = Typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Text(
            text = S.exploreMusic,
            style = Typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary,
            modifier = Modifier.padding(top = 22.dp, bottom = 12.dp)
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(BrowseCategories) { category ->
                val tints = listOf(Color(0xFF8FD8FF), Color(0xFFA5B4FC), Color(0xFFC4A7FF), Color(0xFFF9A8D4), Color(0xFF86EFAC), Color(0xFFFCD34D))
                val tint = if (NexrifyAppTheme.isGlass) tints[kotlin.math.abs(category.hashCode()) % tints.size] else Color.Unspecified
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(if (NexrifyAppTheme.isGlass) 2.0f else 2.25f)
                        .nexGlass(RoundedCornerShape(if (NexrifyAppTheme.isGlass) 22.dp else 12.dp), GlassLevel.Thin, tint = tint)
                        .glassTouchLight()
                        .clickable { onOpenSearchPage(category) }
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    contentAlignment = Alignment.BottomStart
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = S.categoryLabel(category),
                            style = Typography.titleMedium,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = S.categoryDesc(category),
                            style = Typography.bodySmall,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
