package id.nexrify.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import id.nexrify.music.data.account.AccountManager
import id.nexrify.music.data.sticker.Sticker
import id.nexrify.music.data.sticker.StickerStore
import id.nexrify.music.i18n.currentStrings
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import java.io.File
import java.text.DateFormat
import java.util.Date

private fun t(id: String, en: String) = if (currentStrings().english) en else id

/** Satu baris aksi di sheet info sticker. */
data class StickerAction(val icon: ImageVector, val label: String, val danger: Boolean = false, val onClick: () -> Unit)

/**
 * Sheet info sticker (dibuka dengan menekan sticker): gambar, "Made With • Nexrify" (watermark resmi),
 * author + @username asli, pack, tanggal, lalu daftar aksi. Dipakai di chat dan di Sticker Studio.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerInfoSheet(
    model: Any?,
    name: String,
    authorName: String,
    authorUsername: String,
    pack: String,
    createdAt: Long,
    actions: List<StickerAction>,
    progress: Float? = null,
    onProfile: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = NexrifyAppTheme.colors
    val fmt = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    NexModalSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onDismiss).align(Alignment.CenterStart), contentAlignment = Alignment.Center) {
                    Icon(NexIcons.Close, null, tint = colors.textPrimary, modifier = Modifier.size(22.dp))
                }
                Box(Modifier.align(Alignment.Center).size(150.dp), contentAlignment = Alignment.Center) {
                    AsyncImage(model = model, contentDescription = name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Made With • Nexrify", color = colors.textPrimary, fontWeight = FontWeight.Bold, style = Typography.bodyMedium,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            if (name.isNotBlank()) Text(name, color = colors.textSecondary, style = Typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
            Spacer(Modifier.height(6.dp))
            Text("Author: $authorName", color = colors.textMuted, style = Typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text(
                "@$authorUsername", color = colors.accent, fontWeight = FontWeight.SemiBold, style = Typography.bodyMedium, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable(enabled = authorUsername.isNotBlank(), onClick = onProfile)
            )
            if (pack.isNotBlank()) Text("Sticker Pack: $pack", color = colors.textMuted, style = Typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            if (createdAt > 0) Text("${t("Dibuat", "Created")}: ${fmt.format(Date(createdAt))}", color = colors.textMuted, style = Typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            progress?.let {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(progress = it, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp), color = colors.accent)
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
            actions.forEach { a ->
                val c = if (a.danger) Color(0xFFFCA5A5) else colors.textPrimary
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = a.onClick).padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(a.icon, null, tint = c, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(24.dp))
                    Text(a.label, color = c, style = Typography.bodyMedium)
                }
            }
        }
    }
}

/** Pemilih sticker di kolom pesan: Recent / Favorites / My Stickers / Saved dari pustaka akun ini. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerPickerSheet(onDismiss: () -> Unit, onPick: (Sticker, File) -> Unit) {
    val colors = NexrifyAppTheme.colors
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val store = remember { StickerStore.get(ctx) }
    val lib by store.library.collectAsState()
    val me by AccountManager.getInstance().user.collectAsState()
    LaunchedEffect(me?.id) { store.ensureLoaded() }
    var tab by remember { mutableStateOf(0) }
    val labels = listOf("Recent", "Favorites", "My Stickers", "Saved")
    val byId = remember(lib) { lib.stickers.associateBy { it.id } }
    val list = when (tab) {
        0 -> lib.recent.mapNotNull { byId[it] }
        1 -> lib.favorites.mapNotNull { byId[it] }
        2 -> lib.stickers.filter { it.authorId == me?.id }
        else -> lib.stickers.filter { it.authorId != me?.id }
    }
    NexModalSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Sticker", color = colors.textPrimary, fontWeight = FontWeight.Bold, style = Typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(labels.size) { i ->
                    val sel = tab == i
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(if (sel) colors.textPrimary else colors.card)
                            .clickable { tab = i }.padding(horizontal = 14.dp, vertical = 8.dp)
                    ) { Text(labels[i], color = if (sel) colors.background else colors.textPrimary, fontWeight = FontWeight.SemiBold, style = Typography.bodyMedium) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(360.dp)) {
                if (list.isEmpty()) {
                    Text(
                        t("Belum ada sticker di sini. Buat sticker lewat Profil → Sticker Studio.", "Nothing here yet. Make stickers in Profile → Sticker Studio."),
                        color = colors.textMuted, style = Typography.bodyMedium, textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp)
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4), modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(list, key = { it.id }) { s ->
                            val f = store.fileOf(s)
                            Box(
                                Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(colors.card)
                                    .clickable(enabled = f != null) { f?.let { onPick(s, it) } }.padding(6.dp)
                            ) { AsyncImage(model = f, contentDescription = s.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                        }
                    }
                }
            }
        }
    }
}
