package id.nexrify.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import id.nexrify.music.data.chat.ChatNav
import id.nexrify.music.data.chat.ChatRoomCard
import id.nexrify.music.i18n.S
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme

/**
 * Kartu undangan ruang Dengar Bersama di Obrolan Umum: nama ruang, lagu yang diputar, host dan jumlah pendengar,
 * lalu tombol Gabung. Gabung memakai alur tautan undangan yang sama (server tetap memvalidasi kode, kuota, dan blokir).
 */
@Composable
fun RoomShareCard(card: ChatRoomCard, mine: Boolean) {
    val colors = NexrifyAppTheme.colors
    val en = S.english
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .widthIn(min = 240.dp, max = 300.dp)
            .clip(shape)
            .background(colors.textPrimary.copy(alpha = 0.07f))
            .border(1.dp, colors.textPrimary.copy(alpha = 0.10f), shape)
    ) {
        Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(colors.accent))
            Spacer(Modifier.width(7.dp))
            Text(if (en) "Listen Together" else "Dengar Bersama", color = colors.textMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(62.dp).clip(RoundedCornerShape(10.dp)).background(colors.card), contentAlignment = Alignment.Center) {
                if (card.thumb.isNotBlank()) AsyncImage(card.thumb, null, Modifier.size(62.dp), contentScale = ContentScale.Crop)
                else Icon(NexIcons.Headphones, null, tint = colors.textMuted, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(card.name, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val song = listOf(card.title, card.artist).filter { it.isNotBlank() }.joinToString(" · ")
                Text(
                    if (song.isNotBlank()) song else if (en) "No song yet" else "Belum ada lagu",
                    color = colors.textSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    "@${card.host} · ${card.listeners} ${if (en) "listening" else "mendengarkan"}",
                    color = colors.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.textPrimary.copy(alpha = 0.08f)))
        Box(
            Modifier.fillMaxWidth().clickable { ChatNav.mubarRequest.value = "link:" + card.joinCode }.padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(NexIcons.Headphones, null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (en) "Join" else "Gabung", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}
